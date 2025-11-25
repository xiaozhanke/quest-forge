package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.model.base.BaseDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 平台权限数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "平台权限数据传输对象")
public class PlatformPermissionDTO extends BaseDTO {

    @Schema(description = "权限名称")
    private String name;

    @Schema(description = "权限描述")
    private String description;

    @Schema(description = "权限编码")
    private String code;

}
