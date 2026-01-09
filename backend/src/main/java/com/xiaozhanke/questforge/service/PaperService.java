package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperSourceType;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.constant.enums.Semester;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.AiAnalysisResultDTO;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;
import com.xiaozhanke.questforge.model.entity.PaperSection;
import com.xiaozhanke.questforge.model.entity.Question;
import com.xiaozhanke.questforge.model.mapper.PaperMapper;
import com.xiaozhanke.questforge.model.mapper.PaperSectionMapper;
import com.xiaozhanke.questforge.model.mapper.QuestionMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.PaperStructureVO;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.model.vo.QuestionVO;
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

import java.nio.file.Path;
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
    private final QuestionMapper questionMapper;
    private final PaperSectionMapper paperSectionMapper;
    private final FileStorageService fileStorageService;
    private final AiClient aiClient;

    /**
     * 获取试卷完整结构
     *
     * @param id 试卷 ID
     * @return 试卷结构
     */
    @Transactional(readOnly = true)
    public PaperStructureVO getPaperStructure(Long id) {
        Paper paper = getPaper(id);
        PaperVO paperVO = paperMapper.entityToVo(paper);

        // Fetch sections
        List<PaperSection> sections = paperSectionRepository.findByPaperIdOrderBySortOrderAsc(id);
        List<PaperSectionVO> sectionVOs = paperSectionMapper.entityListToVoList(sections);

        // Fetch questions (associated with paper)
        // Use PaperQuestion to ensure correct order
        List<PaperQuestion> paperQuestions = paperQuestionRepository.findByPaperIdOrderBySortOrderAsc(id);
        List<Long> questionIds = paperQuestions.stream().map(PaperQuestion::getQuestionId).toList();

        List<Question> questions = questionRepository.findAllById(questionIds);
        Map<Long, Question> questionMap = questions.stream().collect(Collectors.toMap(Question::getId, q -> q));

        // 创建 PaperQuestion 映射，用于获取 score
        Map<Long, PaperQuestion> pqMap = paperQuestions.stream()
                .collect(Collectors.toMap(PaperQuestion::getQuestionId, pq -> pq));

        List<QuestionVO> questionVOs = questionIds.stream()
                .map(questionMap::get)
                .filter(java.util.Objects::nonNull)
                .map(q -> {
                    QuestionVO vo = questionMapper.entityToVo(q);
                    // 从 PaperQuestion 中获取 score
                    PaperQuestion pq = pqMap.get(q.getId());
                    if (pq != null && pq.getScore() != null) {
                        vo.setScore(pq.getScore());
                    }
                    return vo;
                })
                .toList();

        PaperStructureVO structure = new PaperStructureVO();
        structure.setPaper(paperVO);
        structure.setSections(sectionVOs);
        structure.setQuestions(questionVOs);

        return structure;
    }

    /**
     * 处理 AI 分析结果回调
     *
     * @param paperId 试卷ID
     * @param result  分析结果
     */
    @Transactional(rollbackFor = Exception.class)
    public void handleAiAnalysisResult(Long paperId, AiAnalysisResultDTO result) {
        log.info("Processing AI analysis result for paper {}", paperId);
        Paper paper = getPaper(paperId);

        // 1. 更新试卷元数据
        if (result.getMetadata() != null) {
            AiAnalysisResultDTO.AiPaperMetadataDTO meta = result.getMetadata();
            if (StringUtils.hasText(meta.getTitle())) paper.setTitle(meta.getTitle());
            if (StringUtils.hasText(meta.getYear())) paper.setYear(meta.getYear());
            if (StringUtils.hasText(meta.getRegion())) paper.setRegion(meta.getRegion());

            // 手动转换枚举: Subject
            if (StringUtils.hasText(meta.getSubject())) {
                try {
                    paper.setSubject(Subject.valueOf(meta.getSubject()));
                } catch (IllegalArgumentException e) {
                    log.warn("Invalid subject value from AI: {}", meta.getSubject());
                }
            }

            // 手动转换枚举: Grade
            if (StringUtils.hasText(meta.getGrade())) {
                try {
                    paper.setGrade(Grade.valueOf(meta.getGrade()));
                } catch (IllegalArgumentException e) {
                    log.warn("Invalid grade value from AI: {}", meta.getGrade());
                }
            }

            // 手动转换枚举: Semester
            if (StringUtils.hasText(meta.getSemester())) {
                try {
                    paper.setSemester(Semester.valueOf(meta.getSemester()));
                } catch (IllegalArgumentException e) {
                    log.warn("Invalid semester value from AI: {}", meta.getSemester());
                }
            }

            if (meta.getFullScore() != null) paper.setFullScore(meta.getFullScore());
            if (meta.getDuration() != null) paper.setDuration(meta.getDuration());
            paperRepository.save(paper);
        }

        // 2. 清理旧数据 (如果有)
        paperQuestionRepository.deleteByPaperId(paperId);
        paperSectionRepository.deleteByPaperId(paperId);

        // 3. 处理内容流
        if (result.getContentStream() != null) {
            int questionSortOrder = 1;
            int sectionSortOrder = 1;
            PaperSection currentSection = null;

            for (AiAnalysisResultDTO.AiContentItemDTO item : result.getContentStream()) {
                if ("SECTION".equalsIgnoreCase(item.getType())) {
                    // 创建新章节
                    PaperSection section = new PaperSection();
                    section.setPaperId(paperId);
                    section.setName(item.getName());
                    section.setMaterial(item.getMaterial());
                    section.setSortOrder(sectionSortOrder++);
                    // 暂时不处理 parentId (嵌套)，默认都是一级章节
                    PaperSection savedSection = paperSectionRepository.save(section);
                    currentSection = savedSection;

                } else if ("QUESTION".equalsIgnoreCase(item.getType())) {
                    // 处理题目
                    Question question = new Question();
                    // 填充题目字段
                    question.setSubject(paper.getSubject());
                    question.setGrade(paper.getGrade());
                    // 建立关联：使用 setPaper 而不是 setPaperId (因为 paperId 是 insertable=false)
                    question.setPaper(paper);
                    // 关联当前章节：使用 setSection 而不是 setSectionId
                    question.setSection(currentSection);

                    question.setQuestionNo(item.getQuestionNo()); // Set questionNo
                    question.setStem(item.getStem());
                    question.setOptions(item.getOptions());
                    question.setAnswer(item.getAnswer());
                    question.setAnalysis(item.getAnalysis());
                    question.setDifficultyValue(item.getDifficultyValue());

                    // 转换枚举类型
                    if (StringUtils.hasText(item.getQuestionType())) {
                        try {
                            question.setQuestionType(QuestionType.valueOf(item.getQuestionType()));
                        } catch (IllegalArgumentException e) {
                            log.warn("Invalid question type: {}", item.getQuestionType());
                        }
                    }

                    Question savedQuestion = questionRepository.save(question);

                    // 建立关联
                    PaperQuestion pq = new PaperQuestion();
                    pq.setPaperId(paperId);
                    pq.setQuestionId(savedQuestion.getId());
                    pq.setQuestionNo(item.getQuestionNo());
                    pq.setSortOrder(questionSortOrder++);
                    if (item.getScore() != null) {
                        pq.setScore(item.getScore());
                    }
                    paperQuestionRepository.save(pq);
                }
            }
        }
        log.info("AI analysis result processed successfully.");
    }

    /**
     * 上传试卷
     *
     * @param file 试卷文件
     * @return 试卷信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO uploadPaper(MultipartFile file) {
        Long fileId = fileStorageService.storeFile(file);

        // 获取文件记录以得到真实路径
        FileRecord fileRecord = fileStorageService.getFileRecord(String.valueOf(fileId));

        String title =
                StringUtils.cleanPath(file.getOriginalFilename() != null ?
                        file.getOriginalFilename() : "未命名试卷");

        Paper paper = new Paper();
        paper.setTitle(title);
        paper.setFileId(fileId);
        paper.setSourceType(PaperSourceType.UPLOAD);
        Paper saved = paperRepository.save(paper);

        // 如果是 docx 或 pdf 文件，触发 AI 分析
        String extension = fileRecord.getExtension();
        if ("docx".equalsIgnoreCase(extension) || "pdf".equalsIgnoreCase(extension)) {
            // 获取绝对路径
            // 注意：这里假设 fileStorageService 存储在本地，并且 Python 服务能访问到该路径
            // 在 Docker 部署中，需要挂载同一个 volume
            Path absolutePath = fileStorageService.getFileStorageLocation().resolve(fileRecord.getStoredName());
            aiClient.analyzePaper(saved.getId(), absolutePath.toString());
        }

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
        // 先删除关联数据
        paperQuestionRepository.deleteByPaperId(id);
        paperSectionRepository.deleteByPaperId(id);
        questionRepository.deleteByPaperId(id);
        // 最后删除试卷本身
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
