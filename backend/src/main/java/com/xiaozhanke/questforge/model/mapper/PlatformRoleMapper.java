package com.xiaozhanke.questforge.model.mapper;

import com.xiaozhanke.questforge.model.base.BaseMapper;
import com.xiaozhanke.questforge.model.dto.PlatformRoleDTO;
import com.xiaozhanke.questforge.model.entity.PlatformRole;
import com.xiaozhanke.questforge.model.vo.PlatformRoleVO;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 平台角色映射器
 *
 * @author xiaozhanke
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface PlatformRoleMapper extends BaseMapper<PlatformRole, PlatformRoleDTO, PlatformRoleVO> {
}
