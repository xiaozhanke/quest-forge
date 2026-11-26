package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.CoreCompetencyDict;

import java.util.List;

/**
 * 学科核心素养字典持久层接口
 *
 * @author xiaozhanke
 */
public interface CoreCompetencyDictRepository extends BaseRepository<CoreCompetencyDict, Long> {

    /**
     * 按学科查询核心素养字典列表
     *
     * @param subject 学科
     * @return 素养字典列表
     */
    List<CoreCompetencyDict> findBySubjectOrderBySortOrderAsc(Subject subject);

    /**
     * 查询全部核心素养字典并按学科与排序号升序排列
     *
     * @return 素养字典列表
     */
    List<CoreCompetencyDict> findAllByOrderBySubjectAscSortOrderAsc();

}
