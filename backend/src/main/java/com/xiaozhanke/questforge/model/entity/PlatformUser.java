package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;

import java.util.List;

/**
 * 平台用户实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true, exclude = {"roles"})
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@Entity
@Table(
        name = "platform_user",
        indexes = {
                @Index(name = "idx_user_nickname", columnList = "nickname")
        }
)
@Comment("平台用户表")
public class PlatformUser extends BaseEntity {

    /**
     * 用户名
     */
    @Comment("用户名")
    @EqualsAndHashCode.Include
    @Column(nullable = false, unique = true, length = 50)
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
    @Lob
    private String avatar;

    /**
     * 手机号码
     */
    @Comment("手机号码")
    @Column(unique = true, length = 20)
    private String phone;

    /**
     * 电子邮箱
     */
    @Comment("电子邮箱")
    @Column(unique = true, length = 100)
    private String email;

    @Comment("用户角色关联表")
    @ManyToMany(fetch = FetchType.EAGER, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(
            name = "platform_user_role",
            joinColumns = @JoinColumn(name = "platform_user_id"),
            inverseJoinColumns = @JoinColumn(name = "platform_role_id")
    )
    private List<PlatformRole> roles;

}
