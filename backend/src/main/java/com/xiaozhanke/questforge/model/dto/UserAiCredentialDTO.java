package com.xiaozhanke.questforge.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 用户 AI 凭证数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "用户 AI 凭证数据传输对象")
public class UserAiCredentialDTO {

    /**
     * API Key
     */
    @NotBlank(message = "API Key 不能为空")
    @Schema(description = "API Key")
    private String apiKey;

}
