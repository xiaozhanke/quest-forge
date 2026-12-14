package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.enums.ImportJobStatus;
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

    /**
     * 统计全员处于指定状态集合的导入任务数量
     *
     * @param statuses 状态集合
     * @return 任务数
     */
    long countByStatusIn(Collection<ImportJobStatus> statuses);

    /**
     * 统计指定用户处于指定状态集合的导入任务数量
     *
     * @param createUser 创建人用户名
     * @param statuses   状态集合
     * @return 任务数
     */
    long countByCreateUserAndStatusIn(String createUser, Collection<ImportJobStatus> statuses);

    /**
     * 统计全员处于指定状态的导入任务数量
     *
     * @param status 状态
     * @return 任务数
     */
    long countByStatus(ImportJobStatus status);

    /**
     * 统计指定用户处于指定状态的导入任务数量
     *
     * @param createUser 创建人用户名
     * @param status     状态
     * @return 任务数
     */
    long countByCreateUserAndStatus(String createUser, ImportJobStatus status);

    /**
     * 统计指定用户的导入任务总数
     *
     * @param createUser 创建人用户名
     * @return 任务总数
     */
    long countByCreateUser(String createUser);

}
