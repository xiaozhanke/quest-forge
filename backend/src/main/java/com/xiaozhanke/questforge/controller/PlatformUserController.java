package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.model.dto.PlatformUserDTO;
import com.xiaozhanke.questforge.model.request.ResetPasswordRequest;
import com.xiaozhanke.questforge.model.request.UpdatePasswordRequest;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import com.xiaozhanke.questforge.model.vo.PlatformUserVO;
import com.xiaozhanke.questforge.service.PlatformUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * 用户信息接口
 *
 * @author xiaozhanke
 */
@Tag(name = "users", description = "用户信息接口")
@RestController
@RequestMapping("/api/users")
public class PlatformUserController {

    private final PlatformUserService platformUserService;

    public PlatformUserController(PlatformUserService platformUserService) {
        this.platformUserService = platformUserService;
    }

    /**
     * 创建用户
     *
     * @param dto 创建用户参数
     * @return 保存后的用户信息
     */
    @Operation(summary = "创建用户", description = "创建用户")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @PostMapping
    public ResponseEntity<PlatformUserVO> addUser(@Validated(ValidationGroups.Create.class)
                                                  @RequestBody PlatformUserDTO dto) {
        PlatformUserVO createdRecord = platformUserService.createUser(dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(createdRecord.getId()).toUri();
        return ResponseEntity.created(location).body(createdRecord);
    }

    /**
     * 分页查询用户列表
     *
     * @param searchKey 搜索关键词
     * @param pageable  分页参数
     * @return 分页结果
     */
    @Operation(summary = "分页查询用户列表", description = "分页查询用户列表")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @GetMapping("/page")
    public PageResult<PlatformUserVO> queryPage(@Parameter(description = "搜索关键词")
                                                @RequestParam(required = false) String searchKey,
                                                @Parameter(
                                                        description = "分页参数",
                                                        example = "{\"page\": 0, \"size\": 20, \"sort\": " +
                                                                "\"updateTime,desc\"}"
                                                )
                                                @PageableDefault(
                                                        size = 20,
                                                        sort = "updateTime",
                                                        direction = Sort.Direction.DESC
                                                ) Pageable pageable) {
        return platformUserService.queryPage(searchKey, pageable);
    }

    /**
     * 获取用户
     *
     * @param id 用户 ID
     * @return 用户信息
     */
    @Operation(summary = "获取用户", description = "根据 ID 获取用户")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @GetMapping("/{id}")
    public PlatformUserVO getUser(@Parameter(description = "用户 ID", required = true) @PathVariable Long id) {
        return platformUserService.queryUser(id);
    }

    /**
     * 更新用户
     *
     * @param id  用户 ID
     * @param dto 更新参数
     * @return 更新后的用户信息
     */
    @Operation(summary = "更新用户", description = "更新用户")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @PutMapping("/{id}")
    public PlatformUserVO updateUser(@Parameter(description = "用户 ID", required = true) @PathVariable Long id,
                                     @Validated(ValidationGroups.Update.class) @RequestBody PlatformUserDTO dto) {
        return platformUserService.updateUserById(id, dto);
    }

    /**
     * 删除用户
     *
     * @param id 用户 ID
     */
    @Operation(summary = "删除用户", description = "删除用户")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUser(@Parameter(description = "用户 ID", required = true) @PathVariable Long id) {
        platformUserService.deleteUser(id);
    }

    /**
     * 批量删除用户
     *
     * @param ids 用户 ID 列表
     */
    @Operation(summary = "删除用户", description = "删除用户")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUsers(@Parameter(description = "用户 ID 列表", required = true) @RequestBody List<Long> ids) {
        platformUserService.deleteUsers(ids);
    }

    /**
     * 修改当前用户基本信息
     *
     * @param dto 用户信息参数
     * @return 保存后的用户信息
     */
    @Operation(summary = "修改当前用户信息", description = "修改当前用户基本信息")
    @PutMapping("/me/profiles")
    public PlatformUserVO updateUserProfile(@Validated(ValidationGroups.Update.class)
                                            @RequestBody PlatformUserDTO dto) {
        return platformUserService.updateCurrentUserProfile(dto);
    }

    /**
     * 修改当前用户登录密码
     *
     * @param params 修改密码参数
     */
    @Operation(summary = "修改当前用户密码", description = "修改当前用户登录密码")
    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateUserPassword(@Validated @RequestBody UpdatePasswordRequest params) {
        platformUserService.updateCurrentUserPassword(params);
    }

    /**
     * 重置用户密码（管理员）
     *
     * @param id     用户 ID
     * @param params 重置密码参数
     */
    @Operation(summary = "重置用户密码", description = "管理员重置用户密码")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @PutMapping("/{id}/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Parameter(description = "用户 ID", required = true) @PathVariable Long id,
                              @Validated @RequestBody ResetPasswordRequest params) {
        platformUserService.resetPassword(id, params.getPassword());
    }

}
