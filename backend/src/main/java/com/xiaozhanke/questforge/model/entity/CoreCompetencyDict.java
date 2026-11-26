package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * 学科核心素养字典实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE core_competency_dict SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(
        name = "core_competency_dict",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_competency_subject_code", columnNames = {"subject", "code"})
        },
        indexes = {
                @Index(name = "idx_competency_subject", columnList = "subject")
        }
)
@Comment("学科核心素养字典表")
public class CoreCompetencyDict extends BaseEntity {

    @Comment("所属学科")
    @Column(nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private Subject subject;

    @Comment("素养编码")
    @Column(nullable = false, length = 64)
    private String code;

    @Comment("素养名称")
    @Column(nullable = false, length = 100)
    private String name;

    @Comment("素养描述与表现说明")
    @Column(columnDefinition = "TEXT")
    private String description;

    @Comment("排序序号")
    @Column(nullable = false)
    private Integer sortOrder = 0;

}
