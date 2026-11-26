package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.constant.UserStatus;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 平台用户实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@Entity
@SQLDelete(sql = "UPDATE platform_user SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(
        name = "platform_user",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_user_username", columnNames = "username"),
                @UniqueConstraint(name = "uk_user_phone", columnNames = "phone"),
                @UniqueConstraint(name = "uk_user_email", columnNames = "email")
        },
        indexes = {
                @Index(name = "idx_user_nickname", columnList = "nickname"),
                @Index(name = "idx_user_status", columnList = "status")
        }
)
@Comment("平台用户表")
public class PlatformUser extends BaseEntity {

    /**
     * 用户名
     */
    @Comment("用户名")
    @EqualsAndHashCode.Include
    @Column(nullable = false, length = 50)
    private String username;

    /**
     * 密码
     */
    @Comment("密码")
    @Column(nullable = false)
    private String password;

    /**
     * 用户昵称
     */
    @Comment("用户昵称")
    private String nickname;

    /**
     * 头像
     */
    @Comment("头像")
    @Column(columnDefinition = "TEXT")
    private String avatar;

    /**
     * 手机号码
     */
    @Comment("手机号码")
    @Column(length = 20)
    private String phone;

    /**
     * 电子邮箱
     */
    @Comment("电子邮箱")
    @Column(length = 100)
    private String email;

    /**
     * 用户状态
     */
    @Comment("用户状态")
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status = UserStatus.ENABLED;

    /**
     * 上次登录时间
     */
    @Comment("上次登录时间")
    private LocalDateTime lastLoginTime;

    /**
     * 登录失败次数
     */
    @Comment("登录失败次数")
    private Integer failedLoginAttempts = 0;

    /**
     * 锁定过期时间
     */
    @Comment("锁定过期时间")
    private LocalDateTime lockExpireTime;

    /**
     * 个人简介/描述
     */
    @Comment("个人简介")
    @Column(length = 500)
    private String description;

    @Comment("用户角色集合")
    @ElementCollection(targetClass = UserRole.class, fetch = FetchType.LAZY)
    @CollectionTable(
            name = "platform_user_role", 
            joinColumns = @JoinColumn(name = "user_id", foreignKey = @ForeignKey(name = "fk_user_role_user")),
            indexes = {
                    @Index(name = "idx_user_role_user", columnList = "user_id"),
                    @Index(name = "idx_user_role_role", columnList = "role")
            }
    )
    @Enumerated(EnumType.STRING)
    @Column(name = "role")
    private Set<UserRole> roles;

}
