package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.QuestionDTO;
import com.xiaozhanke.questforge.model.entity.Question;
import com.xiaozhanke.questforge.model.mapper.QuestionMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.QuestionVO;
import com.xiaozhanke.questforge.repository.QuestionRepository;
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
public class QuestionService {

    private final QuestionRepository questionRepository;
    private final QuestionMapper questionMapper;

    /**
     * 创建试题
     *
     * @param dto 创建参数
     * @return 试题信息
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionVO createQuestion(QuestionDTO dto) {
        Question question = questionMapper.dtoToEntity(dto);
        Question saved = questionRepository.save(question);
        return questionMapper.entityToVo(saved);
    }

    /**
     * 分页查询试题列表
     *
     * @param dto      查询参数
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<QuestionVO> queryPage(QuestionDTO dto, Pageable pageable) {
        Specification<Question> specification = buildSpecification(dto);
        Page<Question> page = questionRepository.findAll(specification, pageable);
        List<QuestionVO> questionList = questionMapper.entityListToVoList(page.getContent());
        return new PageResult<>(questionList, pageable, page.getTotalElements());
    }

    /**
     * 查询试题
     *
     * @param id 试题 ID
     * @return 试题信息
     */
    @Transactional(readOnly = true)
    public QuestionVO queryQuestion(Long id) {
        Question question = getQuestion(id);
        return questionMapper.entityToVo(question);
    }

    /**
     * 更新试题
     *
     * @param id  试题 ID
     * @param dto 更新参数
     * @return 更新后的试题信息
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionVO updateQuestion(Long id, QuestionDTO dto) {
        Question question = getQuestion(id);
        questionMapper.replaceEntityFromDto(dto, question);
        Question updated = questionRepository.save(question);
        return questionMapper.entityToVo(updated);
    }

    /**
     * 删除试题
     *
     * @param id 试题 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteQuestion(Long id) {
        getQuestion(id);
        questionRepository.deleteById(id);
    }

    /**
     * 批量删除试题
     *
     * @param ids 试题 ID 列表
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteQuestions(List<Long> ids) {
        for (Long id : ids) {
            deleteQuestion(id);
        }
    }

    /**
     * 获取试题
     *
     * @param id 试题 ID
     * @return 试题
     */
    private Question getQuestion(Long id) {
        return questionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("试题不存在"));
    }

    /**
     * 构建复杂查询参数
     *
     * @param params 查询参数
     * @return 复杂查询参数
     */
    private Specification<Question> buildSpecification(QuestionDTO params) {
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
