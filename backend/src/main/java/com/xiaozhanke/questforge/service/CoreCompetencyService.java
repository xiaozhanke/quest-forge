package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.entity.CoreCompetencyDict;
import com.xiaozhanke.questforge.model.vo.CoreCompetencyVO;
import com.xiaozhanke.questforge.repository.CoreCompetencyDictRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 学科核心素养字典服务
 *
 * @author xiaozhanke
 */
@Service
@RequiredArgsConstructor
public class CoreCompetencyService {

    private final CoreCompetencyDictRepository coreCompetencyDictRepository;

    /**
     * 查询学科核心素养字典列表
     *
     * @param subject 可选学科筛选
     * @return 核心素养字典列表
     */
    @Transactional(readOnly = true)
    public List<CoreCompetencyVO> list(Subject subject) {
        List<CoreCompetencyDict> entities = subject != null
                ? coreCompetencyDictRepository.findBySubjectOrderBySortOrderAsc(subject)
                : coreCompetencyDictRepository.findAllByOrderBySubjectAscSortOrderAsc();
        return entities.stream().map(this::toVo).toList();
    }

    private CoreCompetencyVO toVo(CoreCompetencyDict entity) {
        CoreCompetencyVO vo = new CoreCompetencyVO();
        vo.setId(entity.getId());
        vo.setCreateUser(entity.getCreateUser());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateUser(entity.getUpdateUser());
        vo.setUpdateTime(entity.getUpdateTime());
        vo.setSubject(entity.getSubject());
        vo.setCode(entity.getCode());
        vo.setName(entity.getName());
        vo.setDescription(entity.getDescription());
        vo.setSortOrder(entity.getSortOrder());
        return vo;
    }

}
