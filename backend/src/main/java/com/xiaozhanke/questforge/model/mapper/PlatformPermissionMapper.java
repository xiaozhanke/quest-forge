package com.xiaozhanke.questforge.model.mapper;

import com.xiaozhanke.questforge.model.base.BaseMapper;
import com.xiaozhanke.questforge.model.dto.PlatformPermissionDTO;
import com.xiaozhanke.questforge.model.entity.PlatformPermission;
import com.xiaozhanke.questforge.model.vo.PlatformPermissionVO;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 平台权限映射器
 *
 * @author xiaozhanke
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface PlatformPermissionMapper
        extends BaseMapper<PlatformPermission, PlatformPermissionDTO, PlatformPermissionVO> {
}
