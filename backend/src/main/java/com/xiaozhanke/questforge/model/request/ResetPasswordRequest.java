package com.xiaozhanke.questforge.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 重置密码请求
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "重置密码请求")
public class ResetPasswordRequest {

    /**
     * 新密码
     */
    @Schema(description = "新密码")
    @NotBlank(message = "新密码不能为空")
    private String password;

}
