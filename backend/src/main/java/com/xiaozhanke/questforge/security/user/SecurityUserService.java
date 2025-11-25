package com.xiaozhanke.questforge.security.user;

import com.xiaozhanke.questforge.constant.UserStatus;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import com.xiaozhanke.questforge.repository.PlatformUserRepository;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Spring Security 核心用户服务类
 *
 * @author xiaozhanke
 */
@Service
public class SecurityUserService implements UserDetailsService {

    private final PlatformUserRepository platformUserRepository;

    public SecurityUserService(PlatformUserRepository platformUserRepository) {
        this.platformUserRepository = platformUserRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        PlatformUser user = platformUserRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(String.format("用户 [%s] 不存在", username)));

        if (user.getStatus() == UserStatus.DISABLED) {
            throw new DisabledException(String.format("用户 [%s] 已被禁用", username));
        }

        if (user.getStatus() == UserStatus.LOCKED) {
            if (user.getLockExpireTime() != null && user.getLockExpireTime().isAfter(LocalDateTime.now())) {
                throw new LockedException(String.format("用户 [%s] 已被锁定，请稍后重试", username));
            }
        }

        Set<GrantedAuthority> authorities = user.getRoles()
                .stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.getCode()))
                .collect(Collectors.toSet());

        return new SecurityUser(
                username, user.getPassword(), user.getNickname(), user.getPhone(), user.getEmail(), authorities
        );
    }

}
