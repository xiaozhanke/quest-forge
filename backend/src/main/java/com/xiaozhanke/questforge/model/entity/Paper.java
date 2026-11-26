package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.enums.ExamSpec;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperSourceType;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.constant.enums.Semester;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.math.BigDecimal;

/**
 * 试卷实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE paper SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "paper", indexes = {
        @Index(name = "idx_paper_subject", columnList = "subject"),
        @Index(name = "idx_paper_grade", columnList = "grade"),
        @Index(name = "idx_paper_year", columnList = "paper_year"),
        @Index(name = "idx_paper_region", columnList = "region"),
        @Index(name = "idx_paper_type", columnList = "paper_type"),
        @Index(name = "idx_paper_source_type", columnList = "source_type"),
        @Index(name = "idx_paper_title", columnList = "title")
})
@Comment("试卷信息表")
public class Paper extends BaseEntity {

    /**
     * 试卷标题
     */
    @Comment("试卷标题")
    @Column(nullable = false)
    private String title;

    /**
     * 学科
     */
    @Comment("学科")
    @Column(length = 50)
    @Enumerated(EnumType.STRING)
    private Subject subject;

    /**
     * 年级
     */
    @Comment("年级")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private Grade grade;

    /**
     * 年份
     */
    @Comment("年份")
    @Column(name = "paper_year", length = 10)
    private String year;

    /**
     * 学期
     */
    @Comment("学期")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private Semester semester;

    /**
     * 地区
     */
    @Comment("地区")
    private String region;

    /**
     * 试卷类型
     */
    @Comment("试卷类型")
    @Column(length = 50)
    @Enumerated(EnumType.STRING)
    private PaperType paperType;

    /**
     * 试卷满分
     */
    @Comment("试卷满分")
    @Column(precision = 5, scale = 2)
    private BigDecimal fullScore;

    /**
     * 考试时长 (分钟)
     */
    @Comment("考试时长 (分钟)")
    private Integer duration;

    /**
     * 来源类型
     */
    @Comment("来源类型")
    @Column(nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private PaperSourceType sourceType;

    /**
     * 关联文件 ID
     */
    @Comment("关联文件 ID")
    private Long fileId;

    /**
     * 考试规格（合格考 / 等级考 / 自定义）
     */
    @Comment("考试规格")
    @Column(length = 30)
    @Enumerated(EnumType.STRING)
    private ExamSpec examSpec = ExamSpec.CUSTOM;

    /**
     * 多维细目表蓝图配置 (JSON)
     */
    @Comment("多维细目表蓝图配置 (JSON)")
    @Column(columnDefinition = "TEXT")
    private String blueprintConfig;

    /**
     * 试卷审核发布状态
     */
    @Comment("试卷状态")
    @Column(nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private ReviewStatus status = ReviewStatus.DRAFT;

}
