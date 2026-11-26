package com.xiaozhanke.questforge.blueprint;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 多维细目表合规校验告警视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "细目表合规校验告警")
public class SpecificationAlertVO {

    @Schema(description = "告警级别（ERROR / WARNING / INFO）")
    private String level;

    @Schema(description = "告警编码")
    private String code;

    @Schema(description = "告警标题")
    private String title;

    @Schema(description = "告警详情")
    private String message;

}
