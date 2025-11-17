package com.xiaozhanke.questforge.model.base;

import com.xiaozhanke.questforge.constant.DeleteStatus;
import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Comment;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 基础实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
// 开启显式包含策略
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
// 声明为父类，不创建表
@MappedSuperclass
// 启用JPA审计监听器
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键
     */
    @Comment("主键")
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(nullable = false, updatable = false)
    // 将 id 字段作为实体同一性的判断依据
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * 创建用户
     * 由 Spring Data JPA 审计功能在创建时自动填充
     */
    @Comment("创建用户")
    @CreatedBy
    @Column(nullable = false, updatable = false)
    private String createUser;

    /**
     * 创建时间
     * 由 Spring Data JPA 审计功能在创建时自动填充
     */
    @Comment("创建时间")
    @CreatedDate
    @Column(nullable = false, updatable = false)
    private LocalDateTime createTime;

    /**
     * 更新用户
     * 由 Spring Data JPA 审计功能在更新时自动填充
     */
    @Comment("更新用户")
    @LastModifiedBy
    @Column(nullable = false)
    private String updateUser;

    /**
     * 更新时间
     * 由 Spring Data JPA 审计功能在更新时自动填充
     */
    @Comment("更新时间")
    @LastModifiedDate
    @Column(nullable = false)
    private LocalDateTime updateTime;

    /**
     * 乐观锁版本号
     * 每次更新时，版本号会自动加一
     */
    @Comment("乐观锁版本号")
    @Version
    @Column(nullable = false)
    private Integer version = 0;

    /**
     * 逻辑删除标志
     */
    @Comment("逻辑删除标志")
    @Column(nullable = false)
    private Integer deleted = DeleteStatus.NORMAL.getCode();

}
