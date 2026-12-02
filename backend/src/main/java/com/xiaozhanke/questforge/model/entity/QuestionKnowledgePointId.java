package com.xiaozhanke.questforge.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;

/**
 * 试题与知识点关联表联合主键
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@Embeddable
public class QuestionKnowledgePointId implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 试题 ID
     */
    @Column(name = "question_id", nullable = false)
    private Long questionId;

    /**
     * 知识点 ID
     */
    @Column(name = "knowledge_point_id", nullable = false)
    private Long knowledgePointId;

}
