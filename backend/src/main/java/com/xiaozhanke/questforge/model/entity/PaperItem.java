package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.enums.PaperItemType;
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
 * 试卷编排关联实体类
 * <p>解耦试卷与题库母题/情境题组，实现一题多卷复用及按卷微调题号与分值。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE paper_item SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "paper_item", indexes = {
        @Index(name = "idx_pitem_paper_id", columnList = "paper_id"),
        @Index(name = "idx_pitem_section_id", columnList = "section_id"),
        @Index(name = "idx_pitem_question_id", columnList = "question_id"),
        @Index(name = "idx_pitem_group_id", columnList = "group_id")
})
@Comment("试卷编排关联表")
public class PaperItem extends BaseEntity {

    @Comment("所属试卷 ID")
    @Column(nullable = false)
    private Long paperId;

    @Comment("所属大题栏目 ID")
    private Long sectionId;

    @Comment("编排项类型 (STANDALONE / GROUP)")
    @Column(nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private PaperItemType itemType;

    @Comment("独立母题 ID")
    private Long questionId;

    @Comment("情境题组 ID")
    private Long groupId;

    @Comment("卷面显示题号")
    @Column(length = 50)
    private String displayNo;

    @Comment("本卷赋予该项的总分")
    @Column(precision = 5, scale = 2)
    private BigDecimal score;

    @Comment("整组引用时子问分值微调、显隐或单题替换配置 (JSON)")
    @Column(columnDefinition = "TEXT")
    private String subItemOverrides;

    @Comment("本卷覆写的情境题组标题（可选，不修改题库原大题）")
    @Column(length = 255)
    private String overrideTitle;

    @Comment("本卷覆写的情境题组开篇共享背景材料（可选，不修改题库原大题）")
    @Column(columnDefinition = "TEXT")
    private String overrideSharedMaterial;

    @Comment("卷内排序序号")
    @Column(nullable = false)
    private Integer sortOrder = 0;

}
