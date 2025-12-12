package com.xiaozhanke.questforge.model.mapper;

import com.xiaozhanke.questforge.model.base.BaseMapper;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.repository.PlatformUserRepository;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;

import java.util.Optional;

/**
 * 试卷映射器
 *
 * @author xiaozhanke
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE,
        uses = {FileRecordMapper.class})
@CacheConfig(cacheNames = "userNickname")
public abstract class PaperMapper implements BaseMapper<Paper, PaperDTO, PaperVO> {

    @Autowired
    protected PlatformUserRepository platformUserRepository;

    @Override
    @Mapping(target = "creator", source = "createUser", qualifiedByName = "usernameToNickname")
    public abstract PaperVO entityToVo(Paper entity);

    /**
     * 将用户名转换为用户昵称
     *
     * @param username 用户名
     * @return 用户昵称
     */
    @Named("usernameToNickname")
    @Cacheable(key = "#username", unless = "#result == null")
    public String getNickname(String username) {
        if (username == null) {
            return null;
        }
        Optional<PlatformUser> user = platformUserRepository.findByUsername(username);
        return user.map(PlatformUser::getNickname).orElse(username);
    }

}
