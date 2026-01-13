package com.xiaozhanke.questforge.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户 AI 凭证视图对象
 *
 * @author xiaozhanke
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Schema(description = "用户 AI 凭证")
public class UserAiCredentialVO {

    /**
     * API Key（脱敏）
     */
    @Schema(description = "API Key（脱敏）")
    private String apiKey;

}
