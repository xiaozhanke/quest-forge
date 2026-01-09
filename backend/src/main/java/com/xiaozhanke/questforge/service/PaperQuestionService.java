package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.PaperQuestionDTO;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;
import com.xiaozhanke.questforge.model.mapper.PaperQuestionMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PaperQuestionVO;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 试题服务类
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaperQuestionService {

    private final PaperQuestionRepository paperQuestionRepository;
    private final PaperQuestionMapper paperQuestionMapper;

    /**
     * 创建试题
     *
     * @param dto 创建参数
     * @return 试题信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperQuestionVO createQuestion(PaperQuestionDTO dto) {
        PaperQuestion question = paperQuestionMapper.dtoToEntity(dto);
        PaperQuestion saved = paperQuestionRepository.save(question);
        return paperQuestionMapper.entityToVo(saved);
    }

    /**
     * 分页查询试题列表
     *
     * @param dto      查询参数
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<PaperQuestionVO> queryPage(PaperQuestionDTO dto, Pageable pageable) {
        Specification<PaperQuestion> specification = buildSpecification(dto);
        Page<PaperQuestion> page = paperQuestionRepository.findAll(specification, pageable);
        List<PaperQuestionVO> questions = paperQuestionMapper.entityListToVoList(page.getContent());
        return new PageResult<>(questions, pageable, page.getTotalElements());
    }

    /**
     * 查询试题
     *
     * @param id 试题 ID
     * @return 试题信息
     */
    @Transactional(readOnly = true)
    public PaperQuestionVO queryQuestion(Long id) {
        PaperQuestion question = getQuestion(id);
        return paperQuestionMapper.entityToVo(question);
    }

    /**
     * 更新试题
     *
     * @param id  试题 ID
     * @param dto 更新参数
     * @return 更新后的试题信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperQuestionVO updateQuestion(Long id, PaperQuestionDTO dto) {
        PaperQuestion question = getQuestion(id);
        paperQuestionMapper.replaceEntityFromDto(dto, question);
        PaperQuestion updated = paperQuestionRepository.save(question);
        return paperQuestionMapper.entityToVo(updated);
    }

    /**
     * 删除试题
     *
     * @param id 试题 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteQuestion(Long id) {
        paperQuestionRepository.deleteById(id);
    }

    /**
     * 批量删除试题
     *
     * @param ids 试题 ID 列表
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteQuestions(List<Long> ids) {
        paperQuestionRepository.deleteAllById(ids);
    }

    /**
     * 获取试题
     *
     * @param id 试题 ID
     * @return 试题
     */
    private PaperQuestion getQuestion(Long id) {
        return paperQuestionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("试题不存在"));
    }

    /**
     * 构建复杂查询参数
     *
     * @param params 查询参数
     * @return 复杂查询参数
     */
    private Specification<PaperQuestion> buildSpecification(PaperQuestionDTO params) {
        return (root, query, criteriaBuilder) -> {
            List<Predicate> predicateList = new ArrayList<>();

            if (params.getSubject() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("subject"), params.getSubject()));
            }

            if (params.getGrade() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("grade"), params.getGrade()));
            }

            if (params.getQuestionType() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("questionType"), params.getQuestionType()));
            }

            if (params.getDifficultyLevel() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("difficultyLevel"), params.getDifficultyLevel()));
            }

            if (params.getCognitiveLevel() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("cognitiveLevel"), params.getCognitiveLevel()));
            }

            if (params.getThinkingLevel() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("thinkingLevel"), params.getThinkingLevel()));
            }

            if (params.getStatus() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("status"), params.getStatus()));
            }

            if (StringUtils.hasText(params.getStem())) {
                predicateList.add(criteriaBuilder.like(root.get("stem"), "%" + params.getStem() + "%"));
            }

            return criteriaBuilder.and(predicateList.toArray(new Predicate[0]));
        };
    }

}
