package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.DifficultyLevel;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.QuestionStatus;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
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

/**
 * 试题实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE paper_question SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "paper_question", indexes = {
        @Index(name = "idx_question_subject", columnList = "subject"),
        @Index(name = "idx_question_grade", columnList = "grade"),
        @Index(name = "idx_question_type", columnList = "question_type"),
        @Index(name = "idx_question_diff_val", columnList = "difficulty_value"),
        @Index(name = "idx_question_diff_lvl", columnList = "difficulty_level"),
        @Index(name = "idx_question_cog_lvl", columnList = "cognitive_level"),
        @Index(name = "idx_question_think_lvl", columnList = "thinking_level"),
        @Index(name = "idx_question_paper_year", columnList = "paper_year"),
        @Index(name = "idx_question_paper_region", columnList = "paper_region"),
        @Index(name = "idx_question_paper_type", columnList = "paper_type"),
        @Index(name = "idx_question_paper_id", columnList = "paper_id"),
        @Index(name = "idx_question_section_id", columnList = "section_id")
})
@Comment("试题信息表")
public class PaperQuestion extends BaseEntity {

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
     * 题型
     */
    @Comment("题型")
    @Column(length = 50)
    @Enumerated(EnumType.STRING)
    private QuestionType questionType;

    /**
     * 难度系数 (P值)
     */
    @Comment("难度系数 (P值)")
    @Column(precision = 5, scale = 2)
    private BigDecimal difficultyValue;

    /**
     * 难度等级
     */
    @Comment("难度等级")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private DifficultyLevel difficultyLevel;

    /**
     * 认知水平
     */
    @Comment("认知水平")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private CognitiveLevel cognitiveLevel;

    /**
     * 思维层级
     */
    @Comment("思维层级")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private ThinkingLevel thinkingLevel;

    /**
     * 状态
     */
    @Comment("状态")
    @Column(nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private QuestionStatus status = QuestionStatus.PROCESSING;

    /**
     * 题干内容
     * <p>存储格式：Markdown + LaTeX</p>
     * <p>图片处理：嵌入文件服务URL，如 &lt;img src="/api/files/{id}" /&gt;</p>
     */
    @Comment("题干 (Markdown + LaTeX)")
    @Column(columnDefinition = "TEXT")
    private String stem;

    /**
     * 选项内容
     * <p>存储格式：JSON 数组字符串</p>
     * <p>示例：[{"key":"A","content":"选项 A 的内容 (Markdown)"}, ...]</p>
     */
    @Comment("选项 (JSON)")
    @Column(columnDefinition = "TEXT")
    private String options;

    /**
     * 答案
     * <p>存储格式：Markdown + LaTeX</p>
     * <p>选择题通常存选项Key（如"A"），主观题存参考答案文本</p>
     */
    @Comment("答案 (Markdown + LaTeX)")
    @Column(columnDefinition = "TEXT")
    private String answer;

    /**
     * 解析
     * <p>存储格式：Markdown + LaTeX</p>
     */
    @Comment("解析 (Markdown + LaTeX)")
    @Column(columnDefinition = "TEXT")
    private String analysis;

    /**
     * 题号
     */
    @Comment("题号")
    private String questionNo;

    /**
     * 分值
     */
    @Comment("分值")
    @Column(precision = 5, scale = 2)
    private BigDecimal score;

    /**
     * 关联试卷 ID
     */
    @Comment("关联试卷 ID")
    @Column(name = "paper_id", insertable = false, updatable = false)
    private Long paperId;

    /**
     * 关联试卷实体
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_id", foreignKey = @ForeignKey(name = "fk_question_paper"))
    private Paper paper;

    /**
     * 试卷标题
     */
    @Comment("试卷标题")
    @Column(name = "paper_title")
    private String paperTitle;

    /**
     * 试卷年份
     */
    @Comment("试卷年份")
    @Column(name = "paper_year", length = 10)
    private String paperYear;

    /**
     * 试卷地区
     */
    @Comment("试卷地区")
    @Column(name = "paper_region", length = 50)
    private String paperRegion;

    /**
     * 试卷类型
     */
    @Comment("试卷类型")
    @Column(name = "paper_type", length = 50)
    @Enumerated(EnumType.STRING)
    private PaperType paperType;

    /**
     * 关联章节 ID
     */
    @Comment("关联章节 ID")
    @Column(name = "section_id", insertable = false, updatable = false)
    private Long sectionId;

    /**
     * 关联章节实体
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "section_id", foreignKey = @ForeignKey(name = "fk_question_section"))
    @ToString.Exclude
    private PaperSection section;

    /**
     * 排序顺序
     */
    @Comment("排序顺序")
    @Column(name = "sort_order")
    private Integer sortOrder = 0;

}
