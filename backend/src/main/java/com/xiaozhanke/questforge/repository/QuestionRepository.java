package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.Question;

import java.util.Collection;
import java.util.List;

/**
 * 题库母题持久层接口
 *
 * @author xiaozhanke
 */
public interface QuestionRepository extends BaseRepository<Question, Long> {

    /**
     * 按题组 ID 查询有序子题列表
     *
     * @param groupId 题组 ID
     * @return 子题列表
     */
    List<Question> findByGroupIdOrderBySubOrderAsc(Long groupId);

    /**
     * 批量按题组 ID 查询有序子题列表
     *
     * @param groupIds 题组 ID 集合
     * @return 子题列表
     */
    List<Question> findByGroupIdInOrderBySubOrderAsc(Collection<Long> groupIds);

}
