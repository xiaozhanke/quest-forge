package com.xiaozhanke.questforge.model.dto.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建试卷 AI 对话会话请求参数
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "创建试卷 AI 对话会话请求参数")
public class CreatePaperChatSessionDTO {

    /**
     * 可选初始会话标题（为空时默认为“新对话”，首轮由 DeepSeek 自动回填）
     */
    @Schema(description = "初始会话标题（可选）", example = "新对话")
    @Size(max = 120, message = "会话标题不能超过 120 个字符")
    private String title;

    /**
     * 是否开启深度思考（默认开启，以支持命题工具与智能搜索协同）
     */
    @Schema(description = "是否开启深度思考", defaultValue = "true")
    private Boolean thinkingEnabled = Boolean.TRUE;

    /**
     * 是否开启联网搜索与读链接（默认开启）
     */
    @Schema(description = "是否开启联网搜索与读链接", defaultValue = "true")
    private Boolean webSearchEnabled = Boolean.TRUE;

}
