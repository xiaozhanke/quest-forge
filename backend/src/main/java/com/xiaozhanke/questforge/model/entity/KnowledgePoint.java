package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ModuleType;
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

/**
 * 知识点实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE knowledge_point SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "knowledge_point", indexes = {
        @Index(name = "idx_kp_subject", columnList = "subject"),
        @Index(name = "idx_kp_parent_id", columnList = "parent_id"),
        @Index(name = "idx_kp_level", columnList = "level")
})
@Comment("知识点信息表")
public class KnowledgePoint extends BaseEntity {

    @Comment("知识点名称")
    @Column(nullable = false, length = 100)
    private String name;

    @Comment("父知识点 ID")
    private Long parentId;

    @Comment("所属学科")
    @Column(nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private Subject subject;

    @Comment("认知水平要求")
    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private CognitiveLevel cognitiveLevel;

    @Comment("课标描述")
    @Column(columnDefinition = "TEXT")
    private String description;

    @Comment("层级深度")
    @Column(nullable = false)
    private Integer level = 1;

    @Comment("同级排序")
    @Column(nullable = false)
    private Integer sortOrder = 0;

    @Comment("课程模块类型（必修 / 选择性必修）")
    @Column(length = 30)
    @Enumerated(EnumType.STRING)
    private ModuleType moduleType;

    @Comment("课程标准对应条目")
    @Column(length = 255)
    private String curriculumStandard;

}
