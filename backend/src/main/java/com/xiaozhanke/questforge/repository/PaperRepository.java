package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.model.entity.Paper;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/**
 * 试卷持久层接口
 *
 * @author xiaozhanke
 */
@Repository
public interface PaperRepository extends BaseRepository<Paper, Long> {

    /**
     * 统计指定用户创建的试卷总数
     *
     * @param createUser 创建人用户名
     * @return 试卷数量
     */
    long countByCreateUser(String createUser);

    /**
     * 统计全员指定来源类型的试卷数量
     *
     * @param sourceType 试卷来源类型
     * @return 试卷数量
     */
    long countBySourceType(PaperSourceType sourceType);

    /**
     * 统计指定用户指定来源类型的试卷数量
     *
     * @param createUser 创建人用户名
     * @param sourceType 试卷来源类型
     * @return 试卷数量
     */
    long countByCreateUserAndSourceType(String createUser, PaperSourceType sourceType);

    /**
     * 统计指定时间之后全员新增的试卷数量
     *
     * @param since 起始时间
     * @return 新增试卷数
     */
    long countByCreateTimeAfter(LocalDateTime since);

    /**
     * 统计指定时间之后指定用户新增的试卷数量
     *
     * @param createUser 创建人用户名
     * @param since      起始时间
     * @return 新增试卷数
     */
    long countByCreateUserAndCreateTimeAfter(String createUser, LocalDateTime since);

}
