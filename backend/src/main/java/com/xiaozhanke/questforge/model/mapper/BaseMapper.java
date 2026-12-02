package com.xiaozhanke.questforge.model.mapper;

import com.xiaozhanke.questforge.model.base.BaseDTO;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import com.xiaozhanke.questforge.model.base.BaseVO;
import org.mapstruct.BeanMapping;
import org.mapstruct.MapperConfig;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;

import java.util.List;

/**
 * MapStruct 基础 Mapper 接口
 *
 * @param <E> Entity 类型, 继承自 BaseEntity
 * @param <D> DTO 类型, 继承自 BaseDTO
 * @param <V> VO 类型, 继承自 BaseVO
 * @author xiaozhanke
 */
@MapperConfig(componentModel = MappingConstants.ComponentModel.SPRING)
public interface BaseMapper<E extends BaseEntity, D extends BaseDTO, V extends BaseVO> {

    /**
     * 将实体对象转换为 DTO 对象
     */
    D entityToDto(E entity);

    /**
     * 将 DTO 对象转换为实体对象
     */
    E dtoToEntity(D dto);

    /**
     * 将实体对象列表转换为 DTO 对象列表
     */
    List<D> entityListToDtoList(List<E> entityList);

    /**
     * 将 DTO 对象列表转换为实体对象列表
     */
    List<E> dtoListToEntityList(List<D> dtoList);

    /**
     * 将 DTO 对象转换为 VO 对象
     */
    V dtoToVo(D dto);

    /**
     * 将 DTO 对象列表转换为 VO 对象列表
     */
    List<V> dtoListToVoList(List<D> dtoList);

    /**
     * 将实体对象直接转换为 VO 对象
     */
    V entityToVo(E entity);

    /**
     * 将实体对象列表直接转换为 VO 对象列表
     */
    List<V> entityListToVoList(List<E> entityList);

    /**
     * <b>[用于 PUT]</b>: 使用 DTO 的所有属性（包括 null）替换一个已存在的实体对象。
     * <p>
     * 此方法采用 MapStruct 的默认策略 ({@code NullValuePropertyMappingStrategy.SET_TO_NULL})，
     * DTO 中的 null 字段将会把实体中对应的字段也更新为 null。
     * 这完美匹配 HTTP PUT 方法的语义：用客户端提供的新状态完全替换旧状态。
     * </p>
     *
     * @param dto    源对象，包含资源的完整新状态
     * @param entity 目标对象，从数据库中查出的、待更新的实体
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createUser", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateUser", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    void replaceEntityFromDto(D dto, @MappingTarget E entity);

    /**
     * <b>[用于 PATCH]</b>: 使用 DTO 的非空属性更新一个已存在的实体对象。
     * <p>
     * 此方法采用 {@code NullValuePropertyMappingStrategy.IGNORE} 策略，
     * DTO 中的 null 字段将被忽略，不会更新到实体中对应的字段。
     * 这完美匹配 HTTP PATCH 方法的语义：只更新客户端提供的字段。
     * </p>
     *
     * @param dto    源对象，包含部分更新信息
     * @param entity 目标对象，从数据库中查出的、待更新的实体
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createUser", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateUser", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    void updateEntityFromDto(D dto, @MappingTarget E entity);

}
