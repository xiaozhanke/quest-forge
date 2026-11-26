package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * 试卷章节/大题实体
 * 用于存储试题的分组结构和背景材料
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE paper_section SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "paper_section", indexes = {
        @Index(name = "idx_section_paper_id", columnList = "paper_id"),
        @Index(name = "idx_section_parent_id", columnList = "parent_id")
})
@Comment("试卷章节/大题表")
public class PaperSection extends BaseEntity {

    @Comment("所属试卷ID")
    @Column(nullable = false)
    private Long paperId;

    @Comment("父章节ID")
    private Long parentId;

    @Comment("章节名称 (如: 一、选择题)")
    private String name;

    @Comment("背景材料 (Markdown)")
    @Column(columnDefinition = "TEXT")
    private String material;

    @Comment("排序")
    @Column(nullable = false)
    private Integer sortOrder = 0;
}
