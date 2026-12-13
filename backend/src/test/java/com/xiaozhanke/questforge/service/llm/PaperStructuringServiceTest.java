package com.xiaozhanke.questforge.service.llm;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.xiaozhanke.questforge.enums.CognitiveLevel;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.Grade;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.Semester;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.enums.ThinkingLevel;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.ItemType;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.StructuredItem;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.StructuredQuestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.xiaozhanke.questforge.exception.LlmClientException;

/**
 * {@link PaperStructuringService} 单元测试：涵盖上海生物等级考情境题组、编号选填、
 * 采分点、动态字典注入、JSON 截断恢复、非法枚举容错、选项前缀清洗与跨块去重合并。
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class PaperStructuringServiceTest {

    @Mock
    private LlmClient llmClient;

    private ObjectMapper objectMapper;
    private PaperStructuringPromptBuilder promptBuilder;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().build();
        promptBuilder = new PaperStructuringPromptBuilder();
    }

    @Test
    void 完整解析上海生物等级考情境题组与独立题并注入动态字典() {
        String paperMarkdown = """
                # 2025年上海市普通高中学业水平等级性考试生物学模拟卷
                浦东新区 2025 学年高三第一学期，满分 100 分，时长 60 分钟。
                考生注意：
                1. 本考试分设试卷和答题纸。
                2. “单选”指每题只有一个选项为正确答案。

                一、综合题（共 20 分）
                高寒草甸生态调控研究：科研人员测定了高原鼠兔密度对高寒草甸群落的影响。
                （1）下列关于高寒草甸能量流动的叙述，正确的是（ ）。
                A. 生产者固定的太阳能全部流向初级消费者
                B. 鼠兔同化的能量可通过呼吸作用散失
                （2）图 1 中属于生态工程调控措施的是 ______（填编号：①禁牧休牧 ②过度放牧 ③科学灭鼠）。
                （3）后续实验测定土壤有机碳变化如表 1。请结合阶段材料设计对照实验并分析原因（4分）。

                二、独立选择题（共 4 分）
                21. ATP 分子的结构简式是 A-P~P~P，有关说法正确的是（ ）。
                A. ATP 合成需要酶的催化
                B. 细胞内大量储存 ATP
                """;

        String metadataJson = """
                {
                  "title": "2025年上海市普通高中学业水平等级性考试生物学模拟卷",
                  "year": "2025",
                  "region": "浦东新区",
                  "subject": "BIOLOGY",
                  "grade": "GRADE_12",
                  "semester": "FIRST",
                  "fullScore": 100,
                  "duration": 60,
                  "paperType": "GRADING_EXAM",
                  "examNotice": "考生注意：\\n1. 本考试分设试卷和答题纸。\\n2. “单选”指每题只有一个选项为正确答案。"
                }
                """;

        String section1Json = """
                {
                  "items": [
                    {
                      "itemType": "SECTION",
                      "name": "一、综合题",
                      "description": "共 20 分"
                    },
                    {
                      "itemType": "QUESTION_GROUP",
                      "title": "高寒草甸生态调控",
                      "sharedMaterial": "科研人员测定了高原鼠兔密度对高寒草甸群落的影响。",
                      "contextType": "SOCIAL_PRODUCTION",
                      "subQuestions": [
                        {
                          "questionNo": "(1)",
                          "questionType": "SINGLE_CHOICE",
                          "stem": "下列关于高寒草甸能量流动的叙述，正确的是（ ）。",
                          "options": [
                            {"key": "A", "content": "A. 生产者固定的太阳能全部流向初级消费者"},
                            {"key": "B", "content": "（B） 鼠兔同化的能量可通过呼吸作用散失"}
                          ],
                          "answer": "B",
                          "scoringRubric": [],
                          "analysis": "同化量一部分通过呼吸作用以热能散失。",
                          "score": 2,
                          "difficultyValue": 0.80,
                          "difficultyLevel": "EASY",
                          "cognitiveLevel": "UNDERSTAND",
                          "thinkingLevel": "LEVEL_1",
                          "coreCompetencies": ["生命观念"],
                          "knowledgePointNames": ["生态系统的能量流动"]
                        },
                        {
                          "questionNo": "(2)",
                          "questionType": "NUMBER_SELECTION",
                          "stem": "图 1 中属于生态工程调控措施的是 ______（填编号：①禁牧休牧 ②过度放牧 ③科学灭鼠）。",
                          "options": [],
                          "answer": "①③",
                          "scoringRubric": [],
                          "analysis": "禁牧休牧与科学灭鼠有利于维持草甸稳态。",
                          "score": 2,
                          "difficultyValue": 0.65,
                          "difficultyLevel": "MEDIUM",
                          "cognitiveLevel": "APPLY",
                          "thinkingLevel": "LEVEL_2",
                          "coreCompetencies": ["社会责任", "科学思维"],
                          "knowledgePointNames": ["生态系统的稳定性"]
                        },
                        {
                          "localMaterial": "后续实验测定土壤有机碳变化如表 1。",
                          "questionNo": "(3)",
                          "questionType": "ESSAY",
                          "stem": "请结合阶段材料设计对照实验并分析原因。",
                          "options": [],
                          "answer": "设置不同鼠兔密度梯度组与无鼠兔对照组，测定土壤有机碳含量。",
                          "scoringRubric": [
                            {"point": "指出设置鼠兔密度梯度与空白对照组", "score": 2},
                            {"point": "阐明适度调控可减少植被啃食从而提高有机碳输入", "score": 2}
                          ],
                          "analysis": "依据单一变量与对照原则设计。",
                          "score": 4,
                          "difficultyValue": 0.35,
                          "difficultyLevel": "HARD",
                          "cognitiveLevel": "ANALYZE",
                          "thinkingLevel": "LEVEL_3",
                          "coreCompetencies": ["科学探究"],
                          "knowledgePointNames": ["生态系统的稳定性"]
                        }
                      ]
                    }
                  ]
                }
                """;

        String section2Json = """
                {
                  "items": [
                    {
                      "itemType": "SECTION",
                      "name": "二、独立选择题",
                      "description": "共 4 分"
                    },
                    {
                      "itemType": "STANDALONE_QUESTION",
                      "contextType": "PURE_DISCIPLINE",
                      "questionNo": "21",
                      "questionType": "SINGLE_CHOICE",
                      "stem": "ATP 分子的结构简式是 A-P~P~P，有关说法正确的是（ ）。",
                      "options": [
                        {"key": "A", "content": "A. ATP 合成需要酶的催化"},
                        {"key": "B", "content": "B、 细胞内大量储存 ATP"}
                      ],
                      "answer": "A",
                      "scoringRubric": [],
                      "analysis": "细胞内 ATP 含量很少但转化迅速。",
                      "score": 2,
                      "difficultyValue": 0.85,
                      "difficultyLevel": "EASY",
                      "cognitiveLevel": "REMEMBER",
                      "thinkingLevel": "LEVEL_1",
                      "coreCompetencies": ["生命观念"],
                      "knowledgePointNames": ["ATP 的结构与功能"]
                    }
                  ]
                }
                """;

        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getUserPrompt().contains("请从以下试卷头部摘要提取元数据")
                        && "sk-key".equals(req.getApiKey()))))
                .thenReturn(metadataJson);
        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getUserPrompt().contains("一、综合题")
                        && req.getUserPrompt().contains("二、独立选择题")
                        && req.getImages() != null && req.getImages().size() == 1)))
                .thenReturn(mergeMockItemsJson(section1Json, section2Json));

        PaperStructuringService service = new PaperStructuringService(
                llmClient, new MarkdownChunker(), promptBuilder, objectMapper);

        StructuringRequest request = StructuringRequest.builder()
                .markdown(paperMarkdown + "\n![图1](/api/files/88)")
                .apiKey("sk-key")
                .subjectHint(Subject.BIOLOGY)
                .images(List.of(new LlmImageInput(88L, "/api/files/88", "image/png", "AQID", "high")))
                .knowledgePointNames(List.of("生态系统的能量流动", "生态系统的稳定性", "ATP 的结构与功能"))
                .competencyNames(List.of("生命观念", "科学思维", "科学探究", "社会责任"))
                .build();

        StructuredPaperResult result = service.structurePaper(request);

        // 1. 验证元数据
        assertThat(result.getMetadata().getTitle()).contains("生物学模拟卷");
        assertThat(result.getMetadata().getSubject()).isEqualTo(Subject.BIOLOGY);
        assertThat(result.getMetadata().getGrade()).isEqualTo(Grade.GRADE_12);
        assertThat(result.getMetadata().getSemester()).isEqualTo(Semester.FIRST);
        assertThat(result.getMetadata().getPaperType()).isEqualTo(PaperType.GRADING_EXAM);
        assertThat(result.getMetadata().getFullScore()).isEqualByComparingTo("100");
        assertThat(result.getMetadata().getDuration()).isEqualTo(60);
        assertThat(result.getMetadata().getExamNotice())
                .isEqualTo("1. 本考试分设试卷和答题纸。\n2. “单选”指每题只有一个选项为正确答案。");

        // 2. 验证有序内容流（SECTION -> QUESTION_GROUP -> SECTION -> STANDALONE_QUESTION）
        assertThat(result.getItems()).hasSize(4);
        StructuredItem groupItem = result.getItems().get(1);
        assertThat(groupItem.getItemType()).isEqualTo(ItemType.QUESTION_GROUP);
        assertThat(groupItem.getTitle()).isEqualTo("高寒草甸生态调控");
        assertThat(groupItem.getContextType()).isEqualTo("SOCIAL_PRODUCTION");
        assertThat(groupItem.getSubQuestions()).hasSize(3);

        // 子问 (1)：选项前缀清洗
        StructuredQuestion sub1 = groupItem.getSubQuestions().get(0);
        assertThat(sub1.getQuestionType()).isEqualTo(QuestionType.SINGLE_CHOICE);
        assertThat(sub1.getOptions().get(0).getContent()).isEqualTo("生产者固定的太阳能全部流向初级消费者");
        assertThat(sub1.getOptions().get(1).getContent()).isEqualTo("鼠兔同化的能量可通过呼吸作用散失");

        // 子问 (2)：编号选填识别 + 保留下划线
        StructuredQuestion sub2 = groupItem.getSubQuestions().get(1);
        assertThat(sub2.getQuestionType()).isEqualTo(QuestionType.NUMBER_SELECTION);
        assertThat(sub2.getStem()).contains("______");
        assertThat(sub2.getAnswer()).isEqualTo("①③");

        // 子问 (3)：localMaterial 与分步采分点
        StructuredQuestion sub3 = groupItem.getSubQuestions().get(2);
        assertThat(sub3.getLocalMaterial()).contains("土壤有机碳");
        assertThat(sub3.getQuestionType()).isEqualTo(QuestionType.ESSAY);
        assertThat(sub3.getScoringRubric()).hasSize(2);
        assertThat(sub3.getScoringRubric().get(0).getPoint()).contains("空白对照组");
        assertThat(sub3.getScoringRubric().get(0).getScore()).isEqualByComparingTo("2");

        // 独立题：保护 "ATP" 不被误清洗
        StructuredItem standaloneItem = result.getItems().get(3);
        assertThat(standaloneItem.getItemType()).isEqualTo(ItemType.STANDALONE_QUESTION);
        assertThat(standaloneItem.getContextType()).isEqualTo("PURE_DISCIPLINE");
        assertThat(standaloneItem.getQuestion().getOptions().get(0).getContent())
                .isEqualTo("ATP 合成需要酶的催化");
        assertThat(standaloneItem.getQuestion().getOptions().get(1).getContent())
                .isEqualTo("细胞内大量储存 ATP");

        // 3. 验证动态字典已注入 Prompt 且整卷调用携带 JsonSchema 与多模态图
        ArgumentCaptor<LlmRequest> requestCaptor = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llmClient, atLeast(2)).completeStructured(requestCaptor.capture());
        assertThat(requestCaptor.getAllValues())
                .anySatisfy(req -> assertThat(req.getSystemPrompt())
                        .contains("生态系统的稳定性")
                        .contains("科学探究")
                        .contains("NUMBER_SELECTION"));
    }

    private String mergeMockItemsJson(String section1Json, String section2Json) {
        try {
            var node1 = objectMapper.readTree(section1Json).path("items");
            var node2 = objectMapper.readTree(section2Json).path("items");
            var merged = objectMapper.createArrayNode();
            node1.forEach(merged::add);
            node2.forEach(merged::add);
            var root = objectMapper.createObjectNode();
            root.set("items", merged);
            return objectMapper.writeValueAsString(root);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    void 截断_JSON_恢复与非法枚举容错清洗() {
        String shortPaper = """
                1. 酶的作用机理是降低活化能。
                2. 第二题截断测试。
                """;

        String truncatedAndDirtyResponse = """
                ```json
                {
                  "items": [
                    {
                      "itemType": "STANDALONE_QUESTION",
                      "contextType": "纯学科情境",
                      "questionNo": "1",
                      "questionType": "UNKNOWN_TYPE",
                      "stem": "酶的作用机理是什么？",
                      "options": [
                        {"key": "A", "content": "A. 降低化学反应活化能"},
                        {"key": "B", "content": "B. 提供能量"}
                      ],
                      "answer": "A",
                      "difficultyValue": 0.30,
                      "difficultyLevel": "NOT_EXIST_LEVEL",
                      "cognitiveLevel": "C",
                      "thinkingLevel": "L3"
                    },
                    {
                      "itemType": "STANDALONE_QUESTION",
                      "questionNo": "2",
                      "stem": "这题输出到一半被网络或Token上限截断
                """;

        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getUserPrompt().contains("请从以下试卷头部摘要提取元数据"))))
                .thenReturn("{\"title\":\"随堂小测\",\"subject\":\"生物学\"}");
        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getUserPrompt().contains("请结构化拆解以下试卷内容"))))
                .thenReturn(truncatedAndDirtyResponse);

        PaperStructuringService service = new PaperStructuringService(
                llmClient, new MarkdownChunker(), promptBuilder, objectMapper);

        StructuredPaperResult result = service.structurePaper(
                StructuringRequest.builder().markdown(shortPaper).apiKey("sk-key").build()
        );

        assertThat(result.getMetadata().getSubject()).isEqualTo(Subject.BIOLOGY);
        assertThat(result.getItems()).hasSize(1);
        StructuredItem item = result.getItems().getFirst();
        assertThat(item.getContextType()).isEqualTo("PURE_DISCIPLINE");
        // 有选项时未知题型容错推断为 SINGLE_CHOICE
        assertThat(item.getQuestion().getQuestionType()).isEqualTo(QuestionType.SINGLE_CHOICE);
        // 难度等级非法时依据 P=0.30 自动推导为 HARD
        assertThat(item.getQuestion().getDifficultyLevel()).isEqualTo(DifficultyLevel.HARD);
        assertThat(item.getQuestion().getCognitiveLevel()).isEqualTo(CognitiveLevel.APPLY);
        assertThat(item.getQuestion().getThinkingLevel()).isEqualTo(ThinkingLevel.LEVEL_3);
        assertThat(item.getQuestion().getOptions().getFirst().getContent()).isEqualTo("降低化学反应活化能");
    }

    @Test
    void 跨分块重叠去重并合并同一情境题组子题() {
        StringBuilder longSection = new StringBuilder("一、综合应用题（共 30 分）\n");
        longSection.append("背景材料：科研小组探究光质对番茄幼苗光合作用的影响。\n");
        for (int i = 1; i <= 5; i++) {
            longSection.append("（").append(i).append("）")
                    .append("第 ").append(i).append(" 小问的具体提问文本内容，包含实验分组与数据对比描述。\n");
        }

        // 先验证测试用阈值确实能切出 2 个分块，避免桩匹配失效
        MarkdownChunker smallChunker = new MarkdownChunker(200, 40, 120);
        MarkdownChunker.ChunkPlan previewPlan = smallChunker.chunk(longSection.toString());
        assertThat(previewPlan.getChunks()).hasSize(2);

        String chunk0Json = """
                {
                  "items": [
                    {"itemType": "SECTION", "name": "一、综合应用题", "description": "共 30 分"},
                    {
                      "itemType": "QUESTION_GROUP",
                      "title": "光质对番茄幼苗光合作用的影响",
                      "sharedMaterial": "背景材料：科研小组探究光质对番茄幼苗光合作用的影响。",
                      "contextType": "ACADEMIC_FRONTIER",
                      "subQuestions": [
                        {"questionNo": "(1)", "questionType": "FILL_IN_THE_BLANK", "stem": "光反应场所是 ______。", "answer": "类囊体薄膜"},
                        {"questionNo": "(2)", "questionType": "ESSAY", "stem": "简述实验结论。", "answer": ""}
                      ]
                    },
                    {
                      "itemType": "STANDALONE_QUESTION",
                      "questionNo": "2",
                      "questionType": "SINGLE_CHOICE",
                      "stem": "跨块重复独立题干示例",
                      "answer": "A"
                    }
                  ]
                }
                """;

        String chunk1Json = """
                {
                  "items": [
                    {"itemType": "SECTION", "name": "一、综合应用题", "description": "共 30 分"},
                    {
                      "itemType": "QUESTION_GROUP",
                      "title": "光质对番茄幼苗光合作用的影响",
                      "sharedMaterial": "背景材料：科研小组探究光质对番茄幼苗光合作用的影响。",
                      "contextType": "ACADEMIC_FRONTIER",
                      "subQuestions": [
                        {
                          "questionNo": "(2)",
                          "questionType": "ESSAY",
                          "stem": "简述实验结论。",
                          "answer": "红蓝光组合显著提升净光合速率。",
                          "analysis": "红光与蓝紫光为叶绿素主要吸收峰。"
                        },
                        {
                          "questionNo": "(3)",
                          "questionType": "NUMBER_SELECTION",
                          "stem": "最适光质组合为 ______。",
                          "answer": "②"
                        }
                      ]
                    },
                    {
                      "itemType": "STANDALONE_QUESTION",
                      "questionNo": "2",
                      "questionType": "SINGLE_CHOICE",
                      "stem": "跨块重复独立题干示例",
                      "options": [
                        {"key": "A", "content": "A. 选项一"},
                        {"key": "B", "content": "B. 选项二"}
                      ],
                      "answer": "A",
                      "analysis": "完整解析内容"
                    }
                  ]
                }
                """;

        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getUserPrompt().contains("请从以下试卷头部摘要提取元数据"))))
                .thenReturn("{\"title\":\"专项训练\"}");
        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getUserPrompt().contains("请结构化拆解以下试卷内容")
                        && req.getUserPrompt().contains("第 1 小问"))))
                .thenReturn(chunk0Json);
        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getUserPrompt().contains("请结构化拆解以下试卷内容")
                        && req.getUserPrompt().contains("第 5 小问"))))
                .thenReturn(chunk1Json);

        PaperStructuringService service = new PaperStructuringService(
                llmClient, smallChunker, promptBuilder, objectMapper);

        StructuredPaperResult result = service.structurePaper(
                StructuringRequest.builder()
                        .markdown(longSection.toString())
                        .apiKey("sk-key")
                        .wholePaperMaxChars(100)
                        .build()
        );

        // SECTION 应去重只保留 1 个，QUESTION_GROUP 合并为 1 个，子题合并去重后共 3 问且第 (2) 问保留更完整答案
        assertThat(result.getItems()).hasSize(3);
        assertThat(result.getItems().get(0).getItemType()).isEqualTo(ItemType.SECTION);

        StructuredItem mergedGroup = result.getItems().get(1);
        assertThat(mergedGroup.getItemType()).isEqualTo(ItemType.QUESTION_GROUP);
        assertThat(mergedGroup.getSubQuestions()).hasSize(3);
        assertThat(mergedGroup.getSubQuestions().get(0).getQuestionNo()).isEqualTo("(1)");
        assertThat(mergedGroup.getSubQuestions().get(1).getQuestionNo()).isEqualTo("(2)");
        assertThat(mergedGroup.getSubQuestions().get(1).getAnswer()).contains("红蓝光组合");
        assertThat(mergedGroup.getSubQuestions().get(2).getQuestionNo()).isEqualTo("(3)");

        StructuredItem standalone = result.getItems().get(2);
        assertThat(standalone.getItemType()).isEqualTo(ItemType.STANDALONE_QUESTION);
        assertThat(standalone.getQuestion().getAnalysis()).isEqualTo("完整解析内容");
    }

    @Test
    void 鉴权异常_401_直接向上抛出且空Markdown校验失败() {
        PaperStructuringService service = new PaperStructuringService(
                llmClient, new MarkdownChunker(), promptBuilder, objectMapper);

        assertThatThrownBy(() -> service.structurePaper(StructuringRequest.builder().markdown(" ").build()))
                .isInstanceOf(IllegalArgumentException.class);

        when(llmClient.completeStructured(any()))
                .thenThrow(LlmClientException.fromHttpStatus(401, null));

        assertThatThrownBy(() -> service.structurePaper(
                StructuringRequest.builder().markdown("1. 测试题").apiKey("bad").build()))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> assertThat(((LlmClientException) ex).getStatusCode()).isEqualTo(401));
    }
}
