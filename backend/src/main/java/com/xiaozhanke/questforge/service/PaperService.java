package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.PaperSourceType;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;
import com.xiaozhanke.questforge.model.entity.PaperSection;
import com.xiaozhanke.questforge.model.entity.Question;
import com.xiaozhanke.questforge.model.mapper.PaperMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


/**
 * 试卷服务类
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaperService {

    private final PaperRepository paperRepository;
    private final QuestionRepository questionRepository;
    private final PaperQuestionRepository paperQuestionRepository;
    private final PaperSectionRepository paperSectionRepository;
    private final PaperMapper paperMapper;
    private final FileStorageService fileStorageService;
    private final AuthenticationHelper authenticationHelper;

    /**
     * 上传试卷
     *
     * @param file 试卷文件
     * @return 试卷信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO uploadPaper(MultipartFile file) {
        Long fileId = fileStorageService.storeFile(file);

        String title = StringUtils.cleanPath(file.getOriginalFilename() != null ?
                file.getOriginalFilename() : "未命名试卷");
        Paper paper = new Paper();
        paper.setTitle(title);
        paper.setFileId(fileId);
        paper.setSourceType(PaperSourceType.UPLOAD);
        Paper saved = paperRepository.save(paper);
        return paperMapper.entityToVo(saved);
    }

    /**
     * 分页查询试卷列表
     *
     * @param dto      查询参数
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<PaperVO> queryPage(PaperDTO dto, Pageable pageable) {
        Specification<Paper> specification = buildSpecification(dto);
        Page<Paper> page = paperRepository.findAll(specification, pageable);
        List<PaperVO> paperList = paperMapper.entityListToVoList(page.getContent());

        if (!paperList.isEmpty()) {
            List<Long> paperIds = paperList.stream().map(PaperVO::getId).toList();
            // 查询所有相关的题目关联 (从 PaperQuestion 表查)
            List<PaperQuestion> paperQuestions = paperQuestionRepository.findAllByPaperIdIn(paperIds);
            // 按试卷 ID 分组
            Map<Long, List<Long>> paperQuestionMap = paperQuestions.stream()
                    .collect(Collectors.groupingBy(
                            PaperQuestion::getPaperId,
                            Collectors.mapping(PaperQuestion::getQuestionId, Collectors.toList())
                    ));

            // 填充数据
            for (PaperVO vo : paperList) {
                vo.setQuestionIds(paperQuestionMap.getOrDefault(vo.getId(), new ArrayList<>()));
            }
        }

        return new PageResult<>(paperList, pageable, page.getTotalElements());
    }

    /**
     * 查询试卷
     *
     * @param id 试卷 ID
     * @return 试卷信息
     */
    @Transactional(readOnly = true)
    public PaperVO queryPaper(Long id) {
        Paper paper = getPaper(id);
        PaperVO vo = paperMapper.entityToVo(paper);

        List<PaperQuestion> paperQuestions = paperQuestionRepository.findByPaperIdOrderBySortOrderAsc(id);
        List<Long> questionIds = paperQuestions.stream().map(PaperQuestion::getQuestionId).toList();
        vo.setQuestionIds(questionIds);

        return vo;
    }

    /**
     * 更新试卷
     *
     * @param id  试卷 ID
     * @param dto 更新参数
     * @return 更新后的试卷信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO updatePaper(Long id, PaperDTO dto) {
        Paper paper = getPaper(id);
        paperMapper.replaceEntityFromDto(dto, paper);
        Paper updated = paperRepository.save(paper);
        return paperMapper.entityToVo(updated);
    }

    /**
     * 删除试卷
     */
    @Transactional(rollbackFor = Exception.class)
    public void deletePaper(Long id) {
        getPaper(id);
        paperRepository.deleteById(id);
    }

    /**
     * 批量删除试卷
     */
    @Transactional(rollbackFor = Exception.class)
    public void deletePapers(List<Long> idList) {
        for (Long id : idList) {
            deletePaper(id);
        }
    }

    /**
     * 获取试卷
     *
     * @param id 试卷 ID
     * @return 试卷
     */
    private Paper getPaper(Long id) {
        return paperRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("试卷不存在"));
    }

    /**
     * 构建复杂查询参数
     *
     * @param params 查询参数
     * @return 复杂查询参数
     */
    private Specification<Paper> buildSpecification(PaperDTO params) {
        return (root, query, criteriaBuilder) -> {
            List<Predicate> predicateList = new ArrayList<>();

            if (StringUtils.hasText(params.getTitle())) {
                predicateList.add(criteriaBuilder.like(root.get("title"), "%" + params.getTitle() + "%"));
            }

            if (params.getSubject() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("subject"), params.getSubject()));
            }

            if (params.getGrade() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("grade"), params.getGrade()));
            }

            if (StringUtils.hasText(params.getYear())) {
                predicateList.add(criteriaBuilder.equal(root.get("year"), params.getYear()));
            }

            if (params.getSemester() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("semester"), params.getSemester()));
            }

            if (StringUtils.hasText(params.getRegion())) {
                predicateList.add(criteriaBuilder.equal(root.get("region"), params.getRegion()));
            }

            if (params.getPaperType() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("paperType"), params.getPaperType()));
            }

            if (params.getSourceType() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("sourceType"), params.getSourceType()));
            }

            return criteriaBuilder.and(predicateList.toArray(new Predicate[0]));
        };
    }

}
