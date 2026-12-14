package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.QuestionGroup;

/**
 * 情境题组持久层接口
 *
 * @author xiaozhanke
 */
public interface QuestionGroupRepository extends BaseRepository<QuestionGroup, Long> {

    /**
     * 统计指定用户创建的情境题组总数
     *
     * @param createUser 创建人用户名
     * @return 情境题组数量
     */
    long countByCreateUser(String createUser);

}
