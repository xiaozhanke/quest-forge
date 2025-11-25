package com.xiaozhanke.questforge.model.mapper;

import com.xiaozhanke.questforge.model.base.BaseMapper;
import com.xiaozhanke.questforge.model.dto.PlatformUserDTO;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import com.xiaozhanke.questforge.model.vo.PlatformUserVO;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 平台用户映射器
 *
 * @author xiaozhanke
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface PlatformUserMapper extends BaseMapper<PlatformUser, PlatformUserDTO, PlatformUserVO> {
}
