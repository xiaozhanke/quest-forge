package com.xiaozhanke.questforge.blueprint;

import com.xiaozhanke.questforge.blueprint.BlueprintConfigDTO.DifficultyRatioTarget;
import com.xiaozhanke.questforge.constant.enums.ExamSpec;
import com.xiaozhanke.questforge.constant.enums.Subject;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 上海标准考试蓝图内置模板目录
 *
 * @author xiaozhanke
 */
public final class BlueprintTemplateCatalog {

    public static final String SH_BIO_GRADING = "SH_BIO_GRADING";
    public static final String SH_BIO_QUALIFYING = "SH_BIO_QUALIFYING";
    public static final String SH_GENERAL_EXAM = "SH_GENERAL_EXAM";

    private static final List<String> BIO_COMPETENCIES = List.of(
            "生命观念", "科学思维", "科学探究", "社会责任"
    );

    private static final List<BlueprintTemplateVO> TEMPLATES = List.of(
            buildBioGradingTemplate(),
            buildBioQualifyingTemplate(),
            buildGeneralExamTemplate()
    );

    private BlueprintTemplateCatalog() {
    }

    /**
     * 获取全部预设蓝图模板列表
     *
     * @return 模板列表
     */
    public static List<BlueprintTemplateVO> listTemplates() {
        return TEMPLATES;
    }

    /**
     * 按模板编码查找蓝图模板
     *
     * @param code 模板编码
     * @return 模板对象
     */
    public static Optional<BlueprintTemplateVO> findByCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        return TEMPLATES.stream()
                .filter(template -> template.getCode().equalsIgnoreCase(code.trim()))
                .findFirst();
    }

    private static BlueprintTemplateVO buildBioGradingTemplate() {
        Map<String, Integer> cognitiveRatio = new LinkedHashMap<>();
        cognitiveRatio.put("REMEMBER", 15);
        cognitiveRatio.put("UNDERSTAND", 30);
        cognitiveRatio.put("APPLY", 30);
        cognitiveRatio.put("ANALYZE", 25);

        Map<String, Integer> moduleRatio = new LinkedHashMap<>();
        moduleRatio.put("COMPULSORY", 40);
        moduleRatio.put("ELECTIVE_COMPULSORY", 60);

        BlueprintConfigDTO config = BlueprintConfigDTO.builder()
                .templateCode(SH_BIO_GRADING)
                .templateName("上海高中生物学等级考标准蓝图")
                .examSpec(ExamSpec.GRADING_EXAM)
                .targetFullScore(new BigDecimal("100"))
                .targetDuration(60)
                .targetDifficultyRatio(DifficultyRatioTarget.builder().easy(70).medium(20).hard(10).build())
                .targetPValueMin(new BigDecimal("0.70"))
                .targetPValueMax(new BigDecimal("0.75"))
                .targetCognitiveRatio(cognitiveRatio)
                .requiredCompetencies(BIO_COMPETENCIES)
                .moduleRatioTargets(moduleRatio)
                .build();

        return BlueprintTemplateVO.builder()
                .code(SH_BIO_GRADING)
                .name("上海高中生物学等级考")
                .subject(Subject.BIOLOGY)
                .examSpec(ExamSpec.GRADING_EXAM)
                .description("60分钟 / 100分 / 易:中:难 = 70:20:10 / 目标整卷 P 值 0.70～0.75，聚焦真实情境综合大题")
                .config(config)
                .build();
    }

    private static BlueprintTemplateVO buildBioQualifyingTemplate() {
        Map<String, Integer> cognitiveRatio = new LinkedHashMap<>();
        cognitiveRatio.put("REMEMBER", 35);
        cognitiveRatio.put("UNDERSTAND", 40);
        cognitiveRatio.put("APPLY", 20);
        cognitiveRatio.put("ANALYZE", 5);

        Map<String, Integer> moduleRatio = new LinkedHashMap<>();
        moduleRatio.put("COMPULSORY", 100);

        BlueprintConfigDTO config = BlueprintConfigDTO.builder()
                .templateCode(SH_BIO_QUALIFYING)
                .templateName("上海高中生物学合格考标准蓝图")
                .examSpec(ExamSpec.QUALIFYING_EXAM)
                .targetFullScore(new BigDecimal("100"))
                .targetDuration(60)
                .targetDifficultyRatio(DifficultyRatioTarget.builder().easy(80).medium(10).hard(10).build())
                .targetPValueMin(new BigDecimal("0.78"))
                .targetPValueMax(new BigDecimal("0.88"))
                .targetCognitiveRatio(cognitiveRatio)
                .requiredCompetencies(BIO_COMPETENCIES)
                .moduleRatioTargets(moduleRatio)
                .build();

        return BlueprintTemplateVO.builder()
                .code(SH_BIO_QUALIFYING)
                .name("上海高中生物学合格考")
                .subject(Subject.BIOLOGY)
                .examSpec(ExamSpec.QUALIFYING_EXAM)
                .description("60分钟 / 100分 / 易:中:难 = 80:10:10 / 目标整卷 P 值 0.78～0.88，覆盖必修达标要求")
                .config(config)
                .build();
    }

    private static BlueprintTemplateVO buildGeneralExamTemplate() {
        Map<String, Integer> cognitiveRatio = new LinkedHashMap<>();
        cognitiveRatio.put("REMEMBER", 20);
        cognitiveRatio.put("UNDERSTAND", 35);
        cognitiveRatio.put("APPLY", 30);
        cognitiveRatio.put("ANALYZE", 15);

        BlueprintConfigDTO config = BlueprintConfigDTO.builder()
                .templateCode(SH_GENERAL_EXAM)
                .templateName("上海通用质量监控卷标准蓝图")
                .examSpec(ExamSpec.CUSTOM)
                .targetFullScore(new BigDecimal("100"))
                .targetDuration(90)
                .targetDifficultyRatio(DifficultyRatioTarget.builder().easy(70).medium(20).hard(10).build())
                .targetPValueMin(new BigDecimal("0.70"))
                .targetPValueMax(new BigDecimal("0.80"))
                .targetCognitiveRatio(cognitiveRatio)
                .requiredCompetencies(List.of())
                .build();

        return BlueprintTemplateVO.builder()
                .code(SH_GENERAL_EXAM)
                .name("上海通用质量监控卷模板")
                .subject(null)
                .examSpec(ExamSpec.CUSTOM)
                .description("90分钟 / 100分 / 易:中:难 = 70:20:10 / 目标整卷 P 值 0.70～0.80，适用于区校期中期末质量监控")
                .config(config)
                .build();
    }

}
