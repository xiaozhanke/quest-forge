package com.xiaozhanke.questforge.model.vo.chat;

import com.xiaozhanke.questforge.model.base.BaseVO;
import com.xiaozhanke.questforge.model.dto.chat.PaperChatFocusContextDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.util.List;

/**
 * 试卷 AI 对话消息视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试卷 AI 对话消息视图对象")
public class PaperChatMessageVO extends BaseVO {

    @Schema(description = "所属会话 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long sessionId;

    @Schema(description = "会话内序号")
    private Integer seqNo;

    @Schema(description = "消息角色 (user / assistant / tool)")
    private String role;

    @Schema(description = "消息正文 (Markdown)")
    private String content;

    @Schema(description = "深度思考过程原文")
    private String reasoningContent;

    @Schema(description = "关联工具调用 ID（role=tool 时有效）")
    private String toolCallId;

    @Schema(description = "关联工具名称（role=tool 时有效）")
    private String toolName;

    @Schema(description = "工具调用执行步骤列表")
    private List<PaperChatToolStepVO> toolSteps;

    @Schema(description = "联网检索与读链接引用来源列表")
    private List<PaperChatCitationVO> citations;

    @Schema(description = "改题/加题变更提案卡片列表")
    private List<PaperChatProposalVO> proposals;

    @Schema(description = "本条消息附带的参考文件附件列表")
    private List<PaperChatAttachmentVO> attachments;

    @Schema(description = "本条消息聚焦的题位上下文")
    private PaperChatFocusContextDTO focusContext;

    @Schema(description = "Token 用量与缓存命中统计")
    private PaperChatUsageVO usage;

}
