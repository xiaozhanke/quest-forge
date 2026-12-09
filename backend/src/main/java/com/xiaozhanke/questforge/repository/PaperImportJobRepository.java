package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.PaperImportJob;

import java.util.Collection;
import java.util.List;

/**
 * 试卷导入任务持久层接口
 *
 * @author xiaozhanke
 */
public interface PaperImportJobRepository extends BaseRepository<PaperImportJob, Long> {

    /**
     * 查询已关联指定试卷 ID 集合的导入任务记录
     *
     * @param paperIds 试卷 ID 集合
     * @return 关联的导入任务列表
     */
    List<PaperImportJob> findByGeneratedPaperIdIn(Collection<Long> paperIds);

}
