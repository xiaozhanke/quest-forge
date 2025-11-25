package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.constant.UserStatus;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 平台用户视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "平台用户")
public class PlatformUserVO extends BaseVO {

    /**
     * 用户名
     */
    @Schema(description = "用户名")
    private String username;

    /**
     * 用户昵称
     */
    @Schema(description = "用户昵称")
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
    private String phone;

    /**
     * 电子邮箱
     */
    @Schema(description = "电子邮箱")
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
     * 上次登录时间
     */
    @Schema(description = "上次登录时间")
    private LocalDateTime lastLoginTime;

    /**
     * 用户角色
     */
    @Schema(description = "用户角色")
    private Set<UserRole> roles;

}
