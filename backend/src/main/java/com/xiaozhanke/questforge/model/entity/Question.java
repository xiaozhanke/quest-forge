package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.DifficultyLevel;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.constant.enums.ThinkingLevel;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 题库母题实体类
 * <p>脱离具体试卷独立存在，支持作为独立单题（groupId 为空）或情境题组子题。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE question SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "question", indexes = {
        @Index(name = "idx_q_group_id", columnList = "group_id"),
        @Index(name = "idx_q_subject", columnList = "subject"),
        @Index(name = "idx_q_grade", columnList = "grade"),
        @Index(name = "idx_q_type", columnList = "question_type"),
        @Index(name = "idx_q_diff_lvl", columnList = "difficulty_level"),
        @Index(name = "idx_q_cog_lvl", columnList = "cognitive_level"),
        @Index(name = "idx_q_think_lvl", columnList = "thinking_level"),
        @Index(name = "idx_q_ctx_type", columnList = "context_type"),
        @Index(name = "idx_q_status", columnList = "status"),
        @Index(name = "idx_q_source_year", columnList = "source_year")
})
@Comment("题库母题表")
public class Question extends BaseEntity {

    @Comment("所属情境题组 ID（为空表示独立单题）")
    @Column(name = "group_id", insertable = false, updatable = false)
    private Long groupId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", foreignKey = @ForeignKey(name = "fk_question_group"))
    @ToString.Exclude
    private QuestionGroup questionGroup;

    @Comment("在题组内的子问序号")
    private Integer subOrder = 0;

    @Comment("子问前追加的局部补充材料 (Markdown + LaTeX)")
    @Column(columnDefinition = "TEXT")
    private String localMaterial;

    @Comment("学科")
    @Column(length = 50)
    @Enumerated(EnumType.STRING)
    private Subject subject;

    @Comment("年级")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private Grade grade;

    @Comment("题型")
    @Column(length = 50)
    @Enumerated(EnumType.STRING)
    private QuestionType questionType;

    @Comment("题干 (Markdown + LaTeX)")
    @Column(columnDefinition = "TEXT")
    private String stem;

    @Comment("选项 JSON 数组")
    @Column(columnDefinition = "TEXT")
    private String options;

    @Comment("标准答案 (Markdown + LaTeX)")
    @Column(columnDefinition = "TEXT")
    private String answer;

    @Comment("分步采分点评分标准 (JSON)")
    @Column(columnDefinition = "TEXT")
    private String scoringRubric;

    @Comment("解析 (Markdown + LaTeX)")
    @Column(columnDefinition = "TEXT")
    private String analysis;

    @Comment("难度系数 P 值 (0.00~1.00)")
    @Column(precision = 4, scale = 2)
    private BigDecimal difficultyValue;

    @Comment("难度等级")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private DifficultyLevel difficultyLevel;

    @Comment("认知水平")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private CognitiveLevel cognitiveLevel;

    @Comment("思维层级")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private ThinkingLevel thinkingLevel;

    @Comment("情境类型")
    @Column(length = 40)
    @Enumerated(EnumType.STRING)
    private ContextType contextType;

    @Comment("学科核心素养标签数组 (JSON)")
    @Column(columnDefinition = "TEXT")
    private String coreCompetencies;

    @Comment("建议默认分值")
    @Column(precision = 5, scale = 2)
    private BigDecimal recommendedScore;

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

    @Comment("是否经过 AI 预标注")
    @Column(nullable = false)
    private Boolean aiAnnotated = false;

    @Comment("审核人")
    @Column(length = 100)
    private String reviewedBy;

    @Comment("审核时间")
    private LocalDateTime reviewedTime;

}
