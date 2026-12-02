package com.xiaozhanke.questforge.model.mapper;

import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.vo.FileRecordVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 文件记录映射器
 *
 * @author xiaozhanke
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface FileRecordMapper {

    /**
     * 将文件记录实体转换为视图对象，并生成受控文件访问路径 {@code /api/files/{id}}
     *
     * @param entity 文件记录实体
     * @return 文件记录视图对象
     */
    @Mapping(target = "url", expression = "java(\"/api/files/\" + entity.getId())")
    FileRecordVO entityToVo(FileRecord entity);
}
