package com.xiaozhanke.questforge.service.chat;

import com.xiaozhanke.questforge.enums.CognitiveLevel;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.model.entity.KnowledgePoint;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.PaperItemVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupVO;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO;
import com.xiaozhanke.questforge.repository.KnowledgePointRepository;
import com.xiaozhanke.questforge.service.QuestionBankService;
import com.xiaozhanke.questforge.service.SpecificationTableService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PaperChatToolRegistry} 工具 Schema 定义、只读执行与提案归一化单元测试
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class PaperChatToolRegistryTest {

    @Mock
    private SpecificationTableService specificationTableService;
    @Mock
    private QuestionBankService questionBankService;
    @Mock
    private KnowledgePointRepository knowledgePointRepository;

    private ObjectMapper objectMapper;
    private PaperContextSnapshotBuilder snapshotBuilder;
    private PaperChatToolRegistry toolRegistry;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().build();
        snapshotBuilder = new PaperContextSnapshotBuilder(null, null, null, null);
        toolRegistry = new PaperChatToolRegistry(
                specificationTableService,
                questionBankService,
                knowledgePointRepository,
                snapshotBuilder,
                objectMapper
        );
    }

    @Test
    void 构建工具Schema按联网开关动态拼接DeepSeek服务端工具() {
        List<Map<String, Object>> withoutWeb = toolRegistry.buildToolDefinitions(false);
        List<Map<String, Object>> withWeb = toolRegistry.buildToolDefinitions(true);

        assertThat(withoutWeb).hasSize(7);
        assertThat(withWeb).hasSize(9);
        assertThat(withWeb.get(7)).containsEntry("type", "deepseek_web_search");
        assertThat(withWeb.get(8)).containsEntry("type", "deepseek_read_url");
    }

    @Test
    void 只读工具执行返回细目表与题库检索结果() throws Exception {
        when(specificationTableService.computeSpecification(100L)).thenReturn(
                SpecificationTableVO.builder()
                        .paperId(100L)
                        .paperTitle("高二物理卷")
                        .actualTotalScore(new BigDecimal("80"))
                        .targetFullScore(new BigDecimal("100"))
                        .scoreClosedLoop(false)
                        .build()
        );

        PaperChatToolRegistry.ToolExecutionResult specRes = toolRegistry.execute(
                100L, createComposition(), PaperChatToolRegistry.TOOL_GET_PAPER_SPECIFICATION, "{}"
        );
        assertThat(specRes.success()).isTrue();
        assertThat(specRes.proposal()).isNull();
        JsonNode specJson = objectMapper.readTree(specRes.output());
        assertThat(specJson.get("paperTitle").asString()).isEqualTo("高二物理卷");
        assertThat(specJson.get("scoreClosedLoop").asBoolean()).isFalse();

        QuestionBankItemVO bankQ = new QuestionBankItemVO();
        bankQ.setId(501L);
        bankQ.setQuestionType(QuestionType.SINGLE_CHOICE);
        bankQ.setStem("动量守恒定律应用题");
        bankQ.setDifficultyLevel(DifficultyLevel.HARD);
        when(questionBankService.queryQuestions(any(), any())).thenReturn(
                new PageResult<>(List.of(bankQ), PageRequest.of(0, 8), 1)
        );

        PaperChatToolRegistry.ToolExecutionResult searchRes = toolRegistry.execute(
                100L, createComposition(), PaperChatToolRegistry.TOOL_SEARCH_QUESTION_BANK,
                "{\"keyword\":\"动量\",\"difficultyLevel\":\"较难\",\"limit\":5}"
        );
        assertThat(searchRes.success()).isTrue();
        assertThat(searchRes.output()).contains("501").contains("动量守恒定律应用题");
    }

    @Test
    void 精修提案工具归一化选项枚举并生成BaseHash且绝不修改母题() {
        PaperCompositionVO comp = createComposition();
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(88L);
        kp.setName("牛顿第二定律");
        when(knowledgePointRepository.findBySubjectOrderByLevelAscSortOrderAsc(Subject.PHYSICS))
                .thenReturn(List.of(kp));

        String args = """
                {
                  "targetPaperItemId": "11",
                  "summary": "增强选项干扰项区分度",
                  "questionType": "单选",
                  "stem": "新题干内容",
                  "options": [
                    {"key": "a", "content": "A. 选项一"},
                    {"key": "B", "content": "B、选项二"}
                  ],
                  "answer": "A",
                  "analysis": "修订解析",
                  "difficultyLevel": "中等",
                  "difficultyValue": 65,
                  "cognitiveLevel": "C",
                  "knowledgePointNames": ["牛顿第二定律"],
                  "coreCompetencies": ["科学思维"]
                }
                """;

        PaperChatToolRegistry.ToolExecutionResult result = toolRegistry.execute(
                100L, comp, PaperChatToolRegistry.TOOL_PROPOSE_UPDATE_QUESTION, args
        );

        assertThat(result.success()).isTrue();
        assertThat(result.proposal()).isNotNull();
        PaperChatToolRegistry.GeneratedProposal proposal = result.proposal();
        assertThat(proposal.type()).isEqualTo(PaperChatToolRegistry.PROPOSAL_UPDATE_QUESTION);
        assertThat(proposal.status()).isEqualTo("PENDING");
        assertThat(proposal.baseHash()).isEqualTo(
                PaperContextSnapshotBuilder.computeQuestionBaseHash(comp.getItems().getFirst().getQuestion())
        );
        assertThat(proposal.payload())
                .containsEntry("targetPaperItemId", "11")
                .containsEntry("questionType", "SINGLE_CHOICE")
                .containsEntry("difficultyLevel", "MEDIUM")
                .containsEntry("cognitiveLevel", "APPLY")
                .containsEntry("difficultyValue", new BigDecimal("0.65"));
        assertThat(String.valueOf(proposal.payload().get("options")))
                .contains("\"key\":\"A\"")
                .contains("\"content\":\"选项一\"")
                .doesNotContain("A. 选项一");
        assertThat(proposal.payload()).containsKey("originalSnapshot");
        assertThat(proposal.payload()).containsEntry("knowledgePointIds", List.of("88"));

        // 绝不静默修改公共母题
        verify(questionBankService, never()).updateQuestion(any(), any());
        verify(questionBankService, never()).createQuestion(any());
    }

    @Test
    void 题组材料改写与题库换题提案校验目标与候选真实存在() {
        PaperCompositionVO comp = createComposition();

        PaperChatToolRegistry.ToolExecutionResult groupRes = toolRegistry.execute(
                100L, comp, PaperChatToolRegistry.TOOL_PROPOSE_UPDATE_GROUP_MATERIAL,
                "{\"targetPaperItemId\":\"12\",\"summary\":\"替换为2026上海科研情境\",\"overrideSharedMaterial\":\"新情境背景材料\"}"
        );
        assertThat(groupRes.success()).isTrue();
        assertThat(groupRes.proposal()).isNotNull();
        assertThat(groupRes.proposal().type()).isEqualTo(PaperChatToolRegistry.PROPOSAL_UPDATE_GROUP_MATERIAL);
        assertThat(groupRes.proposal().baseHash()).hasSize(16);

        QuestionBankItemVO candidate = new QuestionBankItemVO();
        candidate.setId(909L);
        candidate.setStem("题库候选优质单选");
        candidate.setQuestionType(QuestionType.SINGLE_CHOICE);
        candidate.setDifficultyLevel(DifficultyLevel.HARD);
        when(questionBankService.getQuestion(909L)).thenReturn(candidate);

        PaperChatToolRegistry.ToolExecutionResult replaceRes = toolRegistry.execute(
                100L, comp, PaperChatToolRegistry.TOOL_PROPOSE_REPLACE_FROM_BANK,
                "{\"targetPaperItemId\":\"11\",\"candidateQuestionId\":\"909\",\"reason\":\"提升本卷压轴区分度\"}"
        );
        assertThat(replaceRes.success()).isTrue();
        assertThat(replaceRes.proposal()).isNotNull();
        assertThat(replaceRes.proposal().type()).isEqualTo(PaperChatToolRegistry.PROPOSAL_REPLACE_FROM_BANK);
        assertThat(replaceRes.proposal().payload())
                .containsEntry("candidateQuestionId", "909")
                .containsKey("candidatePreview");
    }

    @Test
    void 工具参数中单反斜杠LaTeX命令自动补全转义且保留合法换行与双反斜杠() {
        PaperCompositionVO comp = createComposition();
        String rawArgsWithSingleBackslashLatex = """
                {
                  "targetPaperItemId": "11",
                  "summary": "修复公式转义",
                  "stem": "用$\\mathrm{Ca^{2+}}$和$\\frac{1}{2}\\times 10^{-4}$计算\\n第二行：$\\rightarrow \\beta$",
                  "answer": "A",
                  "analysis": "已正确转义的$\\\\mathrm{Na^+}$保持不变，未转义的$\\text{mol}$与$\\ce{H2O}$自动修复"
                }
                """;

        PaperChatToolRegistry.ToolExecutionResult res = toolRegistry.execute(
                100L, comp, PaperChatToolRegistry.TOOL_PROPOSE_UPDATE_QUESTION, rawArgsWithSingleBackslashLatex
        );

        assertThat(res.success()).isTrue();
        assertThat(res.proposal()).isNotNull();
        assertThat(res.proposal().payload().get("stem"))
                .isEqualTo("用$\\mathrm{Ca^{2+}}$和$\\frac{1}{2}\\times 10^{-4}$计算\n第二行：$\\rightarrow \\beta$");
        assertThat(res.proposal().payload().get("analysis"))
                .isEqualTo("已正确转义的$\\mathrm{Na^+}$保持不变，未转义的$\\text{mol}$与$\\ce{H2O}$自动修复");
    }

    private PaperCompositionVO createComposition() {
        PaperSectionVO sec = new PaperSectionVO();
        sec.setId(1L);
        sec.setName("一、选择题");

        QuestionBankItemVO q = new QuestionBankItemVO();
        q.setId(101L);
        q.setQuestionType(QuestionType.SINGLE_CHOICE);
        q.setStem("原题干");
        q.setOptions("[{\"key\":\"A\",\"content\":\"旧A\"}]");
        q.setAnswer("A");
        q.setAnalysis("旧解析");
        q.setDifficultyLevel(DifficultyLevel.EASY);
        q.setCognitiveLevel(CognitiveLevel.REMEMBER);

        PaperItemVO item1 = new PaperItemVO();
        item1.setId(11L);
        item1.setSectionId(1L);
        item1.setItemType(PaperItemType.STANDALONE);
        item1.setQuestionId(101L);
        item1.setDisplayNo("1");
        item1.setQuestion(q);

        QuestionGroupVO group = new QuestionGroupVO();
        group.setId(20L);
        group.setTitle("旧情境主题");
        group.setSharedMaterial("旧情境材料");
        group.setSubQuestions(List.of());

        PaperItemVO item2 = new PaperItemVO();
        item2.setId(12L);
        item2.setSectionId(1L);
        item2.setItemType(PaperItemType.GROUP);
        item2.setGroupId(20L);
        item2.setGroup(group);

        PaperCompositionVO comp = new PaperCompositionVO();
        comp.setPaperId(100L);
        comp.setTitle("测试卷");
        comp.setSubject(Subject.PHYSICS);
        comp.setSections(List.of(sec));
        comp.setItems(List.of(item1, item2));
        return comp;
    }
}
