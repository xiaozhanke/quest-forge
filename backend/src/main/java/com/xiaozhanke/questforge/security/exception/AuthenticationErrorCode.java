package com.xiaozhanke.questforge.security.exception;

import org.springframework.security.authentication.AccountExpiredException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;

/**
 * 认证失败业务错误码映射：将 Spring Security 异常子类映射为静态登录页可识别的业务错误码。
 *
 * @author xiaozhanke
 */
public final class AuthenticationErrorCode {

    public static final String INVALID_CREDENTIALS = "INVALID_CREDENTIALS";
    public static final String CREDENTIALS_EXPIRED = "CREDENTIALS_EXPIRED";
    public static final String ACCOUNT_LOCKED = "ACCOUNT_LOCKED";
    public static final String ACCOUNT_DISABLED = "ACCOUNT_DISABLED";
    public static final String ACCOUNT_EXPIRED = "ACCOUNT_EXPIRED";
    public static final String AUTHENTICATION_FAILED = "AUTHENTICATION_FAILED";

    private AuthenticationErrorCode() {
    }

    /**
     * 按异常类型映射业务错误码
     */
    public static String from(AuthenticationException exception) {
        return switch (exception) {
            case BadCredentialsException ignored -> INVALID_CREDENTIALS;
            case CredentialsExpiredException ignored -> CREDENTIALS_EXPIRED;
            case LockedException ignored -> ACCOUNT_LOCKED;
            case DisabledException ignored -> ACCOUNT_DISABLED;
            case AccountExpiredException ignored -> ACCOUNT_EXPIRED;
            default -> AUTHENTICATION_FAILED;
        };
    }

}
