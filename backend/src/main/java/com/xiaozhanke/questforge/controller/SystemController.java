package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.model.vo.PlatformPermissionVO;
import com.xiaozhanke.questforge.model.vo.RegionVO;
import com.xiaozhanke.questforge.service.RegionService;
import com.xiaozhanke.questforge.service.SystemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 系统管理接口
 *
 * @author xiaozhanke
 */
@Tag(name = "system", description = "系统管理接口")
@RestController
@RequestMapping("/api/system")
@RequiredArgsConstructor
public class SystemController {

    private final SystemService systemService;
    private final RegionService regionService;

    /**
     * 获取所有权限列表
     *
     * @return 所有权限列表
     */
    @Operation(summary = "获取所有权限列表", description = "获取系统支持的所有功能权限列表")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @GetMapping("/permissions")
    public List<PlatformPermissionVO> getAllPermissions() {
        return systemService.getAllPermissions();
    }

    /**
     * 获取所有角色列表
     *
     * @return 所有角色列表
     */
    @Operation(summary = "获取所有角色列表", description = "获取系统预定义的角色枚举")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @GetMapping("/roles")
    public List<Map<String, String>> getAllRoles() {
        return Arrays.stream(UserRole.values())
                .map(role -> Map.of(
                        "code", role.getCode(),
                        "name", role.getName()
                ))
                .collect(Collectors.toList());
    }

    /**
     * 获取角色权限矩阵
     *
     * @return 角色权限矩阵
     */
    @Operation(summary = "获取角色权限矩阵", description = "获取所有角色的当前权限配置")
    @GetMapping("/matrix")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    public Map<String, List<String>> getPermissionMatrix() {
        return systemService.getRolePermissionMatrix();
    }

    /**
     * 更新角色权限
     *
     * @param roleCode        角色编码
     * @param permissionCodes 权限编码列表
     */
    @Operation(summary = "更新角色权限", description = "更新指定角色的权限列表")
    @PreAuthorize("hasAuthority('" + PermissionCode.USER_MANAGE + "')")
    @PutMapping("/roles/{roleCode}/permissions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateRolePermissions(
            @Parameter(description = "角色编码", example = "TEACHER") @PathVariable String roleCode,
            @RequestBody List<String> permissionCodes) {
        systemService.updateRolePermissions(UserRole.valueOf(roleCode), permissionCodes);
    }

    /**
     * 获取地区树形结构
     * 用于前端级联选择器
     *
     * @return 地区树形列表
     */
    @Operation(summary = "获取地区树形结构", description = "获取地区树形数据，用于级联选择器")
    @GetMapping("/regions")
    public List<RegionVO> getRegionTree() {
        return regionService.getRegionTree();
    }

}
