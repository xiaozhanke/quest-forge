package com.xiaozhanke.questforge.security.user;

import com.xiaozhanke.questforge.config.CacheConfig;
import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.constant.UserStatus;
import com.xiaozhanke.questforge.model.entity.PlatformRolePermission;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import com.xiaozhanke.questforge.repository.PlatformRolePermissionRepository;
import com.xiaozhanke.questforge.repository.PlatformUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 基于 Caffeine 的用户实时权限与账户状态缓存服务。
 *
 * <p>认证请求的权威角色权限与禁用/锁定状态优先从本地短 TTL 缓存读取；
 * 当管理员调整角色权限矩阵、变更用户角色或停用/解锁账号时，在事务提交后立即失效对应缓存，
 * 实现“权限变更无缝实时生效、无需强制踢出在线用户”。
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAuthorityCacheService {

    private final PlatformUserRepository platformUserRepository;
    private final PlatformRolePermissionRepository rolePermissionRepository;
    private final CacheManager cacheManager;

    /**
     * 获取用户最新授权快照（优先命中 {@value CacheConfig#USER_AUTHORITIES_CACHE}）
     *
     * @param username 用户名
     * @return 授权快照；用户不存在或已被逻辑删除时返回 empty
     */
    @Transactional(readOnly = true)
    public Optional<UserAuthoritySnapshot> getUserAuthorities(String username) {
        if (!StringUtils.hasText(username)) {
            return Optional.empty();
        }
        Cache userCache = cacheManager.getCache(CacheConfig.USER_AUTHORITIES_CACHE);
        if (userCache != null) {
            UserAuthoritySnapshot cached = userCache.get(username, UserAuthoritySnapshot.class);
            if (cached != null) {
                return Optional.of(cached);
            }
        }

        Optional<PlatformUser> optionalUser = platformUserRepository.findByUsername(username);
        if (optionalUser.isEmpty()) {
            return Optional.empty();
        }

        UserAuthoritySnapshot snapshot = buildSnapshot(optionalUser.get());
        if (userCache != null) {
            userCache.put(username, snapshot);
        }
        return Optional.of(snapshot);
    }

    /**
     * 根据实体构建完整的权限集合（供登录认证与缓存刷新共用）
     *
     * @param user 平台用户实体
     * @return 不可变权限集合（含 {@code ROLE_*} 与细粒度权限编码）
     */
    public Set<GrantedAuthority> resolveAuthorities(PlatformUser user) {
        Set<UserRole> roles = user.getRoles() == null ? Set.of() : user.getRoles();
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        for (UserRole role : roles) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        }
        if (!roles.isEmpty()) {
            for (String permissionCode : loadPermissionsForRoles(roles)) {
                authorities.add(new SimpleGrantedAuthority(permissionCode));
            }
        }
        return Collections.unmodifiableSet(authorities);
    }

    /**
     * 查询角色集合关联的所有细粒度权限编码（优先复用 {@value CacheConfig#ROLE_PERMISSIONS_CACHE}）
     *
     * @param roles 角色集合
     * @return 去重后的权限编码集合
     */
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public Set<String> loadPermissionsForRoles(Collection<UserRole> roles) {
        if (roles == null || roles.isEmpty()) {
            return Set.of();
        }
        Cache roleCache = cacheManager.getCache(CacheConfig.ROLE_PERMISSIONS_CACHE);
        Set<String> result = new LinkedHashSet<>();
        Set<UserRole> missingRoles = new LinkedHashSet<>();

        for (UserRole role : roles) {
            Set<String> cachedCodes = roleCache != null ? roleCache.get(role.name(), Set.class) : null;
            if (cachedCodes != null) {
                result.addAll(cachedCodes);
            } else {
                missingRoles.add(role);
            }
        }

        if (!missingRoles.isEmpty()) {
            List<PlatformRolePermission> records = rolePermissionRepository.findByRoleIn(missingRoles);
            for (UserRole missingRole : missingRoles) {
                Set<String> codes = new LinkedHashSet<>();
                for (PlatformRolePermission record : records) {
                    if (record.getRole() == missingRole) {
                        codes.add(record.getPermission().getCode());
                    }
                }
                Set<String> unmodifiableCodes = Collections.unmodifiableSet(codes);
                if (roleCache != null) {
                    roleCache.put(missingRole.name(), unmodifiableCodes);
                }
                result.addAll(unmodifiableCodes);
            }
        }
        return Collections.unmodifiableSet(result);
    }

    /**
     * 事务提交后失效指定用户的实时授权缓存
     *
     * @param username 用户名
     */
    public void evictUserAuthorities(String username) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        runAfterCommit(() -> {
            Cache userCache = cacheManager.getCache(CacheConfig.USER_AUTHORITIES_CACHE);
            if (userCache != null) {
                userCache.evict(username);
                log.debug("已失效用户实时授权缓存: [username={}]", username);
            }
        });
    }

    /**
     * 事务提交后清空角色权限与全量用户授权缓存（用于角色权限矩阵调整）
     */
    public void evictAllUserAuthorities() {
        runAfterCommit(() -> {
            Cache roleCache = cacheManager.getCache(CacheConfig.ROLE_PERMISSIONS_CACHE);
            if (roleCache != null) {
                roleCache.clear();
            }
            Cache userCache = cacheManager.getCache(CacheConfig.USER_AUTHORITIES_CACHE);
            if (userCache != null) {
                userCache.clear();
            }
            log.info("已清空角色与全量用户 Caffeine 授权缓存");
        });
    }

    private UserAuthoritySnapshot buildSnapshot(PlatformUser user) {
        boolean enabled = user.getStatus() != UserStatus.DISABLED;
        boolean lockExpired = user.getLockExpireTime() != null
                && !user.getLockExpireTime().isAfter(LocalDateTime.now());
        boolean active = enabled && (user.getStatus() != UserStatus.LOCKED || lockExpired);
        Set<GrantedAuthority> authorities = active ? resolveAuthorities(user) : Set.of();
        return new UserAuthoritySnapshot(
                active,
                user.getNickname(),
                user.getPhone(),
                user.getEmail(),
                authorities
        );
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    /**
     * 不可变用户授权快照
     */
    public record UserAuthoritySnapshot(
            boolean active,
            String nickname,
            String phone,
            String email,
            Set<GrantedAuthority> authorities
    ) {
    }

}
