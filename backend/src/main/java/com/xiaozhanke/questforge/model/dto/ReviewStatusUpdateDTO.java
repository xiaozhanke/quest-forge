package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 审核状态流转请求载荷
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "审核状态流转参数")
public class ReviewStatusUpdateDTO {

    @Schema(description = "目标审核状态", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "目标审核状态不能为空")
    private ReviewStatus status;

    @Schema(description = "审核备注或流转说明（可选）")
    private String comment;

}
