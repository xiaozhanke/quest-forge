package com.xiaozhanke.questforge.integration;

import com.xiaozhanke.questforge.enums.ImportJobStatus;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.ReviewStatus;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.service.llm.LlmClient;
import com.xiaozhanke.questforge.model.dto.QuestionQueryDTO;
import com.xiaozhanke.questforge.model.dto.UserAiCredentialDTO;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperItem;
import com.xiaozhanke.questforge.model.entity.PaperSection;
import com.xiaozhanke.questforge.model.entity.Question;
import com.xiaozhanke.questforge.model.entity.QuestionGroup;
import com.xiaozhanke.questforge.model.entity.QuestionKnowledgePoint;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.ImportJobVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.service.parser.DocumentParser;
import com.xiaozhanke.questforge.service.parser.ParsedDocument;
import com.xiaozhanke.questforge.repository.PaperItemRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
import com.xiaozhanke.questforge.repository.QuestionGroupRepository;
import com.xiaozhanke.questforge.repository.QuestionKnowledgePointRepository;
import com.xiaozhanke.questforge.repository.QuestionRepository;
import com.xiaozhanke.questforge.service.ImportJobService;
import com.xiaozhanke.questforge.service.QuestionBankService;
import com.xiaozhanke.questforge.service.UserAiCredentialService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.when;

/**
 * 端到端关键链路集成测试：
 * 上传原文件 -> Doc Worker 转换 Markdown -> 工坊人工校对保存 ->
 * Java 统一 LLM 拆题与多维标注 -> 落库情境题组/母题/知识点/编排项 -> 题库检索与真软删。
 *
 * @author xiaozhanke
 */
@SpringBootTest
@ActiveProfiles("test")
class ImportPipelineIntegrationTest {

    @Autowired
    private ImportJobService importJobService;

    @Autowired
    private UserAiCredentialService userAiCredentialService;

    @Autowired
    private QuestionBankService questionBankService;

    @Autowired
    private PaperRepository paperRepository;

    @Autowired
    private PaperSectionRepository paperSectionRepository;

    @Autowired
    private PaperItemRepository paperItemRepository;

    @Autowired
    private QuestionGroupRepository questionGroupRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private QuestionKnowledgePointRepository questionKnowledgePointRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private DocumentParser documentParser;

    @MockitoBean
    private LlmClient llmClient;

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void 端到端导入校对拆题入库检索与软删除全链路闭环() {
        // 1. 为当前用户保存 AES-GCM 加密的 DeepSeek API Key
        UserAiCredentialDTO credentialDto = new UserAiCredentialDTO();
        credentialDto.setApiKey("sk-integration-test-key-9999");
        userAiCredentialService.saveCredential(credentialDto);

        // 2. 模拟 Doc Worker 解析返回含图片引用的 Markdown
        when(documentParser.parse(any(), anyString(), any(), any()))
                .thenReturn(new ParsedDocument(
                        "worker-task-001",
                        "# 2025年上海市高三生物学模拟测试\n\n## 一、高寒草甸生态调控\n![生态图](/api/files/1001)\n1. 请回答...",
                        Map.of("eco.png", 1001L)
                ));

        MockMultipartFile pdfFile = new MockMultipartFile(
                "file", "2025_sh_bio.pdf", "application/pdf", "%PDF-1.4".getBytes(StandardCharsets.UTF_8));
        ImportJobVO createdJob = importJobService.createJob(pdfFile);
        Long jobId = createdJob.getId();

        // 同步执行解析任务推进状态机至 MD_REVIEW
        importJobService.processParseJob(jobId);
        ImportJobVO afterParse = importJobService.getJob(jobId);
        assertThat(afterParse.getStatus()).isEqualTo(ImportJobStatus.MD_REVIEW);
        assertThat(afterParse.getRawMarkdown()).contains("/api/files/1001");

        // 3. 教师在试卷工坊校对保存 editedMarkdown
        String editedMarkdown = """
                # 2025年上海市高三生物学等级考模拟测试
                （考试时间 60 分钟  满分 100 分）

                ## 一、高寒草甸生态调控（共 12 分）
                科研人员调查青藏高原高寒草甸退化对鼠兔种群及碳循环的影响，结果如图 ![生态图](/api/files/1001)。
                1.（2分）该高寒草甸生态系统中全部生物共同构成 ______。
                2.（2分）（编号选填）下列措施有助于恢复生态平衡的是 ______（①过度放牧 ②封育禁牧 ③引入天敌）。
                3.（8分）请设计实验验证鼠兔适度啃食对植物多样性的影响，并说明对照组设置。

                ## 二、基础单选（共 2 分）
                4.（2分）细胞呼吸过程中产生 ATP 最多的阶段发生在（  ）。
                A. 细胞质基质  B. 线粒体内膜  C. 线粒体基质  D. 叶绿体基质
                """;
        ImportJobVO afterSave = importJobService.saveMarkdown(jobId, editedMarkdown);
        assertThat(afterSave.getEditedMarkdown()).contains("封育禁牧");

        // 4. 模拟 Java LLM 编排客户端返回头部元数据与结构化拆题/标注 JSON
        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getSystemPrompt() != null && req.getSystemPrompt().contains("元数据"))))
                .thenReturn("""
                        {
                          "title": "2025年上海市高三生物学等级考模拟测试",
                          "year": "2025",
                          "region": "上海市·徐汇区",
                          "subject": "BIOLOGY",
                          "grade": "GRADE_12",
                          "semester": "SECOND",
                          "fullScore": 100,
                          "duration": 60,
                          "paperType": "GRADING_EXAM"
                        }
                        """);
        when(llmClient.completeStructured(argThat(req ->
                req != null && req.getSystemPrompt() != null && req.getSystemPrompt().contains("items"))))
                .thenReturn("""
                        {
                          "items": [
                            {
                              "itemType": "SECTION",
                              "name": "一、高寒草甸生态调控",
                              "description": "（共 12 分）"
                            },
                            {
                              "itemType": "QUESTION_GROUP",
                              "title": "高寒草甸生态调控",
                              "sharedMaterial": "科研人员调查青藏高原高寒草甸退化对鼠兔种群及碳循环的影响，结果如图 ![生态图](/api/files/1001)。",
                              "contextType": "ACADEMIC_FRONTIER",
                              "subQuestions": [
                                {
                                  "questionNo": "1",
                                  "questionType": "FILL_IN_THE_BLANK",
                                  "stem": "该高寒草甸生态系统中全部生物共同构成 ______。",
                                  "answer": "群落",
                                  "score": 2,
                                  "difficultyValue": 0.85,
                                  "cognitiveLevel": "REMEMBER",
                                  "thinkingLevel": "LEVEL_1",
                                  "coreCompetencies": ["生命观念"],
                                  "knowledgePointNames": ["生态系统能量流动、物质循环与生态调控"]
                                },
                                {
                                  "questionNo": "2",
                                  "questionType": "NUMBER_SELECTION",
                                  "stem": "下列措施有助于恢复生态平衡的是 ______（①过度放牧 ②封育禁牧 ③引入天敌）。",
                                  "options": [
                                    {"key": "①", "content": "过度放牧"},
                                    {"key": "②", "content": "封育禁牧"},
                                    {"key": "③", "content": "引入天敌"}
                                  ],
                                  "answer": "②③",
                                  "score": 2,
                                  "difficultyValue": 0.65,
                                  "cognitiveLevel": "APPLY",
                                  "thinkingLevel": "LEVEL_2",
                                  "coreCompetencies": ["社会责任"],
                                  "knowledgePointNames": ["生态系统能量流动、物质循环与生态调控"]
                                },
                                {
                                  "questionNo": "3",
                                  "questionType": "ESSAY",
                                  "stem": "请设计实验验证鼠兔适度啃食对植物多样性的影响，并说明对照组设置。",
                                  "answer": "设置无鼠兔围栏对照组与适度放牧组，统计样方物种丰富度。",
                                  "scoringRubric": [
                                    {"point": "正确设置无鼠兔对照组与适度啃食实验组", "score": 4},
                                    {"point": "说明样方随机取样与植物多样性统计指标", "score": 4}
                                  ],
                                  "score": 8,
                                  "difficultyValue": 0.35,
                                  "cognitiveLevel": "ANALYZE",
                                  "thinkingLevel": "LEVEL_3",
                                  "coreCompetencies": ["科学探究", "科学思维"],
                                  "knowledgePointNames": ["生态系统能量流动、物质循环与生态调控"]
                                }
                              ]
                            },
                            {
                              "itemType": "SECTION",
                              "name": "二、基础单选",
                              "description": "（共 2 分）"
                            },
                            {
                              "itemType": "STANDALONE_QUESTION",
                              "contextType": "PURE_DISCIPLINE",
                              "questionNo": "4",
                              "questionType": "SINGLE_CHOICE",
                              "stem": "细胞呼吸过程中产生 ATP 最多的阶段发生在（  ）。",
                              "options": [
                                {"key": "A", "content": "A. 细胞质基质"},
                                {"key": "B", "content": "B. 线粒体内膜"},
                                {"key": "C", "content": "C. 线粒体基质"},
                                {"key": "D", "content": "D. 叶绿体基质"}
                              ],
                              "answer": "B",
                              "score": 2,
                              "difficultyValue": 0.80,
                              "cognitiveLevel": "UNDERSTAND",
                              "thinkingLevel": "LEVEL_1",
                              "coreCompetencies": ["生命观念"],
                              "knowledgePointNames": ["有氧呼吸与无氧呼吸过程及能量转换"]
                            }
                          ]
                        }
                        """);

        // 5. 触发结构化拆题与多维标注入库（异步提交后等待执行完成）
        importJobService.triggerStructuring(jobId);
        importJobService.processStructureJob(jobId);
        ImportJobVO completed = importJobService.getJob(jobId);
        assertThat(completed.getStatus()).isEqualTo(ImportJobStatus.COMPLETED);
        assertThat(completed.getProgress()).isEqualTo(100);
        Long paperId = completed.getGeneratedPaperId();
        assertThat(paperId).isNotNull();

        // 6. 验证新领域模型全部落库
        Paper savedPaper = paperRepository.findById(paperId).orElseThrow();
        assertThat(savedPaper.getSubject()).isEqualTo(Subject.BIOLOGY);
        assertThat(savedPaper.getPaperType()).isEqualTo(PaperType.GRADING_EXAM);
        assertThat(savedPaper.getStatus()).isEqualTo(ReviewStatus.PUBLISHED);

        List<PaperSection> sections = paperSectionRepository.findByPaperIdOrderBySortOrderAsc(paperId);
        assertThat(sections).hasSize(2);

        List<PaperItem> paperItems = paperItemRepository.findByPaperIdOrderBySortOrderAsc(paperId);
        assertThat(paperItems).hasSize(2);
        assertThat(paperItems.get(0).getItemType()).isEqualTo(PaperItemType.GROUP);
        assertThat(paperItems.get(0).getScore()).isEqualByComparingTo("12");
        assertThat(paperItems.get(1).getItemType()).isEqualTo(PaperItemType.STANDALONE);

        QuestionGroup group = questionGroupRepository.findById(paperItems.get(0).getGroupId()).orElseThrow();
        assertThat(group.getStatus()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(group.getSharedMaterial()).contains("/api/files/1001");
        List<Question> groupSubs = questionRepository.findByGroupIdOrderBySubOrderAsc(group.getId());
        assertThat(groupSubs).hasSize(3);
        assertThat(groupSubs).allSatisfy(sub -> assertThat(sub.getStatus()).isEqualTo(ReviewStatus.APPROVED));
        assertThat(groupSubs.get(1).getQuestionType()).isEqualTo(QuestionType.NUMBER_SELECTION);
        assertThat(groupSubs.get(2).getScoringRubric()).contains("正确设置无鼠兔对照组");

        Question standaloneQuestion = questionRepository.findById(paperItems.get(1).getQuestionId()).orElseThrow();
        assertThat(standaloneQuestion.getStatus()).isEqualTo(ReviewStatus.APPROVED);

        // 验证知识点多对多关联真实命中种子知识点
        List<QuestionKnowledgePoint> kpLinks = questionKnowledgePointRepository
                .findByIdQuestionId(groupSubs.get(0).getId());
        assertThat(kpLinks).isNotEmpty();

        // 7. 验证题库检索（按题组共享材料关键词“鼠兔”与题型 NUMBER_SELECTION）
        QuestionQueryDTO keywordQuery = new QuestionQueryDTO();
        keywordQuery.setKeyword("鼠兔");
        keywordQuery.setQuestionType(QuestionType.NUMBER_SELECTION);
        PageResult<QuestionBankItemVO> found = questionBankService.queryQuestions(
                keywordQuery, PageRequest.of(0, 10));
        assertThat(found.getContent()).hasSize(1);
        assertThat(found.getContent().getFirst().getKnowledgePointNames())
                .contains("生态系统能量流动、物质循环与生态调控");

        // 8. 验证真软删除（删除独立母题后 JPA 过滤不可见，但数据库 deleted=1 保留）
        Long standaloneId = paperItems.get(1).getQuestionId();
        questionBankService.deleteQuestion(standaloneId);
        assertThat(questionRepository.findById(standaloneId)).isEmpty();
        Integer deletedFlag = jdbcTemplate.queryForObject(
                "SELECT deleted FROM question WHERE id = ?", Integer.class, standaloneId);
        assertThat(deletedFlag).isEqualTo(1);
    }
}
