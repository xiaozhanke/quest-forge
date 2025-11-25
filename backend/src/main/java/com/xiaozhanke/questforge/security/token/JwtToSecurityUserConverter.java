package com.xiaozhanke.questforge.security.token;

import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.security.user.SecurityUser;
import com.xiaozhanke.questforge.service.SystemService;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 将 JWT 解析为 Spring Security 的认证令牌
 *
 * @author xiaozhanke
 */
@Component
public class JwtToSecurityUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final SystemService systemService;

    public JwtToSecurityUserConverter(SystemService systemService) {
        this.systemService = systemService;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        // 从 JWT 解析用户名
        String username = jwt.getSubject();

        // 获取角色列表
        List<String> roleCodeList = jwt.getClaimAsStringList("roles");
        if (roleCodeList == null) {
            roleCodeList = Collections.emptyList();
        }

        // 解析用户角色（过滤掉非法角色）
        List<UserRole> roles = roleCodeList.stream()
                .map(roleCode -> {
                    try {
                        return UserRole.valueOf(roleCode);
                    } catch (IllegalArgumentException e) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        // 构建权限列表：角色权限 (ROLE_ADMIN) + 动态权限 (question:upload)

        // 添加角色权限（ROLE_ 前缀）
        List<GrantedAuthority> authorities = new ArrayList<>(roles.stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                .toList());

        // 动态加载该角色的具体权限
        if (!roles.isEmpty()) {
            Set<String> permissions = systemService.getPermissionsForRoles(roles);
            authorities.addAll(
                    permissions.stream()
                            .map(SimpleGrantedAuthority::new)
                            .toList()
            );
        }

        SecurityUser securityUser = new SecurityUser(
                username, null, null, null, null, authorities
        );

        return new UsernamePasswordAuthenticationToken(securityUser, null, authorities);
    }
}