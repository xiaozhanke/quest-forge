package com.xiaozhanke.questforge.blueprint;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.xiaozhanke.questforge.blueprint.SpecificationTableVO.DimensionStatVO;
import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.DifficultyLevel;
import com.xiaozhanke.questforge.constant.enums.ExamSpec;
import com.xiaozhanke.questforge.constant.enums.ModuleType;
import com.xiaozhanke.questforge.constant.enums.PaperItemType;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.constant.enums.ThinkingLevel;
import com.xiaozhanke.questforge.model.dto.SubItemOverrideDTO;
import com.xiaozhanke.questforge.model.entity.KnowledgePoint;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.PaperItemVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupVO;
import com.xiaozhanke.questforge.repository.KnowledgePointRepository;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.service.PaperService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * {@link SpecificationTableService} 多维细目表计算与合规校验单元测试
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class SpecificationTableServiceTest {

    @Mock
    private PaperRepository paperRepository;
    @Mock
    private PaperQuestionRepository paperQuestionRepository;
    @Mock
    private KnowledgePointRepository knowledgePointRepository;
    @Mock
    private PaperService paperService;

    private ObjectMapper objectMapper;
    private SpecificationTableService specificationTableService;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().build();
        specificationTableService = new SpecificationTableService(
                paperRepository,
                paperQuestionRepository,
                knowledgePointRepository,
                paperService,
                objectMapper
        );
    }

    @Test
    void 内置上海标准考试蓝图模板参数完整准确() {
        List<BlueprintTemplateVO> templates = specificationTableService.listTemplates();
        assertThat(templates).hasSize(3);

        BlueprintTemplateVO grading = BlueprintTemplateCatalog.findByCode("SH_BIO_GRADING").orElseThrow();
        assertThat(grading.getExamSpec()).isEqualTo(ExamSpec.GRADING_EXAM);
        assertThat(grading.getConfig().getTargetFullScore()).isEqualByComparingTo("100");
        assertThat(grading.getConfig().getTargetDuration()).isEqualTo(60);
        assertThat(grading.getConfig().getTargetDifficultyRatio().getEasy()).isEqualTo(70);
        assertThat(grading.getConfig().getTargetDifficultyRatio().getMedium()).isEqualTo(20);
        assertThat(grading.getConfig().getTargetDifficultyRatio().getHard()).isEqualTo(10);
        assertThat(grading.getConfig().getTargetPValueMin()).isEqualByComparingTo("0.70");
        assertThat(grading.getConfig().getTargetPValueMax()).isEqualByComparingTo("0.75");

        BlueprintTemplateVO qualifying = BlueprintTemplateCatalog.findByCode("SH_BIO_QUALIFYING").orElseThrow();
        assertThat(qualifying.getExamSpec()).isEqualTo(ExamSpec.QUALIFYING_EXAM);
        assertThat(qualifying.getConfig().getTargetDifficultyRatio().getEasy()).isEqualTo(80);
        assertThat(qualifying.getConfig().getTargetPValueMin()).isEqualByComparingTo("0.78");
        assertThat(qualifying.getConfig().getTargetPValueMax()).isEqualByComparingTo("0.88");
    }

    @Test
    void 绑定生物等级考蓝图后实时计算总分闭环加权P值与子问微调() throws Exception {
        Paper paper = new Paper();
        ReflectionTestUtils.setField(paper, "id", 1L);
        paper.setTitle("2026年上海市高中生物学等级考模拟卷");
        paper.setSubject(Subject.BIOLOGY);
        paper.setExamSpec(ExamSpec.CUSTOM);

        BlueprintConfigDTO gradingConfig = BlueprintTemplateCatalog.findByCode("SH_BIO_GRADING")
                .orElseThrow().getConfig();
        paper.setBlueprintConfig(objectMapper.writeValueAsString(gradingConfig));
        paper.setFullScore(new BigDecimal("100"));
        paper.setDuration(60);

        when(paperRepository.findById(1L)).thenReturn(Optional.of(paper));
        when(paperRepository.save(any(Paper.class))).thenAnswer(inv -> inv.getArgument(0));

        KnowledgePoint kp1 = new KnowledgePoint();
        ReflectionTestUtils.setField(kp1, "id", 22L);
        kp1.setName("光合作用");
        kp1.setModuleType(ModuleType.COMPULSORY);
        when(knowledgePointRepository.findAllById(any())).thenReturn(List.of(kp1));

        // 构造：70分容易题(P=0.82) + 20分中等题(P=0.60) + 10分较难题(P=0.36)
        // 加权P值 = (70*0.82 + 20*0.60 + 10*0.36) / 100 = (57.4 + 12.0 + 3.6) / 100 = 0.73
        PaperSectionVO sec1 = new PaperSectionVO();
        sec1.setId(10L);
        sec1.setName("一、选择题");
        PaperSectionVO sec2 = new PaperSectionVO();
        sec2.setId(11L);
        sec2.setName("二、综合题");

        QuestionBankItemVO q1 = buildQuestion(101L, QuestionType.SINGLE_CHOICE, "0.82", DifficultyLevel.EASY,
                CognitiveLevel.REMEMBER, ThinkingLevel.LEVEL_1, ContextType.PURE_DISCIPLINE,
                "[\"生命观念\"]", List.of(22L), List.of("光合作用"), "70");
        PaperItemVO item1 = new PaperItemVO();
        item1.setId(1001L);
        item1.setSectionId(10L);
        item1.setSectionName("一、选择题");
        item1.setItemType(PaperItemType.STANDALONE);
        item1.setQuestionId(101L);
        item1.setDisplayNo("1");
        item1.setScore(new BigDecimal("70"));
        item1.setQuestion(q1);

        // 题组包含 3 道子题，其中第 3 道通过 subItemOverrides 隐藏，第 1 道微调为 20 分，第 2 道 10 分
        QuestionBankItemVO sub1 = buildQuestion(201L, QuestionType.NUMBER_SELECTION, "0.60", DifficultyLevel.MEDIUM,
                CognitiveLevel.UNDERSTAND, ThinkingLevel.LEVEL_2, ContextType.ACADEMIC_FRONTIER,
                "[\"科学思维\"]", List.of(22L), List.of("光合作用"), "12");
        sub1.setSubOrder(1);
        QuestionBankItemVO sub2 = buildQuestion(202L, QuestionType.ESSAY, "0.36", DifficultyLevel.HARD,
                CognitiveLevel.ANALYZE, ThinkingLevel.LEVEL_3, ContextType.ACADEMIC_FRONTIER,
                "[\"科学探究\",\"社会责任\"]", List.of(22L), List.of("光合作用"), "10");
        sub2.setSubOrder(2);
        QuestionBankItemVO subHidden = buildQuestion(203L, QuestionType.ESSAY, "0.20", DifficultyLevel.HARD,
                CognitiveLevel.ANALYZE, ThinkingLevel.LEVEL_3, ContextType.ACADEMIC_FRONTIER,
                "[\"科学探究\"]", List.of(22L), List.of("光合作用"), "8");
        subHidden.setSubOrder(3);

        QuestionGroupVO group = new QuestionGroupVO();
        group.setId(500L);
        group.setTitle("高寒草甸生态调控");
        group.setSubQuestions(List.of(sub1, sub2, subHidden));

        PaperItemVO item2 = new PaperItemVO();
        item2.setId(1002L);
        item2.setSectionId(11L);
        item2.setSectionName("二、综合题");
        item2.setItemType(PaperItemType.GROUP);
        item2.setGroupId(500L);
        item2.setDisplayNo("2");
        item2.setScore(new BigDecimal("30"));
        item2.setGroup(group);
        item2.setSubItemOverrides(Map.of(
                "201", new SubItemOverrideDTO(new BigDecimal("20"), Boolean.FALSE),
                "203", new SubItemOverrideDTO(new BigDecimal("8"), Boolean.TRUE)
        ));

        PaperCompositionVO comp = new PaperCompositionVO();
        comp.setPaperId(1L);
        comp.setSections(List.of(sec1, sec2));
        comp.setItems(List.of(item1, item2));
        when(paperService.getPaperComposition(1L)).thenReturn(comp);

        BlueprintConfigDTO bindRequest = BlueprintConfigDTO.builder().templateCode("SH_BIO_GRADING").build();
        SpecificationTableVO result = specificationTableService.bindBlueprint(1L, bindRequest);

        assertThat(result.isScoreClosedLoop()).isTrue();
        assertThat(result.getActualTotalScore()).isEqualByComparingTo("100");
        assertThat(result.getTotalQuestionCount()).isEqualTo(3);
        assertThat(result.getEstimatedDifficultyP()).isEqualByComparingTo("0.73");
        assertThat(result.getAlerts()).isEmpty();
        assertThat(result.getRows()).extracting(SpecificationRowVO::getDisplayNo)
                .containsExactly("1", "2(1)", "2(2)");

        DimensionStatVO easyStat = result.getDifficultyStats().stream()
                .filter(s -> "EASY".equals(s.getCode())).findFirst().orElseThrow();
        assertThat(easyStat.getActualRatio()).isEqualByComparingTo("70.0");
    }

    @Test
    void 总分未闭环难度偏离与素养缺失时准确生成合规告警() throws Exception {
        Paper paper = new Paper();
        ReflectionTestUtils.setField(paper, "id", 2L);
        paper.setTitle("合规告警测试卷");
        paper.setSubject(Subject.BIOLOGY);
        paper.setFullScore(new BigDecimal("100"));

        BlueprintConfigDTO gradingConfig = BlueprintTemplateCatalog.findByCode("SH_BIO_GRADING")
                .orElseThrow().getConfig();
        paper.setBlueprintConfig(objectMapper.writeValueAsString(gradingConfig));

        when(paperRepository.findById(2L)).thenReturn(Optional.of(paper));

        // 全卷仅 1 道 40 分较难题(P=0.30)，仅含“生命观念”
        QuestionBankItemVO hardQ = buildQuestion(301L, QuestionType.ESSAY, "0.30", DifficultyLevel.HARD,
                CognitiveLevel.ANALYZE, ThinkingLevel.LEVEL_3, ContextType.SOCIAL_PRODUCTION,
                "[\"生命观念\"]", List.of(), List.of(), "40");
        PaperItemVO item = new PaperItemVO();
        item.setId(2001L);
        item.setItemType(PaperItemType.STANDALONE);
        item.setQuestionId(301L);
        item.setDisplayNo("1");
        item.setScore(new BigDecimal("40"));
        item.setQuestion(hardQ);

        PaperCompositionVO comp = new PaperCompositionVO();
        comp.setPaperId(2L);
        comp.setSections(List.of());
        comp.setItems(List.of(item));
        when(paperService.getPaperComposition(2L)).thenReturn(comp);

        SpecificationTableVO table = specificationTableService.computeSpecification(2L);

        assertThat(table.isScoreClosedLoop()).isFalse();
        assertThat(table.getActualTotalScore()).isEqualByComparingTo("40");
        assertThat(table.getAlerts()).extracting(SpecificationAlertVO::getCode)
                .contains("SCORE_MISMATCH", "DIFFICULTY_RATIO_DEVIATION", "P_VALUE_OUT_OF_RANGE", "COMPETENCY_MISSING");
    }

    private QuestionBankItemVO buildQuestion(Long id,
                                             QuestionType type,
                                             String pValue,
                                             DifficultyLevel diffLevel,
                                             CognitiveLevel cogLevel,
                                             ThinkingLevel thinkLevel,
                                             ContextType ctxType,
                                             String competenciesJson,
                                             List<Long> kpIds,
                                             List<String> kpNames,
                                             String score) {
        QuestionBankItemVO vo = new QuestionBankItemVO();
        vo.setId(id);
        vo.setQuestionType(type);
        vo.setStem("测试题干 " + id);
        vo.setDifficultyValue(new BigDecimal(pValue));
        vo.setDifficultyLevel(diffLevel);
        vo.setCognitiveLevel(cogLevel);
        vo.setThinkingLevel(thinkLevel);
        vo.setContextType(ctxType);
        vo.setCoreCompetencies(competenciesJson);
        vo.setKnowledgePointIds(kpIds);
        vo.setKnowledgePointNames(kpNames);
        vo.setRecommendedScore(new BigDecimal(score));
        return vo;
    }

}
