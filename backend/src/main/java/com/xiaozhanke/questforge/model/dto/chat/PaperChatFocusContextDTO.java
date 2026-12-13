package com.xiaozhanke.questforge.model.dto.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.io.Serial;
import java.io.Serializable;

/**
 * 试卷 AI 对话聚焦题位上下文
 * <p>用于标识教师当前在组卷画布中选中的独立题、情境题组或子问位置，
 * 以便后端精准注入该题详情及关联本地插图。</p>
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "试卷对话聚焦题位上下文")
public class PaperChatFocusContextDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "当前聚焦的试卷编排项 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long paperItemId;

    @Schema(description = "若聚焦在题组子问，则为子问母题 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long subQuestionId;

    @Schema(description = "关联情境题组 ID（可选）")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long groupId;

    @Schema(description = "关联独立母题 ID（可选）")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long questionId;

    @Schema(description = "所属大题栏目 ID（可选）")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long sectionId;

    @Schema(description = "卷面显示题号（如 3 或 三(2)）")
    private String displayNo;

    @Schema(description = "界面展示标签（如 第 3 题）")
    private String label;

}
