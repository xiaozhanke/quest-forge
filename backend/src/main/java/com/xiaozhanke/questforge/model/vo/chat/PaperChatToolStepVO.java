package com.xiaozhanke.questforge.model.vo.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 工具调用执行步骤视图对象
 * <p>同时用于 SSE {@code tool_status} 实时事件推送与历史消息展示。</p>
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 工具调用执行步骤")
public class PaperChatToolStepVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "工具调用 ID（可选）")
    private String callId;

    @Schema(description = "工具名称（如 get_paper_specification / deepseek_web_search）")
    private String tool;

    @Schema(description = "面向用户的中文进度描述")
    private String label;

    @Schema(description = "执行状态 (running / completed / failed)")
    private String status;

    @Schema(description = "执行结果简要摘要（可选）")
    private String summary;

}
