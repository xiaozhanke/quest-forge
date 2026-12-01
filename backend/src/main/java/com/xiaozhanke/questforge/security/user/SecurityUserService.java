package com.xiaozhanke.questforge.security.user;

import com.xiaozhanke.questforge.constant.UserStatus;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import com.xiaozhanke.questforge.repository.PlatformUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * Spring Security 核心用户服务类。
 * 登录认证时通过 {@link UserAuthorityCacheService} 加载完整角色与细粒度权限，
 * 并通过 {@link UserDetails#isEnabled()} 与 {@link UserDetails#isAccountNonLocked()} 表达账户状态。
 *
 * @author xiaozhanke
 */
@Service
@RequiredArgsConstructor
public class SecurityUserService implements UserDetailsService {

    private final PlatformUserRepository platformUserRepository;
    private final UserAuthorityCacheService userAuthorityCacheService;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        PlatformUser user = platformUserRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(String.format("用户 [%s] 不存在", username)));

        boolean enabled = user.getStatus() != UserStatus.DISABLED;
        boolean lockExpired = user.getLockExpireTime() != null
                && !user.getLockExpireTime().isAfter(LocalDateTime.now());
        boolean accountNonLocked = user.getStatus() != UserStatus.LOCKED || lockExpired;

        Set<GrantedAuthority> authorities = userAuthorityCacheService.resolveAuthorities(user);

        return new SecurityUser(
                user.getUsername(),
                user.getPassword(),
                user.getNickname(),
                user.getPhone(),
                user.getEmail(),
                enabled,
                accountNonLocked,
                authorities
        );
    }

}
