package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.enums.PaperItemType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 试卷大题栏目与编排项保存请求参数
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "试卷编排保存参数")
public class PaperItemsSaveDTO {

    /**
     * 试卷标题（可选，传入时同步更新试卷标题）
     */
    @Schema(description = "试卷标题")
    private String title;

    /**
     * 适用地区（可选，传入时同步更新适用地区）
     */
    @Schema(description = "适用地区")
    private String region;

    /**
     * 考生注意 / 考试说明（可选，传入空串时清空）
     */
    @Schema(description = "考生注意 / 考试说明")
    private String examNotice;

    /**
     * 试卷满分（可选，传入时同步更新试卷满分）
     */
    @Schema(description = "试卷满分")
    private BigDecimal fullScore;

    /**
     * 考试时长（分钟，可选）
     */
    @Schema(description = "考试时长（分钟）")
    private Integer duration;

    /**
     * 大题栏目列表（传入时按顺序重建试卷栏目；为 null 时保留现有栏目）
     */
    @Valid
    @Schema(description = "大题栏目列表")
    private List<SectionSaveDTO> sections;

    /**
     * 试卷编排项列表（支持独立母题与情境题组）
     */
    @Valid
    @Schema(description = "试卷编排项列表")
    private List<ItemSaveDTO> items;

    /**
     * 试卷大题栏目保存项
     */
    @Data
    @Schema(description = "大题栏目保存项")
    public static class SectionSaveDTO {

        /**
         * 原栏目 ID（用于将原栏目下的题目映射到重建后的栏目）
         */
        @Schema(description = "原栏目 ID")
        private Long id;

        /**
         * 栏目名称（如“一、选择题”）
         */
        @Schema(description = "栏目名称")
        private String name;

        /**
         * 栏目说明或背景材料
         */
        @Schema(description = "栏目说明或背景材料")
        private String material;

        /**
         * 排序序号
         */
        @Schema(description = "排序序号")
        private Integer sortOrder;
    }

    /**
     * 试卷编排明细保存项
     */
    @Data
    @Schema(description = "试卷编排明细保存项")
    public static class ItemSaveDTO {

        /**
         * 目标栏目 ID
         */
        @Schema(description = "所属大题栏目 ID")
        private Long sectionId;

        /**
         * 目标栏目在 sections 列表中的下标（0 起，便于新建栏目时直接关联）
         */
        @Schema(description = "所属栏目下标（0 起）")
        private Integer sectionIndex;

        /**
         * 编排项类型（STANDALONE / GROUP）
         */
        @NotNull(message = "编排项类型不能为空")
        @Schema(description = "编排项类型")
        private PaperItemType itemType;

        /**
         * 独立母题 ID（itemType=STANDALONE 时必填）
         */
        @Schema(description = "独立母题 ID")
        private Long questionId;

        /**
         * 情境题组 ID（itemType=GROUP 时必填）
         */
        @Schema(description = "情境题组 ID")
        private Long groupId;

        /**
         * 卷面显示题号
         */
        @Schema(description = "卷面题号")
        private String displayNo;

        /**
         * 本卷赋予该题/题组的总分
         */
        @Schema(description = "本卷分值")
        private BigDecimal score;

        /**
         * 情境题组子问分值微调、显隐与单题替换配置（Key 为原槽位子题 ID 字符串）
         */
        @Schema(description = "子问微调配置")
        private Map<String, SubItemOverrideDTO> subItemOverrides;

        /**
         * 本卷覆写的情境题组标题（可选，不修改题库原大题）
         */
        @Schema(description = "本卷覆写的情境题组标题")
        private String overrideTitle;

        /**
         * 本卷覆写的情境题组开篇共享背景材料（可选，不修改题库原大题）
         */
        @Schema(description = "本卷覆写的情境题组开篇共享背景材料")
        private String overrideSharedMaterial;

        /**
         * 卷内排序序号
         */
        @Schema(description = "排序序号")
        private Integer sortOrder;
    }

}
