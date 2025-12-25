package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;

import java.math.BigDecimal;

/**
 * 试卷试题关联实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "paper_question", indexes = {
        @Index(name = "idx_pq_paper_id", columnList = "paper_id"),
        @Index(name = "idx_pq_question_id", columnList = "question_id")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_paper_sort", columnNames = {"paper_id", "sort_order"})
})
@Comment("试卷试题关联表")
public class PaperQuestion extends BaseEntity {

    @Comment("试卷ID")
    @Column(nullable = false)
    private Long paperId;

    @Comment("试题ID")
    @Column(nullable = false)
    private Long questionId;

    @Comment("题号")
    @Column(length = 20)
    private String questionNo;

    @Comment("排序")
    @Column(nullable = false)
    private Integer sortOrder = 0;

    @Comment("分值")
    @Column(precision = 5, scale = 2)
    private BigDecimal score;

}
