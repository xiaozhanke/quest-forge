package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.ModuleType;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.KnowledgePointDTO;
import com.xiaozhanke.questforge.model.entity.KnowledgePoint;
import com.xiaozhanke.questforge.model.vo.KnowledgePointTreeVO;
import com.xiaozhanke.questforge.repository.KnowledgePointRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识点树形管理服务
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgePointService {

    private final KnowledgePointRepository knowledgePointRepository;

    /**
     * 获取知识点树形结构
     *
     * @param subject    可选学科筛选
     * @param moduleType 可选课程模块筛选
     * @return 树形节点列表
     */
    @Transactional(readOnly = true)
    public List<KnowledgePointTreeVO> getTree(Subject subject, ModuleType moduleType) {
        List<KnowledgePoint> allNodes;
        if (subject != null && moduleType != null) {
            allNodes = knowledgePointRepository.findBySubjectAndModuleTypeOrderByLevelAscSortOrderAsc(subject, moduleType);
        } else if (subject != null) {
            allNodes = knowledgePointRepository.findBySubjectOrderByLevelAscSortOrderAsc(subject);
        } else {
            allNodes = knowledgePointRepository.findAllByOrderBySubjectAscLevelAscSortOrderAsc();
        }

        Map<Long, KnowledgePointTreeVO> nodeMap = new LinkedHashMap<>();
        for (KnowledgePoint kp : allNodes) {
            nodeMap.put(kp.getId(), toTreeVo(kp));
        }

        List<KnowledgePointTreeVO> roots = new ArrayList<>();
        for (KnowledgePointTreeVO node : nodeMap.values()) {
            Long parentId = node.getParentId();
            if (parentId != null && nodeMap.containsKey(parentId)) {
                nodeMap.get(parentId).getChildren().add(node);
            } else {
                roots.add(node);
            }
        }
        return roots;
    }

    /**
     * 创建知识点节点
     *
     * @param dto 知识点参数
     * @return 节点视图
     */
    @Transactional(rollbackFor = Exception.class)
    public KnowledgePointTreeVO createKnowledgePoint(KnowledgePointDTO dto) {
        KnowledgePoint entity = new KnowledgePoint();
        applyFields(entity, dto);
        if (dto.getParentId() != null && entity.getLevel() == null) {
            KnowledgePoint parent = findOrThrow(dto.getParentId());
            entity.setLevel(parent.getLevel() + 1);
        } else if (entity.getLevel() == null) {
            entity.setLevel(1);
        }
        KnowledgePoint saved = knowledgePointRepository.save(entity);
        log.info("创建知识点成功: [id={}, name={}, subject={}]", saved.getId(), saved.getName(), saved.getSubject());
        return toTreeVo(saved);
    }

    /**
     * 更新知识点节点
     *
     * @param id  节点 ID
     * @param dto 知识点参数
     * @return 更新后的节点视图
     */
    @Transactional(rollbackFor = Exception.class)
    public KnowledgePointTreeVO updateKnowledgePoint(Long id, KnowledgePointDTO dto) {
        KnowledgePoint entity = findOrThrow(id);
        if (id.equals(dto.getParentId())) {
            throw new InvalidOperationException("不能将节点自身设为父节点");
        }
        applyFields(entity, dto);
        KnowledgePoint saved = knowledgePointRepository.save(entity);
        log.info("更新知识点成功: [id={}, name={}]", saved.getId(), saved.getName());
        return toTreeVo(saved);
    }

    /**
     * 软删除知识点节点
     *
     * @param id 节点 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteKnowledgePoint(Long id) {
        KnowledgePoint entity = findOrThrow(id);
        List<KnowledgePoint> children = knowledgePointRepository.findByParentIdOrderBySortOrderAsc(id);
        if (!children.isEmpty()) {
            throw new InvalidOperationException("请先删除该知识点下的子知识点");
        }
        knowledgePointRepository.delete(entity);
        log.info("软删除知识点成功: [id={}]", id);
    }

    private KnowledgePoint findOrThrow(Long id) {
        return knowledgePointRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("知识点不存在或已被删除"));
    }

    private void applyFields(KnowledgePoint entity, KnowledgePointDTO dto) {
        entity.setName(dto.getName());
        entity.setParentId(dto.getParentId());
        entity.setSubject(dto.getSubject());
        entity.setCognitiveLevel(dto.getCognitiveLevel());
        entity.setDescription(dto.getDescription());
        if (dto.getLevel() != null) {
            entity.setLevel(dto.getLevel());
        }
        entity.setSortOrder(dto.getSortOrder() != null ? dto.getSortOrder() : 0);
        entity.setModuleType(dto.getModuleType());
        entity.setCurriculumStandard(dto.getCurriculumStandard());
    }

    private KnowledgePointTreeVO toTreeVo(KnowledgePoint kp) {
        KnowledgePointTreeVO vo = new KnowledgePointTreeVO();
        vo.setId(kp.getId());
        vo.setCreateUser(kp.getCreateUser());
        vo.setCreateTime(kp.getCreateTime());
        vo.setUpdateUser(kp.getUpdateUser());
        vo.setUpdateTime(kp.getUpdateTime());
        vo.setName(kp.getName());
        vo.setParentId(kp.getParentId());
        vo.setSubject(kp.getSubject());
        vo.setCognitiveLevel(kp.getCognitiveLevel());
        vo.setDescription(kp.getDescription());
        vo.setLevel(kp.getLevel());
        vo.setSortOrder(kp.getSortOrder());
        vo.setModuleType(kp.getModuleType());
        vo.setCurriculumStandard(kp.getCurriculumStandard());
        return vo;
    }

}
