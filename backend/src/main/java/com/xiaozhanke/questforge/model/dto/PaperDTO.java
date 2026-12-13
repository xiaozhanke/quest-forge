package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.enums.Grade;
import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.ReviewStatus;
import com.xiaozhanke.questforge.enums.Semester;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseDTO;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.List;

/**
 * 试卷数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试卷数据传输对象")
public class PaperDTO extends BaseDTO {

    /**
     * 试卷标题
     */
    @Schema(description = "试卷标题")
    @NotBlank(message = "标题不能为空", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private String title;

    /**
     * 学科
     */
    @Schema(description = "学科")
    private Subject subject;

    /**
     * 年级
     */
    @Schema(description = "年级")
    private Grade grade;

    /**
     * 年份
     */
    @Schema(description = "年份")
    private String year;

    /**
     * 学期
     */
    @Schema(description = "学期")
    private Semester semester;

    /**
     * 地区
     */
    @Schema(description = "地区")
    private String region;

    /**
     * 试卷类型
     */
    @Schema(description = "试卷类型")
    private PaperType paperType;

    /**
     * 试卷满分
     */
    @Schema(description = "试卷满分")
    @DecimalMin(
            value = "0.0",
            inclusive = false,
            message = "满分必须大于0",
            groups = {ValidationGroups.Create.class, ValidationGroups.Update.class}
    )
    @Digits(
            integer = 3,
            fraction = 2,
            message = "满分格式错误，整数部分最多3位，小数部分最多2位",
            groups = {ValidationGroups.Create.class, ValidationGroups.Update.class}
    )
    private BigDecimal fullScore;

    /**
     * 考试时长 (分钟)
     */
    @Schema(description = "考试时长 (分钟)")
    @Min(value = 1, message = "考试时长必须大于0", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private Integer duration;

    /**
     * 来源类型
     */
    @Schema(description = "来源类型")
    @NotNull(message = "来源类型不能为空", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private PaperSourceType sourceType;

    /**
     * 排除的来源类型（仅用于分页查询过滤，如组卷工坊排除历史上传原卷 UPLOAD）
     */
    @Schema(description = "排除的来源类型（仅用于查询过滤）")
    private PaperSourceType excludeSourceType;

    /**
     * 考生注意 / 考试说明（可选，多行文本）
     */
    @Schema(description = "考生注意 / 考试说明")
    private String examNotice;

    /**
     * 关联文件 ID
     */
    @Schema(description = "关联文件 ID")
    private Long fileId;

    /**
     * 包含的试题 ID 列表
     */
    @Schema(description = "包含的试题 ID 列表")
    private List<Long> questionIds;

    /**
     * 多维细目表蓝图配置 (JSON)
     */
    @Schema(description = "多维细目表蓝图配置 (JSON)")
    private String blueprintConfig;

    /**
     * 审核状态
     */
    @Schema(description = "审核状态")
    private ReviewStatus status;

    /**
     * 组卷时直接携带的大题栏目列表（可选，支持从试题篮一步新建组卷）
     */
    @Schema(description = "大题栏目列表")
    private List<PaperItemsSaveDTO.SectionSaveDTO> sections;

    /**
     * 组卷时直接携带的编排项列表（可选，支持从试题篮一步新建组卷）
     */
    @Schema(description = "编排项列表")
    private List<PaperItemsSaveDTO.ItemSaveDTO> items;

}
