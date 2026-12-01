package com.xiaozhanke.questforge.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * 缓存配置
 *
 * @author xiaozhanke
 */
@Configuration
@EnableCaching
public class CacheConfig {

    /**
     * 用户实时授权快照缓存名称
     */
    public static final String USER_AUTHORITIES_CACHE = "userAuthorities";

    /**
     * 角色细粒度权限编码缓存名称
     */
    public static final String ROLE_PERMISSIONS_CACHE = "rolePermissions";

    /**
     * Caffeine 缓存管理器：普通业务缓存保持 30 分钟有效期，授权缓存采用 5 分钟短 TTL 兜底一致性
     */
    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager();
        cacheManager.setCaffeine(Caffeine.newBuilder()
                // 初始容量
                .initialCapacity(100)
                // 最大容量
                .maximumSize(10_000)
                // 写入后过期时间
                .expireAfterWrite(30, TimeUnit.MINUTES)
                // 记录统计信息（可用于监控）
                .recordStats());

        cacheManager.registerCustomCache(USER_AUTHORITIES_CACHE, Caffeine.newBuilder()
                .initialCapacity(100)
                .maximumSize(10_000)
                .expireAfterWrite(5, TimeUnit.MINUTES)
                .recordStats()
                .build());
        cacheManager.registerCustomCache(ROLE_PERMISSIONS_CACHE, Caffeine.newBuilder()
                .initialCapacity(16)
                .maximumSize(256)
                .expireAfterWrite(5, TimeUnit.MINUTES)
                .recordStats()
                .build());
        return cacheManager;
    }

}
