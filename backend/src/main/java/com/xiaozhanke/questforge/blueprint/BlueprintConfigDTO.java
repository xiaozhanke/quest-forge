package com.xiaozhanke.questforge.blueprint;

import com.xiaozhanke.questforge.constant.enums.ExamSpec;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 组卷多维细目表蓝图配置数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "试卷多维细目表蓝图配置")
public class BlueprintConfigDTO {

    @Schema(description = "来源蓝图模板编码（如 SH_BIO_GRADING）")
    private String templateCode;

    @Schema(description = "蓝图名称")
    private String templateName;

    @Schema(description = "考试规格（绑定时同步更新试卷 examSpec）")
    private ExamSpec examSpec;

    @Schema(description = "目标卷面满分")
    private BigDecimal targetFullScore;

    @Schema(description = "目标考试时长（分钟）")
    private Integer targetDuration;

    @Schema(description = "目标难易比例（易:中:难，单位为百分比）")
    private DifficultyRatioTarget targetDifficultyRatio;

    @Schema(description = "整卷目标预估难度 P 值下限")
    private BigDecimal targetPValueMin;

    @Schema(description = "整卷目标预估难度 P 值上限")
    private BigDecimal targetPValueMax;

    @Schema(description = "认知水平建议目标占比（Key: REMEMBER/UNDERSTAND/APPLY/ANALYZE）")
    private Map<String, Integer> targetCognitiveRatio;

    @Schema(description = "要求覆盖的学科核心素养列表")
    private List<String> requiredCompetencies;

    @Schema(description = "课程模块目标分值占比（Key: COMPULSORY/ELECTIVE_COMPULSORY）")
    private Map<String, Integer> moduleRatioTargets;

    /**
     * 难易梯度比例目标
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "难易比例目标（易:中:难）")
    public static class DifficultyRatioTarget {

        @Schema(description = "容易题目标占比（%）")
        private Integer easy;

        @Schema(description = "中等题目标占比（%）")
        private Integer medium;

        @Schema(description = "较难题目标占比（%）")
        private Integer hard;
    }

}
