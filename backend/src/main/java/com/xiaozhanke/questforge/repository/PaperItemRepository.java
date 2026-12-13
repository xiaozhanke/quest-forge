package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.PaperItem;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
     * 查询引用指定母题或所属情境题组的其他试卷 ID 列表（去重）
     *
     * @param questionId     母题 ID
     * @param groupId        所属情境题组 ID（独立题时可为 null）
     * @param excludePaperId 需排除的当前试卷 ID（可为 null）
     * @return 关联试卷 ID 列表
     */
    @Query("SELECT DISTINCT pi.paperId FROM PaperItem pi "
            + "WHERE (pi.questionId = :questionId OR (:groupId IS NOT NULL AND pi.groupId = :groupId)) "
            + "AND (:excludePaperId IS NULL OR pi.paperId <> :excludePaperId)")
    List<Long> findDistinctPaperIdsByQuestionOrGroup(
            @Param("questionId") Long questionId,
            @Param("groupId") Long groupId,
            @Param("excludePaperId") Long excludePaperId);

    /**
     * 查询引用指定情境题组的其他试卷 ID 列表（去重）
     *
     * @param groupId        情境题组 ID
     * @param excludePaperId 需排除的当前试卷 ID（可为 null）
     * @return 关联试卷 ID 列表
     */
    @Query("SELECT DISTINCT pi.paperId FROM PaperItem pi "
            + "WHERE pi.groupId = :groupId "
            + "AND (:excludePaperId IS NULL OR pi.paperId <> :excludePaperId)")
    List<Long> findDistinctPaperIdsByGroup(
            @Param("groupId") Long groupId,
            @Param("excludePaperId") Long excludePaperId);

    /**
     * 查询通过题组子问按卷替换（replacementQuestionId）引用了指定母题的其他试卷 ID 列表
     *
     * @param questionIdStr  母题 ID 字符串
     * @param excludePaperId 需排除的当前试卷 ID（可为 null）
     * @return 关联试卷 ID 列表
     */
    @Query("SELECT DISTINCT pi.paperId FROM PaperItem pi "
            + "WHERE pi.subItemOverrides IS NOT NULL "
            + "AND (pi.subItemOverrides LIKE CONCAT('%\"replacementQuestionId\":\"', :questionIdStr, '\"%') "
            + "OR pi.subItemOverrides LIKE CONCAT('%\"replacementQuestionId\":', :questionIdStr, ',%') "
            + "OR pi.subItemOverrides LIKE CONCAT('%\"replacementQuestionId\":', :questionIdStr, '}%')) "
            + "AND (:excludePaperId IS NULL OR pi.paperId <> :excludePaperId)")
    List<Long> findDistinctPaperIdsByReplacementQuestion(
            @Param("questionIdStr") String questionIdStr,
            @Param("excludePaperId") Long excludePaperId);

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
