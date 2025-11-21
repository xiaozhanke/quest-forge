package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.model.base.BaseDTO;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 平台角色数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "平台角色数据传输对象")
public class PlatformRoleDTO extends BaseDTO {

    /**
     * 角色编码
     */
    @Schema(description = "角色编码")
    @NotBlank(message = "角色编码不能为空", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private String code;

    /**
     * 角色名称
     */
    @Schema(description = "角色名称")
    @NotBlank(message = "角色名称不能为空", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private String name;

    /**
     * 角色描述
     */
    @Schema(description = "角色描述")
    private String description;

}
