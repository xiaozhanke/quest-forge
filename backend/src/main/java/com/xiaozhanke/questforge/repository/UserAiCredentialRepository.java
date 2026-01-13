package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.constant.enums.AiProvider;
import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.UserAiCredential;

import java.util.Optional;

/**
 * 用户 AI 凭证持久层接口
 *
 * @author xiaozhanke
 */
public interface UserAiCredentialRepository extends BaseRepository<UserAiCredential, Long> {

    /**
     * 根据用户名和服务商查询凭证
     *
     * @param username 用户名
     * @param provider 服务商
     * @return 凭证
     */
    Optional<UserAiCredential> findByUsernameAndProvider(String username, AiProvider provider);

    /**
     * 根据用户名和服务商删除凭证
     *
     * @param username 用户名
     * @param provider 服务商
     */
    void deleteByUsernameAndProvider(String username, AiProvider provider);

}
