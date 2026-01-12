package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;

import java.util.Collection;
import java.util.List;

/**
 * 试题持久层接口
 *
 * @author xiaozhanke
 */
public interface PaperQuestionRepository extends BaseRepository<PaperQuestion, Long> {
    /**
     * 根据试卷 ID 集合查询所有关联的试题
     *
     * @param fromPaperIds 试卷 ID 集合
     * @return 试题列表
     */
    List<PaperQuestion> findAllByPaperIdIn(Collection<Long> fromPaperIds);

    /**
     * 根据试卷 ID 查询关联的试题，按排序字段升序排列
     *
     * @param paperId 试卷 ID
     * @return 试题列表
     */
    List<PaperQuestion> findByPaperIdOrderBySortOrderAsc(Long paperId);

    /**
     * 根据试卷 ID 删除所有关联的试题
     *
     * @param paperId 试卷 ID
     */
    void deleteByPaperId(Long paperId);

    /**
     * 根据试卷 ID 集合批量删除所有关联的试题
     *
     * @param paperIds 试卷 ID 集合
     */
    void deleteByPaperIdIn(Collection<Long> paperIds);

}
