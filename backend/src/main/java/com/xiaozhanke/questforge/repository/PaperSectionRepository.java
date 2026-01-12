package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PaperSection;

import java.util.Collection;
import java.util.List;

/**
 * 试卷章节持久层接口
 *
 * @author xiaozhanke
 */
public interface PaperSectionRepository extends BaseRepository<PaperSection, Long> {

    /**
     * 根据试卷 ID 查询所有关联的试卷章节
     *
     * @param paperId 试卷 ID
     * @return 试卷章节列表
     */
    List<PaperSection> findByPaperIdOrderBySortOrderAsc(Long paperId);

    /**
     * 根据试卷 ID 删除所有关联的试卷章节
     *
     * @param paperId 试卷 ID
     */
    void deleteByPaperId(Long paperId);

    /**
     * 根据试卷 ID 集合批量删除所有关联的试卷章节
     *
     * @param paperIds 试卷 ID 集合
     */
    void deleteByPaperIdIn(Collection<Long> paperIds);
}
