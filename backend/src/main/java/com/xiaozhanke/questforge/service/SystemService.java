package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.model.entity.PlatformPermission;
import com.xiaozhanke.questforge.model.entity.PlatformRolePermission;
import com.xiaozhanke.questforge.model.mapper.PlatformPermissionMapper;
import com.xiaozhanke.questforge.model.vo.PlatformPermissionVO;
import com.xiaozhanke.questforge.repository.PlatformPermissionRepository;
import com.xiaozhanke.questforge.repository.PlatformRolePermissionRepository;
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
@Service
public class SystemService {

    private final PlatformPermissionRepository permissionRepository;
    private final PlatformRolePermissionRepository rolePermissionRepository;
    private final PlatformPermissionMapper permissionMapper;

    public SystemService(PlatformPermissionRepository permissionRepository,
                         PlatformRolePermissionRepository rolePermissionRepository,
                         PlatformPermissionMapper permissionMapper) {
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionMapper = permissionMapper;
    }

    /**
     * 初始化/同步基础权限数据
     */
    @Transactional
    public void initBasicPermissions() {
        createPermissionIfAbsent(PermissionCode.QUESTION_UPLOAD, "试题上传", "允许上传并解析新试题");
        createPermissionIfAbsent(PermissionCode.BANK_PUBLIC_ACCESS, "公共题库访问", "查看全校共享的试题资源");
        createPermissionIfAbsent(PermissionCode.BANK_PERSONAL_MANAGE, "个人题库管理", "增删改查个人的试题");
        createPermissionIfAbsent(PermissionCode.PAPER_GENERATE, "智能组卷", "使用画布功能生成试卷");
        createPermissionIfAbsent(PermissionCode.DATA_ANALYSIS, "数据分析", "查看全校考点分布与趋势");
        createPermissionIfAbsent(PermissionCode.USER_MANAGE, "用户管理", "添加用户及修改权限");
    }

    private void createPermissionIfAbsent(String code, String name, String description) {
        if (permissionRepository.findByCode(code).isEmpty()) {
            PlatformPermission p = new PlatformPermission();
            p.setCode(code);
            p.setName(name);
            p.setDescription(description);
            permissionRepository.save(p);
        }
    }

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
        List<PlatformRolePermission> all = rolePermissionRepository.findAll();

        // Group by Role
        return Arrays.stream(UserRole.values())
                .collect(Collectors.toMap(
                        UserRole::name,
                        role -> all.stream()
                                .filter(rolePermission -> rolePermission.getRole() == role)
                                .map(rolePermission -> rolePermission.getPermission().getCode())
                                .collect(Collectors.toList())
                ));
    }

    /**
     * 更新角色的权限列表
     */
    @Transactional
    public void updateRolePermissions(UserRole role, List<String> permissionCodes) {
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
            toAdd = permissionsToAdd.stream()
                    .map(p -> {
                        PlatformRolePermission link = new PlatformRolePermission();
                        link.setRole(role);
                        link.setPermission(p);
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
    }

    /**
     * 根据角色列表获取所有权限编码
     */
    @Transactional(readOnly = true)
    public Set<String> getPermissionsForRoles(List<UserRole> roles) {
        if (roles == null || roles.isEmpty()) {
            return Set.of();
        }
        return rolePermissionRepository.findByRoleIn(roles).stream()
                .map(rp -> rp.getPermission().getCode())
                .collect(Collectors.toSet());
    }

}
