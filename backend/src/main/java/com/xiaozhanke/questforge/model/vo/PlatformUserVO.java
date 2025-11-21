package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.List;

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
     * 用户角色
     */
    @Schema(description = "用户角色")
    private List<RoleInfo> roles;

    /**
     * 角色简要信息
     *
     * @param name 角色名称
     * @param code 角色编码
     */
    @Schema(description = "角色简要信息")
    public record RoleInfo(
            @Schema(description = "角色名称") String name,
            @Schema(description = "角色编码") String code
    ) {
    }
}
