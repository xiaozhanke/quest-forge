package com.xiaozhanke.questforge.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * CSRF 令牌响应对象
 *
 * @param headerName    请求头名称（默认 X-XSRF-TOKEN）
 * @param parameterName 表单参数名称（默认 _csrf）
 * @param token         CSRF 令牌值
 * @author xiaozhanke
 */
@Schema(description = "CSRF 令牌信息")
public record CsrfTokenVO(
        @Schema(description = "请求头名称") String headerName,
        @Schema(description = "参数名称") String parameterName,
        @Schema(description = "CSRF 令牌值") String token
) {
}
