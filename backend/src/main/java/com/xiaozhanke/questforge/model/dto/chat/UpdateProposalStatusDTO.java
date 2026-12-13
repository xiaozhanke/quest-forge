package com.xiaozhanke.questforge.model.dto.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 更新 AI 改题/加题提案状态请求参数
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "更新 AI 变更提案状态请求参数")
public class UpdateProposalStatusDTO {

    /**
     * 目标提案状态（PENDING / APPLIED / DISMISSED）
     */
    @Schema(description = "提案状态 (PENDING / APPLIED / DISMISSED)", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "提案状态不能为空")
    @Pattern(regexp = "^(PENDING|APPLIED|DISMISSED)$", message = "提案状态仅支持 PENDING、APPLIED 或 DISMISSED")
    private String status;

    /**
     * 教师点击「应用到本卷」后通过写时复制或新增生成的派生题 ID（可选，用于追溯）
     */
    @Schema(description = "应用后生成的新派生题 ID（可选）")
    private Long appliedQuestionId;

    /**
     * 应用后关联或新增的试卷编排项 ID（可选）
     */
    @Schema(description = "应用后关联的试卷编排项 ID（可选）")
    private Long appliedPaperItemId;

}
