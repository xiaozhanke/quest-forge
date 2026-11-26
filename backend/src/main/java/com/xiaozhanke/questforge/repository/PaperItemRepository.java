package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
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
