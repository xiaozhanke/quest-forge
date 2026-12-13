package com.xiaozhanke.questforge.model.vo;

import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.enums.Grade;
import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.ReviewStatus;
import com.xiaozhanke.questforge.enums.Subject;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 试卷结构化编排总览视图对象
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "试卷编排总览")
public class PaperCompositionVO {

    @Schema(description = "试卷 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long paperId;

    @Schema(description = "试卷标题")
    private String title;

    @Schema(description = "学科")
    private Subject subject;

    @Schema(description = "年级")
    private Grade grade;

    @Schema(description = "试卷类型")
    private PaperType paperType;

    @Schema(description = "来源类型")
    private PaperSourceType sourceType;

    @Schema(description = "审核发布状态")
    private ReviewStatus status;

    @Schema(description = "适用地区")
    private String region;

    @Schema(description = "考生注意 / 考试说明")
    private String examNotice;

    @Schema(description = "试卷满分")
    private BigDecimal fullScore;

    @Schema(description = "考试时长（分钟）")
    private Integer duration;

    @Schema(description = "大题栏目列表")
    private List<PaperSectionVO> sections;

    @Schema(description = "编排项列表")
    private List<PaperItemVO> items;

}
