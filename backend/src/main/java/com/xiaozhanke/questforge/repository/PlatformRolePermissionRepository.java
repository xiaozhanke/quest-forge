package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.constant.UserRole;
import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PlatformRolePermission;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * 平台角色权限持久层接口
 *
 * @author xiaozhanke
 */
@Repository
public interface PlatformRolePermissionRepository extends BaseRepository<PlatformRolePermission, Long> {

    /**
     * 根据角色查询所有关联权限
     *
     * @param role 角色
     * @return 关联权限列表
     */
    List<PlatformRolePermission> findByRole(UserRole role);

    /**
     * 根据角色列表查询所有关联权限
     *
     * @param roles 角色列表
     * @return 关联权限列表
     */
    List<PlatformRolePermission> findByRoleIn(Collection<UserRole> roles);

}
