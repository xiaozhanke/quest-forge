package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PlatformRole;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 平台角色持久层接口
 *
 * @author xiaozhanke
 */
@Repository
public interface PlatformRoleRepository extends BaseRepository<PlatformRole, Long> {

    Optional<PlatformRole> findByCode(String code);

    List<PlatformRole> findByCodeIn(List<String> codeList);

}
