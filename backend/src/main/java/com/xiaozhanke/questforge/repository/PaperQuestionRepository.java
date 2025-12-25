package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;

import java.util.List;

/**
 * 试卷试题关联持久层接口
 *
 * @author xiaozhanke
 */
public interface PaperQuestionRepository extends BaseRepository<PaperQuestion, Long> {

    /**
     * 根据试卷 ID 查询关联列表，按排序字段升序排列
     *
     * @param paperId 试卷 ID
     * @return 关联列表
     */
    List<PaperQuestion> findByPaperIdOrderBySortOrderAsc(Long paperId);

    /**
     * 根据试卷 ID 列表查询关联列表
     *
     * @param paperIds 试卷 ID 列表
     * @return 关联列表
     */
    List<PaperQuestion> findAllByPaperIdIn(java.util.Collection<Long> paperIds);

    /**
     * 删除指定试卷的所有关联
     *
     * @param paperId 试卷 ID
     */
    void deleteByPaperId(Long paperId);
}
