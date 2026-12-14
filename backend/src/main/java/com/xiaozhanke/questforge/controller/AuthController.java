package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.request.LoginRequest;
import com.xiaozhanke.questforge.model.response.RestErrorResponse;
import com.xiaozhanke.questforge.model.vo.AuthSessionVO;
import com.xiaozhanke.questforge.model.vo.CsrfTokenVO;
import com.xiaozhanke.questforge.model.vo.PlatformUserVO;
import com.xiaozhanke.questforge.security.exception.AuthenticationErrorCode;
import com.xiaozhanke.questforge.service.PlatformUserService;
import com.xiaozhanke.questforge.service.notification.NotificationSseBroker;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AccountExpiredException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * 认证控制器：负责 CSRF 令牌引导、Session 登录、登出与当前用户信息查询
 *
 * @author xiaozhanke
 */
@Slf4j
@Tag(name = "auth", description = "认证接口")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final HttpSessionSecurityContextRepository securityContextRepository;
    private final PlatformUserService platformUserService;
    private final AuthenticationHelper authenticationHelper;
    private final NotificationSseBroker notificationSseBroker;
    private final SecurityContextHolderStrategy securityContextHolderStrategy =
            SecurityContextHolder.getContextHolderStrategy();

    /**
     * 触发并下发 XSRF-TOKEN Cookie，同时返回令牌元数据供前端读取
     *
     * @param csrfToken Spring Security 注入的 CSRF 令牌
     * @return CSRF 令牌信息
     */
    @Operation(summary = "获取 CSRF 令牌", description = "触发 XSRF-TOKEN Cookie 下发并返回令牌元数据")
    @GetMapping("/csrf")
    public CsrfTokenVO csrf(CsrfToken csrfToken) {
        return new CsrfTokenVO(
                csrfToken.getHeaderName(),
                csrfToken.getParameterName(),
                csrfToken.getToken()
        );
    }

    /**
     * 探测当前浏览器会话状态并顺带同步 XSRF-TOKEN Cookie，未登录返回 200（authenticated=false）
     *
     * @param csrfToken Spring Security 注入的 CSRF 令牌
     * @param request   HTTP 请求
     * @return 当前会话登录态及用户信息
     */
    @Operation(summary = "探测当前会话状态", description = "同步 XSRF-TOKEN Cookie 并返回是否已登录（未登录返回 200 与 authenticated=false）")
    @GetMapping("/session")
    public AuthSessionVO session(CsrfToken csrfToken, HttpServletRequest request) {
        csrfToken.getToken();
        Optional<String> currentUserName = authenticationHelper.getCurrentUserName();
        if (currentUserName.isEmpty()) {
            return AuthSessionVO.anonymous();
        }
        try {
            return AuthSessionVO.authenticated(platformUserService.queryUserByUsername(currentUserName.get()));
        } catch (ResourceNotFoundException ex) {
            log.warn("会话对应用户已不存在，清理登录上下文: [username={}]", currentUserName.get());
            securityContextHolderStrategy.clearContext();
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            return AuthSessionVO.anonymous();
        }
    }

    /**
     * 校验用户名密码并建立有状态 Session
     *
     * @param loginRequest 登录凭据
     * @param request      HTTP 请求
     * @param response     HTTP 响应
     * @return 登录成功返回当前用户信息；认证失败返回 401 标准错误体
     */
    @Operation(summary = "用户登录", description = "校验用户名与密码并创建服务端 Session")
    @PostMapping("/login")
    public ResponseEntity<Object> login(@Valid @RequestBody LoginRequest loginRequest,
                                        HttpServletRequest request,
                                        HttpServletResponse response) {
        String username = loginRequest.getUsername().trim();
        try {
            Authentication authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(username, loginRequest.getPassword())
            );
            // 先确保存在 Session 再轮换 Session ID，防止会话固定攻击
            request.getSession(true);
            request.changeSessionId();

            SecurityContext context = securityContextHolderStrategy.createEmptyContext();
            context.setAuthentication(authentication);
            securityContextHolderStrategy.setContext(context);
            securityContextRepository.saveContext(context, request, response);

            platformUserService.recordLoginSuccess(authentication.getName());
            PlatformUserVO currentUser = platformUserService.queryUserByUsername(authentication.getName());
            log.info("用户登录成功: [username={}]", authentication.getName());
            return ResponseEntity.ok(currentUser);
        } catch (AuthenticationException ex) {
            if (ex instanceof BadCredentialsException) {
                platformUserService.recordLoginFailure(username);
            }
            String errorCode = AuthenticationErrorCode.from(ex);
            String message = resolveAuthFailureMessage(ex);
            log.warn("用户登录失败: [username={}, errorCode={}]", username, errorCode);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(RestErrorResponse.of(HttpStatus.UNAUTHORIZED.value(), errorCode, message));
        }
    }

    /**
     * 退出登录并彻底销毁服务端 Session
     *
     * @param request  HTTP 请求
     * @param response HTTP 响应
     */
    @Operation(summary = "退出登录", description = "销毁 PostgreSQL Session 并清除认证上下文")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = securityContextHolderStrategy.getContext().getAuthentication();
        String username = authentication != null ? authentication.getName() : null;
        SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();
        logoutHandler.setInvalidateHttpSession(true);
        logoutHandler.setClearAuthentication(true);
        logoutHandler.logout(request, response, authentication);
        if (username != null) {
            notificationSseBroker.closeUserConnections(username);
        }
        log.info("用户退出登录: [username={}]", username != null ? username : "anonymous");
    }

    /**
     * 获取当前登录用户信息
     *
     * @return 当前登录用户信息
     */
    @Operation(summary = "获取当前用户", description = "获取当前登录用户的最新信息")
    @GetMapping("/me")
    public PlatformUserVO currentUser() {
        String currentUserName = authenticationHelper.getCurrentUserName()
                .orElseThrow(() -> new IllegalStateException("用户未认证"));
        return platformUserService.queryUserByUsername(currentUserName);
    }

    private String resolveAuthFailureMessage(AuthenticationException exception) {
        return switch (exception) {
            case BadCredentialsException ignored -> "用户名或密码错误";
            case LockedException ignored -> "账号已被临时锁定，请 30 分钟后再试";
            case DisabledException ignored -> "账号已被停用，请联系管理员";
            case CredentialsExpiredException ignored -> "登录凭据已过期，请修改密码后重试";
            case AccountExpiredException ignored -> "账号已过期，请联系管理员";
            default -> "认证失败，请检查登录凭据";
        };
    }

}
