package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.Question;

import java.util.Collection;
import java.util.List;

/**
 * 试题持久层接口
 *
 * @author xiaozhanke
 */
public interface QuestionRepository extends BaseRepository<Question, Long> {
    /**
     * 根据试卷 ID 列表查询所有关联的试题
     *
     * @param fromPaperIds 试卷 ID 列表
     * @return 试题列表
     */
    List<Question> findAllByPaperIdIn(Collection<Long> fromPaperIds);

    /**
     * 根据试卷 ID 查询关联的试题
     *
     * @param fromPaperId 试卷 ID
     * @return 试题列表
     */
    List<Question> findAllByPaperId(Long fromPaperId);

    /**
     * 根据试卷 ID 删除所有关联的试题
     *
     * @param paperId 试卷 ID
     */
    void deleteByPaperId(Long paperId);
}
