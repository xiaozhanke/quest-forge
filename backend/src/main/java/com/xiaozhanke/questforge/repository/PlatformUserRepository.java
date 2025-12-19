package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.lang.NonNull;

import java.util.Optional;

/**
 * 平台用户持久层接口
 *
 * @author xiaozhanke
 */
public interface PlatformUserRepository extends BaseRepository<PlatformUser, Long> {

    /**
     * 根据用户名查询用户
     *
     * @param username 用户名
     * @return 用户信息
     */
    @EntityGraph(attributePaths = {"roles"})
    Optional<PlatformUser> findByUsername(String username);

    /**
     * 根据 ID 查询用户
     *
     * @param id 用户 ID
     * @return 用户信息
     */
    @Override
    @NonNull
    @EntityGraph(attributePaths = {"roles"})
    Optional<PlatformUser> findById(@NonNull Long id);

}
