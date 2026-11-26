package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * 平台权限实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE platform_permission SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(
        name = "platform_permission",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_permission_code", columnNames = "code")
        },
        indexes = {
                @Index(name = "idx_permission_code", columnList = "code")
        }
)
@Comment("平台权限表")
public class PlatformPermission extends BaseEntity {

    /**
     * 权限编码 (如：question:upload)
     * 用于前端鉴权
     */
    @Comment("权限编码")
    @Column(nullable = false, length = 50)
    private String code;

    /**
     * 权限名称 (如：试题上传)
     */
    @Comment("权限名称")
    @Column(nullable = false, length = 50)
    private String name;

    /**
     * 权限描述 (如：允许上传并解析新试题)
     */
    @Comment("权限描述")
    @Column(length = 200)
    private String description;

}
