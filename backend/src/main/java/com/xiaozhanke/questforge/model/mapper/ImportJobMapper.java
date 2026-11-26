package com.xiaozhanke.questforge.model.mapper;

import com.xiaozhanke.questforge.model.entity.PaperImportJob;
import com.xiaozhanke.questforge.model.vo.ImportJobVO;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 试卷导入任务对象映射器
 *
 * @author xiaozhanke
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface ImportJobMapper {

    /**
     * 实体转视图对象
     *
     * @param entity 导入任务实体
     * @return 视图对象
     */
    ImportJobVO entityToVo(PaperImportJob entity);

}
