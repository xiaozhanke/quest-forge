package com.xiaozhanke.questforge.exception;

import com.xiaozhanke.questforge.model.response.RestErrorResponse;
import com.xiaozhanke.questforge.model.response.RestErrorResponse.FieldViolation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 全局异常处理器
 *
 * @author xiaozhanke
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理资源未找到异常
     *
     * @param e 资源未找到异常
     * @return 错误响应
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<RestErrorResponse> handleResourceNotFound(ResourceNotFoundException e) {
        log.warn("资源未找到: {}", e.getMessage());
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.NOT_FOUND.value(), "NOT_FOUND", e.getMessage()
        );
        return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
    }

    /**
     * 处理资源冲突异常
     *
     * @param e 资源冲突异常
     * @return 错误响应
     */
    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<RestErrorResponse> handleDuplicateResource(DuplicateResourceException e) {
        log.warn("资源冲突: {}", e.getMessage());
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.CONFLICT.value(), "RESOURCE_CONFLICT", e.getMessage()
        );
        return new ResponseEntity<>(response, HttpStatus.CONFLICT);
    }

    /**
     * 处理数据完整性违规异常
     *
     * @param e 数据完整性违规异常
     * @return 错误响应
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<RestErrorResponse> handleDataIntegrityViolationException(DataIntegrityViolationException e) {
        log.error("数据完整性违规: {}", e.getMessage(), e);
        String message = "数据操作失败，请检查输入数据";
        // 简单的关键词匹配来提供更有意义的错误信息
        // 注意：具体的错误信息依赖于底层数据库
        String rootCauseMsg = e.getRootCause() != null ? e.getRootCause().getMessage() : e.getMessage();

        if (rootCauseMsg != null) {
            if (rootCauseMsg.contains("PRIMARY KEY")) {
                message = "系统错误：主键冲突，请联系管理员";
            } else if (rootCauseMsg.contains("Unique index") || rootCauseMsg.contains("Duplicate entry")) {
                message = "数据已存在，请检查关键字段是否重复";
            } else if (rootCauseMsg.contains("FOREIGN KEY")) {
                message = "数据关联错误，无法删除或修改已被引用的数据";
            }
        }

        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.CONFLICT.value(), "DATA_INTEGRITY_VIOLATION", message
        );
        return new ResponseEntity<>(response, HttpStatus.CONFLICT);
    }

    /**
     * 处理无效操作异常
     *
     * @param e 无效操作异常
     * @return 错误响应
     */
    @ExceptionHandler(InvalidOperationException.class)
    public ResponseEntity<RestErrorResponse> handleInvalidOperation(InvalidOperationException e) {
        log.warn("无效操作: {}", e.getMessage());
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(), "INVALID_OPERATION", e.getMessage()
        );
        return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
    }

    /**
     * 处理业务异常
     *
     * @param e 业务异常
     * @return 错误响应
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<RestErrorResponse> handleBusinessException(BusinessException e) {
        log.error("业务异常: {}", e.getMessage(), e);
        RestErrorResponse response = RestErrorResponse.of(e.getCode(), "BUSINESS_ERROR", e.getMessage());
        return new ResponseEntity<>(response, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * 处理参数验证异常 (@RequestBody)
     *
     * @param e 参数验证异常
     * @return 错误响应
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<RestErrorResponse> handleValidationException(MethodArgumentNotValidException e) {
        List<FieldViolation> details = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
                .collect(Collectors.toList());
        log.warn("参数验证异常: {}", details);
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(), "INVALID_ARGUMENT", "请求参数无效", details
        );
        return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
    }

    /**
     * 处理参数绑定异常 (form data)
     *
     * @param e 参数绑定异常
     * @return 错误响应
     */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<RestErrorResponse> handleBindException(BindException e) {
        List<FieldViolation> details = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
                .collect(Collectors.toList());
        log.warn("参数绑定异常: {}", details);
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(), "INVALID_ARGUMENT", "参数绑定失败", details
        );
        return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
    }

    /**
     * 处理无法读取 HTTP 请求体异常
     *
     * @param e 无法读取 HTTP 请求体异常
     * @return 错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<RestErrorResponse> handleHttpMessageNotReadableException(HttpMessageNotReadableException e) {
        log.warn("无法读取 HTTP 请求体: {}", e.getMessage());
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(), "BAD_REQUEST_BODY", "请求体不能为空或格式错误"
        );
        return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
    }

    /**
     * 处理认证失败异常，避免被通用 Exception 处理器吞没为 500
     *
     * @param e 认证异常
     * @return 401 错误响应
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<RestErrorResponse> handleAuthenticationException(AuthenticationException e) {
        log.warn("认证失败: {}", e.getMessage());
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.UNAUTHORIZED.value(), "UNAUTHENTICATED", "认证失败或凭据已过期，请重新登录"
        );
        return new ResponseEntity<>(response, HttpStatus.UNAUTHORIZED);
    }

    /**
     * 处理方法级权限校验拒绝异常，确保返回 403 而不是 500
     *
     * @param e 拒绝访问异常
     * @return 403 错误响应
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<RestErrorResponse> handleAccessDeniedException(AccessDeniedException e) {
        log.warn("权限不足: {}", e.getMessage());
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.FORBIDDEN.value(), "PERMISSION_DENIED", "您没有权限访问此资源"
        );
        return new ResponseEntity<>(response, HttpStatus.FORBIDDEN);
    }

    /**
     * 处理所有其他未捕获的异常
     *
     * @param e 异常
     * @return 错误响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<RestErrorResponse> handleException(Exception e) {
        log.error("服务器内部错误", e);
        RestErrorResponse response = RestErrorResponse.of(
                HttpStatus.INTERNAL_SERVER_ERROR.value(), "INTERNAL_SERVER_ERROR", e.getMessage()
        );
        return new ResponseEntity<>(response, HttpStatus.INTERNAL_SERVER_ERROR);
    }

} 