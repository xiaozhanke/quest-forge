package com.xiaozhanke.questforge.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 情境题组子题按卷微调配置
 *
 * @author xiaozhanke
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "情境题组子题分值微调与显隐配置")
public class SubItemOverrideDTO {

    /**
     * 本卷覆盖后的子题分值
     */
    @Schema(description = "覆盖分值")
    private BigDecimal score;

    /**
     * 是否在本卷中隐藏该子题
     */
    @Schema(description = "是否隐藏该子题")
    private Boolean hidden = Boolean.FALSE;

}
