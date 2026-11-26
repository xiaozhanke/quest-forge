package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.ExamSpec;
import com.xiaozhanke.questforge.constant.enums.PaperSourceType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;
import com.xiaozhanke.questforge.model.mapper.PaperMapper;
import com.xiaozhanke.questforge.model.mapper.PaperQuestionMapper;
import com.xiaozhanke.questforge.model.mapper.PaperSectionMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PaperQuestionVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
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
 * <p>负责试卷的基础创建、查询、更新、删除与文件记录绑定；AI 解析由导入任务状态机承担。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaperService {

    private final PaperRepository paperRepository;
    private final PaperQuestionRepository paperQuestionRepository;
    private final PaperSectionRepository paperSectionRepository;
    private final PaperMapper paperMapper;
    private final PaperQuestionMapper paperQuestionMapper;
    private final PaperSectionMapper paperSectionMapper;
    private final FileStorageService fileStorageService;

    /**
     * 手动创建试卷
     *
     * @param dto 创建参数
     * @return 试卷信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO createPaper(PaperDTO dto) {
        Paper paper = paperMapper.dtoToEntity(dto);
        if (paper.getExamSpec() == null) {
            paper.setExamSpec(ExamSpec.CUSTOM);
        }
        if (paper.getStatus() == null) {
            paper.setStatus(ReviewStatus.DRAFT);
        }
        Paper saved = paperRepository.save(paper);
        log.info("创建试卷成功: [paperId={}, title={}]", saved.getId(), saved.getTitle());
        return paperMapper.entityToVo(saved);
    }

    /**
     * 上传原卷文件并生成试卷基础记录（不再直接触发旧本地路径 AI 回调）
     *
     * @param file 试卷文件
     * @return 试卷信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO uploadPaper(MultipartFile file) {
        String originalFilename = file.getOriginalFilename();
        log.info("接收试卷文件上传请求: [filename={}]", originalFilename);
        Long fileId = fileStorageService.storeFile(file);

        String title = StringUtils.cleanPath(
                StringUtils.hasText(originalFilename) ? originalFilename : "未命名试卷"
        );

        Paper paper = new Paper();
        paper.setTitle(title);
        paper.setFileId(fileId);
        paper.setSourceType(PaperSourceType.UPLOAD);
        paper.setExamSpec(ExamSpec.CUSTOM);
        paper.setStatus(ReviewStatus.DRAFT);
        Paper saved = paperRepository.save(paper);

        log.info("试卷记录创建成功: [paperId={}, fileId={}]", saved.getId(), fileId);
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
            List<PaperQuestion> questions = paperQuestionRepository.findAllByPaperIdIn(paperIds);
            Map<Long, Long> questionCountMap = questions.stream()
                    .collect(Collectors.groupingBy(
                            PaperQuestion::getPaperId,
                            Collectors.counting()
                    ));

            for (PaperVO vo : paperList) {
                vo.setQuestionCount(questionCountMap.getOrDefault(vo.getId(), 0L).intValue());
            }
        }

        return new PageResult<>(paperList, pageable, page.getTotalElements());
    }

    /**
     * 查询试卷详情
     *
     * @param id 试卷 ID
     * @return 试卷信息
     */
    @Transactional(readOnly = true)
    public PaperVO queryPaper(Long id) {
        Paper paper = getPaper(id);
        PaperVO vo = paperMapper.entityToVo(paper);

        List<PaperSectionVO> sections =
                paperSectionMapper.entityListToVoList(paperSectionRepository.findByPaperIdOrderBySortOrderAsc(id));

        List<PaperQuestionVO> questions =
                paperQuestionMapper.entityListToVoList(paperQuestionRepository.findByPaperIdOrderBySortOrderAsc(id));

        vo.setQuestionCount(questions.size());
        vo.setSections(sections);
        vo.setQuestions(questions);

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
        if (paper.getExamSpec() == null) {
            paper.setExamSpec(ExamSpec.CUSTOM);
        }
        if (paper.getStatus() == null) {
            paper.setStatus(ReviewStatus.DRAFT);
        }
        Paper updated = paperRepository.save(paper);

        // 同步更新关联旧试题表的冗余字段
        paperQuestionRepository.updateRedundantFieldsByPaperId(
                id,
                updated.getTitle(),
                updated.getYear(),
                updated.getRegion(),
                updated.getPaperType(),
                updated.getSubject(),
                updated.getGrade()
        );

        log.info("试卷信息更新成功: [paperId={}, title={}]", id, updated.getTitle());
        return paperMapper.entityToVo(updated);
    }

    /**
     * 删除试卷
     */
    @Transactional(rollbackFor = Exception.class)
    public void deletePaper(Long id) {
        paperQuestionRepository.deleteByPaperId(id);
        paperSectionRepository.deleteByPaperId(id);
        paperRepository.deleteById(id);
        log.info("删除试卷成功: [paperId={}]", id);
    }

    /**
     * 批量删除试卷
     */
    @Transactional(rollbackFor = Exception.class)
    public void deletePapers(List<Long> ids) {
        paperQuestionRepository.deleteByPaperIdIn(ids);
        paperSectionRepository.deleteByPaperIdIn(ids);
        paperRepository.deleteAllById(ids);
        log.info("批量删除试卷成功: [count={}, ids={}]", ids.size(), ids);
    }

    private Paper getPaper(Long id) {
        return paperRepository.findById(id)
                .orElseThrow(() -> {
                    log.warn("查询试卷失败，ID 不存在: [paperId={}]", id);
                    return new ResourceNotFoundException("试卷不存在或已被删除");
                });
    }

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
            if (params.getExamSpec() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("examSpec"), params.getExamSpec()));
            }
            if (params.getStatus() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("status"), params.getStatus()));
            }

            return criteriaBuilder.and(predicateList.toArray(new Predicate[0]));
        };
    }

}
