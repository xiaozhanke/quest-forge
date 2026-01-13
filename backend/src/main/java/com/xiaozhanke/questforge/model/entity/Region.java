package com.xiaozhanke.questforge.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;

import java.io.Serial;
import java.io.Serializable;

/**
 * 地区实体类
 * 采用单表自关联设计存储树形地区数据
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString
@Entity
@Table(
        name = "region",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_region_code", columnNames = "code")
        },
        indexes = {
                @Index(name = "idx_region_code", columnList = "code"),
                @Index(name = "idx_region_parent", columnList = "parent_id")
        }
)
@Comment("地区表")
public class Region implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键
     */
    @Comment("主键")
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(nullable = false, updatable = false)
    private Long id;

    /**
     * 地区名称
     */
    @Comment("地区名称")
    @Column(nullable = false, length = 50)
    private String name;

    /**
     * 地区代码（如 310000 表示上海市，310101 表示黄浦区）
     */
    @Comment("地区代码")
    @Column(nullable = false, length = 20)
    private String code;

    /**
     * 父级地区 ID
     * 顶级节点（省/直辖市）的 parentId 为 null
     */
    @Comment("父级地区 ID")
    private Long parentId;

    /**
     * 层级
     * 1=省/直辖市，2=区/县
     */
    @Comment("层级")
    @Column(nullable = false)
    private Integer level;

    /**
     * 排序号
     */
    @Comment("排序号")
    @Column(nullable = false)
    private Integer sort = 0;

}
