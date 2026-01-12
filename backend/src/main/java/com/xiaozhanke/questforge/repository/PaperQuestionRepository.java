package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * 批量更新关联试题的冗余字段
     *
     * @param paperId     试卷 ID
     * @param paperTitle  试卷标题
     * @param paperYear   试卷年份
     * @param paperRegion 试卷地区
     * @param paperType   试卷类型
     * @param subject     学科
     * @param grade       年级
     */
    @Modifying
    @Query("UPDATE PaperQuestion q SET " +
            "q.paperTitle = :paperTitle, " +
            "q.paperYear = :paperYear, " +
            "q.paperRegion = :paperRegion, " +
            "q.paperType = :paperType, " +
            "q.subject = :subject, " +
            "q.grade = :grade " +
            "WHERE q.paperId = :paperId")
    void updateRedundantFieldsByPaperId(
            @Param("paperId") Long paperId,
            @Param("paperTitle") String paperTitle,
            @Param("paperYear") String paperYear,
            @Param("paperRegion") String paperRegion,
            @Param("paperType") PaperType paperType,
            @Param("subject") Subject subject,
            @Param("grade") Grade grade
    );

}
