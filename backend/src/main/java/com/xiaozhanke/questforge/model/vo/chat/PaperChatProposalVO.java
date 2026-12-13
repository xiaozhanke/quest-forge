package com.xiaozhanke.questforge.model.vo.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;

/**
 * AI 改题/加题变更提案视图对象
 * <p>承载写操作提案卡片的完整结构，前端通过 {@code baseHash} 执行防脏写校验，
 * 并在教师确认后经由写时复制链路应用到当前试卷。</p>
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 改题/加题变更提案卡片")
public class PaperChatProposalVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "提案唯一标识")
    private String proposalId;

    @Schema(description = "提案类型 (UPDATE_QUESTION / UPDATE_GROUP_MATERIAL / CREATE_QUESTION / REPLACE_FROM_BANK)")
    private String type;

    @Schema(description = "提案状态 (PENDING / APPLIED / DISMISSED)")
    private String status;

    @Schema(description = "变更摘要说明")
    private String summary;

    @Schema(description = "生成提案时目标题内容的防脏写哈希")
    private String baseHash;

    @Schema(description = "提案结构化字段载荷")
    private Map<String, Object> payload;

    @Schema(description = "应用后生成的新派生题 ID（可选）")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long appliedQuestionId;

    @Schema(description = "应用后关联或新增的试卷编排项 ID（可选）")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long appliedPaperItemId;

}
