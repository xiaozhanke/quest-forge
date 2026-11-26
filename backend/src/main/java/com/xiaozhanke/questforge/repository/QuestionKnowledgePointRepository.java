package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.QuestionKnowledgePoint;
import com.xiaozhanke.questforge.model.entity.QuestionKnowledgePointId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

/**
 * 试题知识点多对多关联持久层接口
 *
 * @author xiaozhanke
 */
public interface QuestionKnowledgePointRepository
        extends JpaRepository<QuestionKnowledgePoint, QuestionKnowledgePointId> {

    /**
     * 查询试题关联的所有知识点记录
     *
     * @param questionId 试题 ID
     * @return 关联列表
     */
    List<QuestionKnowledgePoint> findByIdQuestionId(Long questionId);

    /**
     * 批量查询试题关联的知识点记录
     *
     * @param questionIds 试题 ID 集合
     * @return 关联列表
     */
    List<QuestionKnowledgePoint> findByIdQuestionIdIn(Collection<Long> questionIds);

    /**
     * 删除试题的所有知识点关联
     *
     * @param questionId 试题 ID
     */
    void deleteByIdQuestionId(Long questionId);

}
