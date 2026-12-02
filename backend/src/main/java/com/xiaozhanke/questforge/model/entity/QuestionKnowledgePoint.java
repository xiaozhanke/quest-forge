package com.xiaozhanke.questforge.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Comment;

import java.math.BigDecimal;

/**
 * 试题知识点多对多关联实体
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Entity
@Table(name = "question_knowledge_point", indexes = {
        @Index(name = "idx_qkp_kp_id", columnList = "knowledge_point_id")
})
@Comment("试题知识点关联表")
public class QuestionKnowledgePoint {

    /**
     * 试题与知识点联合主键
     */
    @EmbeddedId
    @EqualsAndHashCode.Include
    private QuestionKnowledgePointId id;

    @Comment("知识点权重（1.00 为主考点，0.50 为次考点）")
    @Column(nullable = false, precision = 4, scale = 2)
    private BigDecimal weight = BigDecimal.ONE;

}
