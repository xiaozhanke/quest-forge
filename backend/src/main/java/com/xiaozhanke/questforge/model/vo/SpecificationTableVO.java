package com.xiaozhanke.questforge.model.vo;

import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.Subject;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import com.xiaozhanke.questforge.model.dto.BlueprintConfigDTO;

/**
 * 整卷命题多维细目表实时统计与校验结果视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "整卷命题多维细目表")
public class SpecificationTableVO {

    @Schema(description = "试卷 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long paperId;

    @Schema(description = "试卷标题")
    private String paperTitle;

    @Schema(description = "学科")
    private Subject subject;

    @Schema(description = "试卷类型")
    private PaperType paperType;

    @Schema(description = "当前生效蓝图配置")
    private BlueprintConfigDTO blueprintConfig;

    @Schema(description = "蓝图目标满分")
    private BigDecimal targetFullScore;

    @Schema(description = "实际卷面总分")
    private BigDecimal actualTotalScore;

    @Schema(description = "总分是否闭环")
    private boolean scoreClosedLoop;

    @Schema(description = "考试时长（分钟）")
    private Integer duration;

    @Schema(description = "编排大项数（独立题与题组计项）")
    private Integer totalItemCount;

    @Schema(description = "展开后实际小题总数")
    private Integer totalQuestionCount;

    @Schema(description = "整卷加权预估难度 P 值")
    private BigDecimal estimatedDifficultyP;

    @Schema(description = "大题栏目汇总")
    private List<SectionSummaryVO> sectionSummaries;

    @Schema(description = "难易程度分布统计")
    private List<DimensionStatVO> difficultyStats;

    @Schema(description = "认知水平分布统计（A/B/C/D）")
    private List<DimensionStatVO> cognitiveStats;

    @Schema(description = "思维层级分布统计")
    private List<DimensionStatVO> thinkingStats;

    @Schema(description = "情境类型分布统计")
    private List<DimensionStatVO> contextStats;

    @Schema(description = "学科核心素养覆盖统计")
    private List<DimensionStatVO> competencyStats;

    @Schema(description = "知识点覆盖统计")
    private List<DimensionStatVO> knowledgePointStats;

    @Schema(description = "逐题细目表行")
    private List<SpecificationRowVO> rows;

    @Schema(description = "合规校验告警列表")
    private List<SpecificationAlertVO> alerts;

    /**
     * 大题栏目分值与题量汇总
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "大题栏目汇总")
    public static class SectionSummaryVO {

        @Schema(description = "大题栏目 ID")
        @JsonSerialize(using = ToStringSerializer.class)
        private Long sectionId;

        @Schema(description = "大题栏目名称")
        private String sectionName;

        @Schema(description = "包含小题数")
        private Integer questionCount;

        @Schema(description = "栏目小计分值")
        private BigDecimal totalScore;
    }

    /**
     * 通用多维统计指标项
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "维度分布统计项")
    public static class DimensionStatVO {

        @Schema(description = "维度项编码")
        private String code;

        @Schema(description = "维度项名称")
        private String label;

        @Schema(description = "覆盖题数")
        private Integer questionCount;

        @Schema(description = "分值小计")
        private BigDecimal score;

        @Schema(description = "实际分值占比（%）")
        private BigDecimal actualRatio;

        @Schema(description = "蓝图目标占比（%）")
        private BigDecimal targetRatio;
    }

}
