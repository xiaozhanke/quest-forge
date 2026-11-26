package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.constant.enums.ModuleType;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.KnowledgePoint;

import java.util.List;

/**
 * 知识点树持久层接口
 *
 * @author xiaozhanke
 */
public interface KnowledgePointRepository extends BaseRepository<KnowledgePoint, Long> {

    /**
     * 按学科查询知识点列表
     *
     * @param subject 学科
     * @return 知识点列表
     */
    List<KnowledgePoint> findBySubjectOrderByLevelAscSortOrderAsc(Subject subject);

    /**
     * 按学科与课程模块查询知识点列表
     *
     * @param subject    学科
     * @param moduleType 模块类型
     * @return 知识点列表
     */
    List<KnowledgePoint> findBySubjectAndModuleTypeOrderByLevelAscSortOrderAsc(Subject subject, ModuleType moduleType);

    /**
     * 查询全部知识点并按层级与排序升序排列
     *
     * @return 知识点列表
     */
    List<KnowledgePoint> findAllByOrderBySubjectAscLevelAscSortOrderAsc();

    /**
     * 查询指定父节点下的直接子知识点
     *
     * @param parentId 父节点 ID
     * @return 子知识点列表
     */
    List<KnowledgePoint> findByParentIdOrderBySortOrderAsc(Long parentId);

}
