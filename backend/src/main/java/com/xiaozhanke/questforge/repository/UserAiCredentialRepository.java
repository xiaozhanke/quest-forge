package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.UserAiCredential;

import java.util.Optional;

/**
 * 用户 AI 凭证持久层接口
 *
 * @author xiaozhanke
 */
public interface UserAiCredentialRepository extends BaseRepository<UserAiCredential, Long> {

    /**
     * 根据用户名查询 DeepSeek 凭证
     *
     * @param username 用户名
     * @return 凭证
     */
    Optional<UserAiCredential> findByUsername(String username);

    /**
     * 根据用户名删除 DeepSeek 凭证
     *
     * @param username 用户名
     */
    void deleteByUsername(String username);

}
