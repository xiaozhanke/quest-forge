package com.xiaozhanke.questforge.model.dto.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 发送试卷 AI 对话流式消息请求参数
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "发送试卷 AI 对话流式消息请求参数")
public class PaperChatSendDTO {

    /**
     * 教师输入的提问或命题指令
     */
    @Schema(description = "用户消息内容", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "消息内容不能为空")
    @Size(max = 20000, message = "单条消息内容不能超过 20000 个字符")
    private String content;

    /**
     * 本轮是否开启深度思考（为空时继承会话配置）
     */
    @Schema(description = "是否开启深度思考（为空时继承会话配置）")
    private Boolean thinkingEnabled;

    /**
     * 本轮是否开启联网搜索与读链接（为空时继承会话配置）
     */
    @Schema(description = "是否开启联网搜索与读链接（为空时继承会话配置）")
    private Boolean webSearchEnabled;

    /**
     * 可选推理强度（low / high / max），仅在开启深度思考时生效
     */
    @Schema(description = "思考推理强度（low / high / max，可选）")
    private String reasoningEffort;

    /**
     * 本轮消息引用的参考文件附件 ID 列表（经由 /attachments 上传解析获得）
     */
    @Schema(description = "本轮引用的参考文件附件 ID 列表")
    private List<Long> attachmentIds;

    /**
     * 本轮聚焦的试题/题组位置上下文（可选）
     */
    @Valid
    @Schema(description = "本轮聚焦题位上下文（可选）")
    private PaperChatFocusContextDTO focusContext;

}
