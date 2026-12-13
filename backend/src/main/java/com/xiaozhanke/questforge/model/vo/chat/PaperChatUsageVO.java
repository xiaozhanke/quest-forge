package com.xiaozhanke.questforge.model.vo.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 对话轮次 Token 用量与前缀缓存命中统计视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Token 用量与前缀缓存命中统计")
public class PaperChatUsageVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "输入提示词总 Token 数")
    private Integer promptTokens;

    @Schema(description = "命中 DeepSeek 前缀缓存的输入 Token 数")
    private Integer cacheHitTokens;

    @Schema(description = "未命中缓存的输入 Token 数")
    private Integer cacheMissTokens;

    @Schema(description = "输出补全总 Token 数")
    private Integer completionTokens;

    @Schema(description = "深度思考消耗的推理 Token 数（可选）")
    private Integer reasoningTokens;

    @Schema(description = "总 Token 数")
    private Integer totalTokens;

}
