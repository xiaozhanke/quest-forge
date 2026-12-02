package com.xiaozhanke.questforge.security.filter;

import com.xiaozhanke.questforge.security.user.SecurityUser;
import com.xiaozhanke.questforge.security.user.UserAuthorityCacheService;
import com.xiaozhanke.questforge.security.user.UserAuthorityCacheService.UserAuthoritySnapshot;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Caffeine 实时权限刷新过滤器。
 *
 * <p>在 Spring Security 从 Session 还原基础认证主体后执行，基于
 * {@link UserAuthorityCacheService} 为当前请求线程覆盖最新的角色与细粒度权限，
 * 并在账户失效时立即清理会话。此过滤器不回写 {@code HttpSession}，避免数据库持久化写放大；
 * 同时忽略非 {@link SecurityUser} 主体，兼容测试中的 {@code @WithMockUser}。
 *
 * @author xiaozhanke
 */
@Slf4j
@RequiredArgsConstructor
public class CaffeineAuthorityRefreshFilter extends OncePerRequestFilter {

    private final UserAuthorityCacheService userAuthorityCacheService;
    private final SecurityContextHolderStrategy securityContextHolderStrategy =
            SecurityContextHolder.getContextHolderStrategy();

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Authentication authentication = securityContextHolderStrategy.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof SecurityUser sessionUser) {
            refreshContext(request, authentication, sessionUser);
        }
        filterChain.doFilter(request, response);
    }

    /**
     * 从 Caffeine 实时拉取账号状态与最新权限并刷新当前请求线程的安全上下文；
     * 若账号已停用、锁定或不存在，则立即清空上下文并销毁 HttpSession。
     */
    private void refreshContext(HttpServletRequest request,
                                Authentication authentication,
                                SecurityUser sessionUser) {
        String username = sessionUser.getUsername();
        Optional<UserAuthoritySnapshot> optionalSnapshot = userAuthorityCacheService.getUserAuthorities(username);
        if (optionalSnapshot.isEmpty() || !optionalSnapshot.get().active()) {
            log.warn("实时权限校验发现账号已停用、锁定或不存在，终止当前请求会话: [username={}]", username);
            securityContextHolderStrategy.clearContext();
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            return;
        }

        UserAuthoritySnapshot snapshot = optionalSnapshot.get();
        SecurityUser refreshedPrincipal = new SecurityUser(
                username,
                null,
                snapshot.nickname(),
                snapshot.phone(),
                snapshot.email(),
                true,
                true,
                snapshot.authorities()
        );
        UsernamePasswordAuthenticationToken refreshedAuth = UsernamePasswordAuthenticationToken.authenticated(
                refreshedPrincipal,
                null,
                refreshedPrincipal.getAuthorities()
        );
        refreshedAuth.setDetails(authentication.getDetails());

        SecurityContext freshContext = securityContextHolderStrategy.createEmptyContext();
        freshContext.setAuthentication(refreshedAuth);
        securityContextHolderStrategy.setContext(freshContext);
    }

}
