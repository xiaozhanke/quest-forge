package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.constant.UserStatus;
import com.xiaozhanke.questforge.model.base.BaseDTO;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.Set;

/**
 * 平台用户数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "平台用户数据传输对象")
public class PlatformUserDTO extends BaseDTO {

    /**
     * 用户名
     */
    @Schema(description = "用户名")
    @NotBlank(message = "用户名不能为空", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private String username;

    /**
     * 密码
     */
    @Schema(description = "密码")
    @NotBlank(message = "密码不能为空", groups = {ValidationGroups.Create.class})
    @Null(
            message = "更新操作不允许修改密码，密码必须为空",
            groups = {ValidationGroups.Update.class, ValidationGroups.Patch.class}
    )
    private String password;

    /**
     * 用户昵称
     */
    @Schema(description = "用户昵称")
    @NotBlank(message = "用户昵称不能为空", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private String nickname;

    /**
     * 头像
     */
    @Schema(description = "头像")
    private String avatar;

    /**
     * 手机号码
     */
    @Schema(description = "手机号码")
    @Pattern(
            regexp = "^1[3-9]\\d{9}$",
            message = "手机号码格式不正确",
            groups = {ValidationGroups.Create.class, ValidationGroups.Update.class}
    )
    private String phone;

    /**
     * 电子邮箱
     */
    @Schema(description = "电子邮箱")
    @Email(message = "邮箱格式不正确", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private String email;

    /**
     * 个人简介
     */
    @Schema(description = "个人简介")
    private String description;

    /**
     * 用户状态
     */
    @Schema(description = "用户状态")
    private UserStatus status;

    /**
     * 用户角色
     */
    @Schema(description = "用户角色")
    private Set<UserRole> roles;

}
