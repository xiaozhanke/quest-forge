package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 平台权限视图对象
 *
 * @author xiaozhanke
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "平台权限")
public class PlatformPermissionVO extends BaseVO {

    @Schema(description = "权限名称")
    private String name;

    @Schema(description = "权限描述")
    private String description;

    @Schema(description = "权限编码")
    private String code;

}
