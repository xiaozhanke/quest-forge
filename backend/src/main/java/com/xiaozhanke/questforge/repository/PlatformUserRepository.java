package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.PlatformUser;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.NonNull;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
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
     * 批量按用户名集合查询用户基本信息（用于批量解析昵称，避免 N+1 查询）
     *
     * @param usernames 用户名集合
     * @return 用户列表
     */
    List<PlatformUser> findByUsernameIn(Collection<String> usernames);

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

    /**
     * 登录成功后原子清零失败次数并更新最近登录时间；若原状态为临时锁定（LOCKED），则恢复为 ENABLED。
     *
     * @param username      用户名
     * @param lastLoginTime 本次登录时间
     * @return 受影响行数
     */
    @Modifying
    @Transactional(rollbackFor = Exception.class)
    @Query("""
            UPDATE PlatformUser u
            SET u.failedLoginAttempts = 0,
                u.lockExpireTime = null,
                u.lastLoginTime = :lastLoginTime,
                u.status = CASE WHEN u.status = com.xiaozhanke.questforge.enums.UserStatus.LOCKED
                                THEN com.xiaozhanke.questforge.enums.UserStatus.ENABLED
                                ELSE u.status END
            WHERE u.username = :username AND u.deleted = 0
            """)
    int resetFailedLoginAttempts(@Param("username") String username,
                                 @Param("lastLoginTime") LocalDateTime lastLoginTime);

    /**
     * 密码错误时原子自增失败计数；若上一轮锁定已过冷却期则从 1 重新计起，达到上限则锁定至指定时间。
     *
     * @param username       用户名
     * @param now            当前时间
     * @param lockExpireTime 达到阈值时的锁定到期时间
     * @param maxAttempts    触发锁定的最大连续失败次数
     * @return 受影响行数
     */
    @Modifying
    @Transactional(rollbackFor = Exception.class)
    @Query("""
            UPDATE PlatformUser u
            SET u.failedLoginAttempts = CASE
                    WHEN (u.lockExpireTime IS NOT NULL AND u.lockExpireTime <= :now) THEN 1
                    ELSE COALESCE(u.failedLoginAttempts, 0) + 1
                END,
                u.lockExpireTime = CASE
                    WHEN (u.lockExpireTime IS NOT NULL AND u.lockExpireTime <= :now) THEN null
                    WHEN (COALESCE(u.failedLoginAttempts, 0) + 1 >= :maxAttempts) THEN :lockExpireTime
                    ELSE u.lockExpireTime
                END,
                u.status = CASE
                    WHEN (u.lockExpireTime IS NOT NULL AND u.lockExpireTime <= :now)
                        THEN com.xiaozhanke.questforge.enums.UserStatus.ENABLED
                    WHEN (COALESCE(u.failedLoginAttempts, 0) + 1 >= :maxAttempts
                          AND u.status = com.xiaozhanke.questforge.enums.UserStatus.ENABLED)
                        THEN com.xiaozhanke.questforge.enums.UserStatus.LOCKED
                    ELSE u.status
                END
            WHERE u.username = :username
              AND u.deleted = 0
              AND u.status <> com.xiaozhanke.questforge.enums.UserStatus.DISABLED
            """)
    int incrementFailedLoginAttempts(@Param("username") String username,
                                     @Param("now") LocalDateTime now,
                                     @Param("lockExpireTime") LocalDateTime lockExpireTime,
                                     @Param("maxAttempts") int maxAttempts);

}
