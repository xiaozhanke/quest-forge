package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.UserRole;
import com.xiaozhanke.questforge.model.entity.PlatformPermission;
import com.xiaozhanke.questforge.model.entity.PlatformRolePermission;
import com.xiaozhanke.questforge.model.mapper.PlatformPermissionMapper;
import com.xiaozhanke.questforge.model.vo.PlatformPermissionVO;
import com.xiaozhanke.questforge.repository.PlatformPermissionRepository;
import com.xiaozhanke.questforge.repository.PlatformRolePermissionRepository;
import com.xiaozhanke.questforge.security.user.UserAuthorityCacheService;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 系统管理服务
 * 处理权限、菜单等系统级配置
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemService {

    private final PlatformPermissionRepository permissionRepository;
    private final PlatformRolePermissionRepository rolePermissionRepository;
    private final PlatformPermissionMapper permissionMapper;
    private final AuthenticationHelper authenticationHelper;
    private final UserAuthorityCacheService userAuthorityCacheService;

    /**
     * 获取所有系统定义的权限
     */
    @Transactional(readOnly = true)
    public List<PlatformPermissionVO> getAllPermissions() {
        return permissionRepository.findAll().stream()
                .map(permissionMapper::entityToVo)
                .collect(Collectors.toList());
    }

    /**
     * 获取角色与权限的矩阵数据
     *
     * @return Map<Role, List<PermissionCode>>
     */
    @Transactional(readOnly = true)
    public Map<String, List<String>> getRolePermissionMatrix() {
        List<PlatformRolePermission> rolePermissionList = rolePermissionRepository.findAll();

        // 按角色分组
        return Arrays.stream(UserRole.values())
                .collect(Collectors.toMap(
                        UserRole::name,
                        role -> rolePermissionList.stream()
                                .filter(rolePermission -> rolePermission.getRole() == role)
                                .map(rolePermission -> rolePermission.getPermission().getCode())
                                .collect(Collectors.toList())
                ));
    }

    /**
     * 更新角色的权限列表
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateRolePermissions(UserRole role, List<String> permissionCodes) {
        String operator = authenticationHelper.getCurrentUserName().orElse("system");
        log.info("开始更新角色权限配置: [operator={}, role={}, requestCodesCount={}]",
                operator, role, permissionCodes == null ? 0 : permissionCodes.size());
        // 获取角色现有的权限关联
        List<PlatformRolePermission> existingLinks = rolePermissionRepository.findByRole(role);
        Set<String> existingCodes = existingLinks.stream()
                .map(link -> link.getPermission().getCode())
                .collect(Collectors.toSet());

        // 预处理新权限列表（去重、防空）
        Set<String> newCodes = (permissionCodes == null) ? new HashSet<>() : new HashSet<>(permissionCodes);

        // 计算需要删除的 (在 existing 中但不在 new 中)
        List<PlatformRolePermission> toRemove = existingLinks.stream()
                .filter(link -> !newCodes.contains(link.getPermission().getCode()))
                .collect(Collectors.toList());

        // 计算需要新增的 (在 new 中但不在 existing 中)
        Set<String> codesToAdd = newCodes.stream()
                .filter(code -> !existingCodes.contains(code))
                .collect(Collectors.toSet());

        List<PlatformRolePermission> toAdd = Collections.emptyList();
        if (!codesToAdd.isEmpty()) {
            // 批量查出需要新增的 Permission 实体
            List<PlatformPermission> permissionsToAdd = permissionRepository.findByCodeIn(codesToAdd);
            if (permissionsToAdd.size() != codesToAdd.size()) {
                Set<String> foundCodes = permissionsToAdd.stream()
                        .map(PlatformPermission::getCode)
                        .collect(Collectors.toSet());
                codesToAdd.stream()
                        .filter(code -> !foundCodes.contains(code))
                        .forEach(invalidCode -> log.warn("忽略无效的权限编码: [role={}, invalidCode={}]", role, invalidCode));
            }
            toAdd = permissionsToAdd.stream()
                    .map(permission -> {
                        PlatformRolePermission link = new PlatformRolePermission();
                        link.setRole(role);
                        link.setPermission(permission);
                        return link;
                    })
                    .collect(Collectors.toList());
        }

        // 执行操作
        if (!toRemove.isEmpty()) {
            rolePermissionRepository.deleteAll(toRemove);
        }
        if (!toAdd.isEmpty()) {
            rolePermissionRepository.saveAll(toAdd);
        }

        List<String> removedCodes = toRemove.stream()
                .map(link -> link.getPermission().getCode())
                .toList();
        List<String> addedCodes = toAdd.stream()
                .map(link -> link.getPermission().getCode())
                .toList();
        // 仅当发生实际变更时才打印详情并失效 Caffeine 实时权限缓存（在线用户下一次请求无缝生效，不踢下线）
        if (!removedCodes.isEmpty() || !addedCodes.isEmpty()) {
            log.info("角色权限更新完成: [operator={}, role={}, addedCount={}, removedCount={}, added={}, removed={}]",
                    operator, role, addedCodes.size(), removedCodes.size(), addedCodes, removedCodes);
            userAuthorityCacheService.evictAllUserAuthorities();
        } else {
            log.info("角色权限更新完成: [operator={}, role={}]", operator, role);
        }
    }

    /**
     * 根据角色列表获取所有权限编码（复用 Caffeine 角色权限缓存）
     */
    @Transactional(readOnly = true)
    public Set<String> getPermissionsForRoles(List<UserRole> roles) {
        return userAuthorityCacheService.loadPermissionsForRoles(roles);
    }

}
