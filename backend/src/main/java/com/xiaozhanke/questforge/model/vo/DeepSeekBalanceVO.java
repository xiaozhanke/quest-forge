package com.xiaozhanke.questforge.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DeepSeek 账户余额视图对象
 *
 * @author xiaozhanke
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Schema(description = "DeepSeek 账户余额")
public class DeepSeekBalanceVO {

    /**
     * 账户是否可用
     */
    @Schema(description = "账户是否可用")
    private Boolean isAvailable;

    /**
     * 货币类型
     */
    @Schema(description = "货币类型 (CNY/USD)")
    private String currency;

    /**
     * 总可用余额
     */
    @Schema(description = "总可用余额")
    private String totalBalance;

    /**
     * 赠金余额
     */
    @Schema(description = "赠金余额")
    private String grantedBalance;

    /**
     * 充值余额
     */
    @Schema(description = "充值余额")
    private String toppedUpBalance;

}
