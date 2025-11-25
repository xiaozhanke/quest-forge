package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PlatformPermission;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 平台权限持久层接口
 *
 * @author xiaozhanke
 */
@Repository
public interface PlatformPermissionRepository extends BaseRepository<PlatformPermission, Long> {

    /**
     * 根据权限编码查询权限
     *
     * @param code 权限编码
     * @return 权限
     */
    Optional<PlatformPermission> findByCode(String code);

    /**
     * 根据权限编码列表查询权限
     *
     * @param codes 权限编码列表
     * @return 权限列表
     */
    List<PlatformPermission> findByCodeIn(Collection<String> codes);

}
