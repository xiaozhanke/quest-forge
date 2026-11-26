package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperSourceType;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.constant.enums.Semester;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.AiAnalysisResultDTO;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;
import com.xiaozhanke.questforge.model.entity.PaperSection;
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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    private final PaperQuestionRepository paperQuestionRepository;
    private final PaperSectionRepository paperSectionRepository;
    private final PaperMapper paperMapper;
    private final PaperQuestionMapper paperQuestionMapper;
    private final PaperSectionMapper paperSectionMapper;
    private final FileStorageService fileStorageService;
    private final AiClient aiClient;
    private final UserAiCredentialService userAiCredentialService;

    /**
     * 处理 AI 分析结果回调
     *
     * @param paperId 试卷 ID
     * @param result  分析结果
     */
    @Transactional(rollbackFor = Exception.class)
    public void handleAiAnalysisResult(Long paperId, AiAnalysisResultDTO result) {
        log.info("开始处理 AI 分析回调: [paperId={}]", paperId);
        Paper paper = getPaper(paperId);

        // 更新试卷元数据
        if (result.getMetadata() != null) {
            AiAnalysisResultDTO.AiPaperMetadataDTO meta = result.getMetadata();
            log.info("AI 识别元数据: [paperId={}, title={}, subject={}, grade={}]",
                    paperId, meta.getTitle(), meta.getSubject(), meta.getGrade());

            if (StringUtils.hasText(meta.getTitle())) {
                paper.setTitle(meta.getTitle());
            }
            if (StringUtils.hasText(meta.getYear())) {
                paper.setYear(meta.getYear());
            }
            if (StringUtils.hasText(meta.getRegion())) {
                paper.setRegion(meta.getRegion());
            }

            // 手动转换枚举: Subject
            if (StringUtils.hasText(meta.getSubject())) {
                try {
                    paper.setSubject(Subject.valueOf(meta.getSubject()));
                } catch (IllegalArgumentException e) {
                    log.warn("AI 返回无效的学科枚举: [paperId={}, value={}]", paperId, meta.getSubject());
                }
            }

            // 手动转换枚举: Grade
            if (StringUtils.hasText(meta.getGrade())) {
                try {
                    paper.setGrade(Grade.valueOf(meta.getGrade()));
                } catch (IllegalArgumentException e) {
                    log.warn("AI 返回无效的年级枚举: [paperId={}, value={}]", paperId, meta.getGrade());
                }
            }

            // 手动转换枚举: Semester
            if (StringUtils.hasText(meta.getSemester())) {
                try {
                    paper.setSemester(Semester.valueOf(meta.getSemester()));
                } catch (IllegalArgumentException e) {
                    log.warn("AI 返回无效的学期枚举: [paperId={}, value={}]", paperId, meta.getSemester());
                }
            }

            if (meta.getFullScore() != null) {
                paper.setFullScore(meta.getFullScore());
            }
            if (meta.getDuration() != null) {
                paper.setDuration(meta.getDuration());
            }
            paperRepository.save(paper);
        }

        // 清理旧数据
        paperQuestionRepository.deleteByPaperId(paperId);
        paperSectionRepository.deleteByPaperId(paperId);

        // 处理内容流
        int addedSectionCount = 0;
        int addedQuestionCount = 0;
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
                    addedSectionCount++;
                } else if ("QUESTION".equalsIgnoreCase(item.getType())) {
                    // 处理题目
                    PaperQuestion question = new PaperQuestion();
                    // 填充题目字段
                    question.setSubject(paper.getSubject());
                    question.setGrade(paper.getGrade());
                    // 建立关联：使用 setPaper 而不是 setPaperId
                    question.setPaper(paper);
                    // 关联当前章节：使用 setSection 而不是 setSectionId
                    question.setSection(currentSection);
                    // 设置试卷冗余字段
                    question.setPaperTitle(paper.getTitle());
                    question.setPaperYear(paper.getYear());
                    question.setPaperRegion(paper.getRegion());
                    question.setPaperType(paper.getPaperType());

                    question.setQuestionNo(item.getQuestionNo());
                    question.setStem(item.getStem());
                    question.setOptions(item.getOptions());
                    question.setAnswer(item.getAnswer());
                    question.setAnalysis(item.getAnalysis());
                    question.setDifficultyValue(item.getDifficultyValue());
                    // 直接在 Question 上设置 sortOrder 和 score
                    question.setSortOrder(questionSortOrder++);
                    if (item.getScore() != null) {
                        question.setScore(item.getScore());
                    }

                    // 转换枚举类型
                    if (StringUtils.hasText(item.getQuestionType())) {
                        try {
                            question.setQuestionType(QuestionType.valueOf(item.getQuestionType()));
                        } catch (IllegalArgumentException e) {
                            log.warn("Invalid question type: {}", item.getQuestionType());
                        }
                    }

                    paperQuestionRepository.save(question);
                    addedQuestionCount++;
                }
            }
        }
        log.info("AI分析处理完成: [paperId={}, addedSections={}, addedQuestions={}]",
                paperId, addedSectionCount, addedQuestionCount);
    }

    /**
     * 上传试卷
     *
     * @param file 试卷文件
     * @return 试卷信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO uploadPaper(MultipartFile file) {
        // 获取原始文件名
        String originalFilename = file.getOriginalFilename();
        log.info("接收试卷上传请求: [filename={}]", originalFilename);
        Long fileId = fileStorageService.storeFile(file);

        // 获取文件记录以得到真实路径
        FileRecord fileRecord = fileStorageService.getFileRecord(fileId);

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
            try {
                String storageKey = StringUtils.hasText(fileRecord.getRelativePath())
                        ? fileRecord.getRelativePath()
                        : fileRecord.getStoredName();
                Path absolutePath = fileStorageService.getFileStorageLocation().resolve(storageKey);

                // 获取当前用户配置的 API Key
                Optional<String> currentUserApiKey = userAiCredentialService.getCurrentUserApiKey();
                currentUserApiKey.ifPresentOrElse(
                        apiKey -> aiClient.analyzePaper(saved.getId(), absolutePath.toString(), apiKey),
                        () -> {
                            log.warn("触发 AI 分析失败，用户未配置 API Key: [paperId={}, username={}]", saved.getId(),
                                    saved.getCreateUser());
                            throw new BusinessException("未配置 API Key，请前往个人中心设置");
                        });
            } catch (BusinessException e) {
                // 业务异常直接抛出
                throw e;
            } catch (Exception e) {
                log.error("触发 AI 分析失败: [paperId={}, path={}]", saved.getId(), fileRecord.getStoredName(), e);
                throw new BusinessException("触发 AI 分析失败，请稍后重试或联系管理员");
            }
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
            // 查询所有相关的题目
            List<PaperQuestion> questions = paperQuestionRepository.findAllByPaperIdIn(paperIds);
            // 按试卷 ID 统计数量
            Map<Long, Long> questionCountMap = questions.stream()
                    .collect(Collectors.groupingBy(
                            PaperQuestion::getPaperId,
                            Collectors.counting()
                    ));

            // 填充数据
            for (PaperVO vo : paperList) {
                vo.setQuestionCount(questionCountMap.getOrDefault(vo.getId(), 0L).intValue());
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

        // 获取章节
        List<PaperSectionVO> sections =
                paperSectionMapper.entityListToVoList(paperSectionRepository.findByPaperIdOrderBySortOrderAsc(id));

        // 获取试题
        List<PaperQuestionVO> questions =
                paperQuestionMapper.entityListToVoList(paperQuestionRepository.findByPaperIdOrderBySortOrderAsc(id));

        // 设置详情字段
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
        Paper updated = paperRepository.save(paper);

        // 同步更新关联试题的冗余字段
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
        // 先删除关联数据
        paperQuestionRepository.deleteByPaperId(id);
        paperSectionRepository.deleteByPaperId(id);
        // 最后删除试卷本身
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

    /**
     * 获取试卷
     *
     * @param id 试卷 ID
     * @return 试卷
     */
    private Paper getPaper(Long id) {
        return paperRepository.findById(id)
                .orElseThrow(() -> {
                    log.warn("查询试卷失败，ID 不存在: [paperId={}]", id);
                    return new ResourceNotFoundException("试卷不存在或已被删除");
                });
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
