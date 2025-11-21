package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PlatformUser;

import java.util.Optional;

/**
 * 平台用户持久层接口
 *
 * @author xiaozhanke
 */
public interface PlatformUserRepository extends BaseRepository<PlatformUser, Long> {

    Optional<PlatformUser> findByUsername(String username);

}
