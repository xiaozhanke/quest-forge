package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;

import java.util.List;

/**
 * 平台角色实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true, exclude = {"users"})
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@Entity
@Table(
        name = "platform_role",
        indexes = {
                @Index(name = "idx_role_name", columnList = "name")
        }
)
@Comment("平台角色表")
public class PlatformRole extends BaseEntity {

    /**
     * 角色编码
     */
    @Comment("角色编码")
    @EqualsAndHashCode.Include
    @Column(nullable = false, unique = true, length = 50)
    private String code;

    /**
     * 角色名称
     */
    @Comment("角色名称")
    private String name;

    /**
     * 角色描述
     */
    @Comment("角色描述")
    private String description;

    @ManyToMany(mappedBy = "roles")
    private List<PlatformUser> users;

}
