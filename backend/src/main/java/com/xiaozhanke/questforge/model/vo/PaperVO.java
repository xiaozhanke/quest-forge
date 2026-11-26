package com.xiaozhanke.questforge.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.constant.enums.ExamSpec;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperSourceType;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.constant.enums.Semester;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.List;

/**
 * 试卷视图类
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试卷")
public class PaperVO extends BaseVO {

    /**
     * 试卷标题
     */
    @Schema(description = "试卷标题")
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
    private BigDecimal fullScore;

    /**
     * 考试时长 (分钟)
     */
    @Schema(description = "考试时长 (分钟)")
    private Integer duration;

    /**
     * 来源类型
     */
    @Schema(description = "来源类型")
    private PaperSourceType sourceType;

    /**
     * 关联文件 ID
     */
    @Schema(description = "关联文件 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long fileId;

    /**
     * 包含的试题数量
     */
    @Schema(description = "试题数量")
    private Integer questionCount;

    /**
     * 章节列表
     */
    @Schema(description = "章节列表")
    private List<PaperSectionVO> sections;

    /**
     * 试题列表（兼容旧版 PaperQuestion）
     */
    @Schema(description = "试题列表（兼容旧版）")
    private List<PaperQuestionVO> questions;

    /**
     * 新版试卷编排项列表（独立母题与情境题组）
     */
    @Schema(description = "新版试卷编排项列表")
    private List<PaperItemVO> items;


    /**
     * 创建者
     */
    @Schema(description = "创建者")
    private String creator;

    /**
     * 考试规格
     */
    @Schema(description = "考试规格")
    private ExamSpec examSpec;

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

}
