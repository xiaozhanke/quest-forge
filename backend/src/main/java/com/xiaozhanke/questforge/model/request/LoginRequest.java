package com.xiaozhanke.questforge.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 用户名密码登录请求
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "登录请求")
public class LoginRequest {

    /**
     * 用户名
     */
    @Schema(description = "用户名", example = "admin")
    @NotBlank(message = "用户名不能为空")
    private String username;

    /**
     * 登录密码
     */
    @Schema(description = "登录密码")
    @NotBlank(message = "密码不能为空")
    private String password;

}
