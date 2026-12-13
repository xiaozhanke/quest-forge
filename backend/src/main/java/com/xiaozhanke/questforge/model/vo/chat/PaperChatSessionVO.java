package com.xiaozhanke.questforge.model.vo.chat;

import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

/**
 * 试卷 AI 对话会话视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试卷 AI 对话会话视图对象")
public class PaperChatSessionVO extends BaseVO {

    @Schema(description = "关联试卷 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long paperId;

    @Schema(description = "会话归属教师用户名")
    private String ownerUsername;

    @Schema(description = "会话标题")
    private String title;

    @Schema(description = "对话模型名称")
    private String model;

    @Schema(description = "是否开启深度思考")
    private Boolean thinkingEnabled;

    @Schema(description = "是否开启联网搜索与读链接")
    private Boolean webSearchEnabled;

    @Schema(description = "会话消息总数（可选）")
    private Long messageCount;

}
