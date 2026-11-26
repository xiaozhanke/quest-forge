package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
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

import java.time.LocalDateTime;

/**
 * 情境题组 / 综合大题实体类
 * <p>承载真实科研、生态或社会生活情境主题与共享背景材料。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE question_group SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "question_group", indexes = {
        @Index(name = "idx_qgroup_subject", columnList = "subject"),
        @Index(name = "idx_qgroup_grade", columnList = "grade"),
        @Index(name = "idx_qgroup_context_type", columnList = "context_type"),
        @Index(name = "idx_qgroup_status", columnList = "status"),
        @Index(name = "idx_qgroup_source_year", columnList = "source_year")
})
@Comment("情境题组表")
public class QuestionGroup extends BaseEntity {

    @Comment("学科")
    @Column(length = 50)
    @Enumerated(EnumType.STRING)
    private Subject subject;

    @Comment("年级")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private Grade grade;

    @Comment("情境主题名称")
    @Column(nullable = false)
    private String title;

    @Comment("共享背景材料 (Markdown + LaTeX)")
    @Column(columnDefinition = "TEXT")
    private String sharedMaterial;

    @Comment("背景情境类型")
    @Column(length = 40)
    @Enumerated(EnumType.STRING)
    private ContextType contextType;

    @Comment("来源年份")
    @Column(length = 10)
    private String sourceYear;

    @Comment("来源地区")
    @Column(length = 100)
    private String sourceRegion;

    @Comment("来源试卷类型")
    @Column(length = 50)
    @Enumerated(EnumType.STRING)
    private PaperType sourcePaperType;

    @Comment("审核状态")
    @Column(nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private ReviewStatus status = ReviewStatus.DRAFT;

    @Comment("审核人")
    @Column(length = 100)
    private String reviewedBy;

    @Comment("审核时间")
    private LocalDateTime reviewedTime;

}
