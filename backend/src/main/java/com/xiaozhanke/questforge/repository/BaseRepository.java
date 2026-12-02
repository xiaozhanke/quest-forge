package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.NoRepositoryBean;

import java.io.Serializable;

/**
 * 基础 Repository 接口
 *
 * @author xiaozhanke
 */
// 关键注解：告诉 Spring 不要为这个通用接口创建代理实例
@NoRepositoryBean
public interface BaseRepository<T extends BaseEntity, ID extends Serializable>
        extends JpaRepository<T, ID>, JpaSpecificationExecutor<T> {
}
