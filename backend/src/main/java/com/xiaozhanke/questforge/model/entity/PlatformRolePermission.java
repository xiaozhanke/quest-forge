package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.UserRole;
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
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * 角色权限关联实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE platform_role_permission SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(
        name = "platform_role_permission",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_role_permission", columnNames = {"role", "permission_id"})
        },
        indexes = {
                @Index(name = "idx_role_permission_role", columnList = "role"),
                @Index(name = "idx_role_permission_permission", columnList = "permission_id")
        }
)
@Comment("角色权限关联表")
public class PlatformRolePermission extends BaseEntity {

    /**
     * 角色
     */
    @Comment("角色")
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 50)
    private UserRole role;

    /**
     * 权限
     */
    @Comment("权限ID")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "permission_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_role_permission_permission"))
    @ToString.Exclude
    private PlatformPermission permission;

}
