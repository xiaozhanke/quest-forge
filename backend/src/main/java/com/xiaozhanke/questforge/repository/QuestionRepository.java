package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.Question;

import java.time.LocalDateTime;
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

    /**
     * 统计指定用户创建的母题总数
     *
     * @param createUser 创建人用户名
     * @return 母题数量
     */
    long countByCreateUser(String createUser);

    /**
     * 统计指定时间之后全员新增的母题数
     *
     * @param since 起始时间
     * @return 新增母题数
     */
    long countByCreateTimeAfter(LocalDateTime since);

    /**
     * 统计指定时间之后指定用户新增的母题数
     *
     * @param createUser 创建人用户名
     * @param since      起始时间
     * @return 新增母题数
     */
    long countByCreateUserAndCreateTimeAfter(String createUser, LocalDateTime since);

}
