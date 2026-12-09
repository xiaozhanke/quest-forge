package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.PaperItem;

import java.util.Collection;
import java.util.List;

/**
 * 试卷编排关联持久层接口
 *
 * @author xiaozhanke
 */
public interface PaperItemRepository extends BaseRepository<PaperItem, Long> {

    /**
     * 按试卷 ID 查询有序编排项列表
     *
     * @param paperId 试卷 ID
     * @return 编排项列表
     */
    List<PaperItem> findByPaperIdOrderBySortOrderAsc(Long paperId);

    /**
     * 按试卷 ID 集合查询编排项
     *
     * @param paperIds 试卷 ID 集合
     * @return 编排项列表
     */
    List<PaperItem> findByPaperIdIn(Collection<Long> paperIds);

    /**
     * 查询仍在其他活跃试卷中被引用的独立母题编排项
     *
     * @param questionIds      候选独立母题 ID 集合
     * @param excludedPaperIds 排除的试卷 ID 集合
     * @return 其他试卷中的引用记录
     */
    List<PaperItem> findByQuestionIdInAndPaperIdNotIn(Collection<Long> questionIds, Collection<Long> excludedPaperIds);

    /**
     * 查询仍在其他活跃试卷中被引用的情境题组编排项
     *
     * @param groupIds         候选情境题组 ID 集合
     * @param excludedPaperIds 排除的试卷 ID 集合
     * @return 其他试卷中的引用记录
     */
    List<PaperItem> findByGroupIdInAndPaperIdNotIn(Collection<Long> groupIds, Collection<Long> excludedPaperIds);

    /**
     * 删除指定试卷下的所有编排项
     *
     * @param paperId 试卷 ID
     */
    void deleteByPaperId(Long paperId);

    /**
     * 批量删除多个试卷下的所有编排项
     *
     * @param paperIds 试卷 ID 集合
     */
    void deleteByPaperIdIn(Collection<Long> paperIds);

}
