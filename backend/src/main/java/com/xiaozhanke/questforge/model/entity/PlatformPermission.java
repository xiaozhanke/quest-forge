package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;

/**
 * 平台权限实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@Entity
@Table(
        name = "platform_permission",
        indexes = {
                @Index(name = "idx_perm_code", columnList = "code", unique = true)
        }
)
@Comment("平台权限表")
public class PlatformPermission extends BaseEntity {

    /**
     * 权限编码 (如：question:upload)
     * 用于前端鉴权
     */
    @Comment("权限编码")
    @Column(nullable = false, unique = true, length = 50)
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
