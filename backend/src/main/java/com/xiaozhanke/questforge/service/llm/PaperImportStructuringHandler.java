package com.xiaozhanke.questforge.service.llm;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.xiaozhanke.questforge.config.properties.DeepSeekProperties;
import com.xiaozhanke.questforge.enums.ContextType;
import com.xiaozhanke.questforge.enums.ExamSpec;
import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.ReviewStatus;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.service.FileStorageService;
import com.xiaozhanke.questforge.service.ImportJobService;
import com.xiaozhanke.questforge.service.UserAiCredentialService;
import com.xiaozhanke.questforge.util.EnumNormalizer;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.ItemType;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.PaperMetadata;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.StructuredItem;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.StructuredQuestion;
import com.xiaozhanke.questforge.model.entity.CoreCompetencyDict;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.entity.KnowledgePoint;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperImportJob;
import com.xiaozhanke.questforge.model.entity.PaperItem;
import com.xiaozhanke.questforge.model.entity.PaperSection;
import com.xiaozhanke.questforge.model.entity.Question;
import com.xiaozhanke.questforge.model.entity.QuestionGroup;
import com.xiaozhanke.questforge.model.entity.QuestionKnowledgePoint;
import com.xiaozhanke.questforge.model.entity.QuestionKnowledgePointId;
import com.xiaozhanke.questforge.repository.CoreCompetencyDictRepository;
import com.xiaozhanke.questforge.repository.FileRecordRepository;
import com.xiaozhanke.questforge.repository.KnowledgePointRepository;
import com.xiaozhanke.questforge.repository.PaperItemRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
import com.xiaozhanke.questforge.repository.QuestionGroupRepository;
import com.xiaozhanke.questforge.repository.QuestionKnowledgePointRepository;
import com.xiaozhanke.questforge.repository.QuestionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 试卷导入任务 AI 结构化拆题处理器
 * <p>衔接 {@link ImportJobService} 与 Java 统一 LLM 编排引擎 {@link PaperStructuringService}，
 * 负责读取用户解密后的 API Key、注入知识库上下文，并将拆解出的情境题组、母题、知识点关联与试卷编排原子落库。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaperImportStructuringHandler implements StructuringHandler {

    private static final Pattern FILE_URL_PATTERN = Pattern.compile("/api/files/(\\d+)");
    private static final Set<String> SUPPORTED_VISION_MIMES = Set.of(
            "image/png", "image/jpeg", "image/jpg", "image/gif", "image/webp"
    );

    private final PaperStructuringService paperStructuringService;
    private final UserAiCredentialService userAiCredentialService;
    private final FileStorageService fileStorageService;
    private final DeepSeekProperties deepSeekProperties;
    private final KnowledgePointRepository knowledgePointRepository;
    private final CoreCompetencyDictRepository coreCompetencyDictRepository;
    private final FileRecordRepository fileRecordRepository;
    private final PaperRepository paperRepository;
    private final PaperSectionRepository paperSectionRepository;
    private final PaperItemRepository paperItemRepository;
    private final QuestionGroupRepository questionGroupRepository;
    private final QuestionRepository questionRepository;
    private final QuestionKnowledgePointRepository questionKnowledgePointRepository;
    private final ObjectMapper objectMapper;

    /**
     * 对导入任务执行结构化拆题与多维标注，并在事务内生成试卷、题组与母题
     *
     * @param job 导入任务实体
     * @return 生成的试卷 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long structure(PaperImportJob job) {
        String markdown = StringUtils.hasText(job.getEditedMarkdown())
                ? job.getEditedMarkdown()
                : job.getRawMarkdown();
        if (!StringUtils.hasText(markdown)) {
            throw new BusinessException("导入任务缺少可用于结构化的 Markdown 内容");
        }

        String apiKey = resolveApiKey(job);
        List<KnowledgePoint> allKnowledgePoints = knowledgePointRepository.findAllByOrderBySubjectAscLevelAscSortOrderAsc();
        List<String> kpNames = allKnowledgePoints.stream()
                .map(KnowledgePoint::getName)
                .distinct()
                .toList();
        List<String> competencyNames = coreCompetencyDictRepository.findAllByOrderBySubjectAscSortOrderAsc().stream()
                .map(CoreCompetencyDict::getName)
                .distinct()
                .toList();

        List<LlmImageInput> visionImages = resolveVisionImages(markdown);
        StructuringRequest request = StructuringRequest.builder()
                .markdown(markdown)
                .apiKey(apiKey)
                .baseUrl(deepSeekProperties.getBaseUrl())
                .model(deepSeekProperties.getModel())
                .reasoningEffort(deepSeekProperties.getReasoningEffort())
                .maxOutputTokens(deepSeekProperties.getMaxOutputTokens())
                .wholePaperMaxChars(deepSeekProperties.getWholePaperMaxChars())
                .images(visionImages)
                .knowledgePointNames(kpNames)
                .competencyNames(competencyNames)
                .build();

        StructuredPaperResult result = paperStructuringService.structurePaper(request);
        return persistStructuredResult(job, result, allKnowledgePoints);
    }

    /**
     * 扫描 Markdown 中引用的平台图片并编码为多模态输入列表，受数量与总字节限额保护
     */
    private List<LlmImageInput> resolveVisionImages(String markdown) {
        if (!deepSeekProperties.isVisionEnabled() || !StringUtils.hasText(markdown)) {
            return List.of();
        }
        Set<Long> fileIds = new LinkedHashSet<>();
        Matcher matcher = FILE_URL_PATTERN.matcher(markdown);
        while (matcher.find()) {
            try {
                fileIds.add(Long.parseLong(matcher.group(1)));
            } catch (NumberFormatException ignored) {
                // 忽略异常数字
            }
        }
        if (fileIds.isEmpty()) {
            return List.of();
        }

        int maxImages = Math.max(1, deepSeekProperties.getMaxVisionImages());
        long maxTotalBytes = Math.max(1024L, deepSeekProperties.getMaxVisionTotalBytes());
        long accumulatedBytes = 0L;
        List<LlmImageInput> result = new ArrayList<>();

        for (Long fileId : fileIds) {
            if (result.size() >= maxImages) {
                log.warn("卷面图片数超过多模态上限 {}，后续图片仅保留 Markdown 引用", maxImages);
                break;
            }
            try {
                Optional<FileRecord> recordOpt = fileRecordRepository.findById(fileId);
                if (recordOpt.isEmpty()) {
                    log.debug("多模态图片记录不存在，降级为纯文本引用: [fileId={}]", fileId);
                    continue;
                }
                FileRecord record = recordOpt.get();
                String mimeType = resolveVisionMimeType(record);
                if (mimeType == null) {
                    continue;
                }
                Resource resource = fileStorageService.getFileResource(record);
                if (resource == null || !resource.exists() || !resource.isReadable()) {
                    continue;
                }
                byte[] bytes;
                try (InputStream is = resource.getInputStream()) {
                    bytes = is.readAllBytes();
                }
                if (bytes.length == 0 || accumulatedBytes + bytes.length > maxTotalBytes) {
                    log.debug("跳过图片（空文件或超出多模态总字节限制）: [fileId={}, bytes={}]", fileId, bytes.length);
                    continue;
                }
                accumulatedBytes += bytes.length;
                String base64 = Base64.getEncoder().encodeToString(bytes);
                result.add(new LlmImageInput(fileId, "/api/files/" + fileId, mimeType, base64, "high"));
            } catch (IOException | RuntimeException ex) {
                log.warn("加载多模态卷面插图失败，已降级为纯文本引用: [fileId={}, error={}]", fileId, ex.getMessage());
            }
        }
        return result;
    }

    private String resolveVisionMimeType(FileRecord record) {
        String contentType = record.getContentType();
        if (StringUtils.hasText(contentType)) {
            String lower = contentType.trim().toLowerCase(Locale.ROOT);
            if ("image/jpg".equals(lower)) {
                return "image/jpeg";
            }
            if (SUPPORTED_VISION_MIMES.contains(lower)) {
                return lower;
            }
        }
        String ext = record.getExtension();
        if (!StringUtils.hasText(ext)) {
            return null;
        }
        return switch (ext.trim().toLowerCase(Locale.ROOT)) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            default -> null;
        };
    }

    private String resolveApiKey(PaperImportJob job) {
        Optional<String> currentKey = userAiCredentialService.getCurrentUserApiKey();
        if (currentKey.isPresent()) {
            return currentKey.get();
        }
        if (StringUtils.hasText(job.getCreateUser())) {
            Optional<String> creatorKey = userAiCredentialService.getApiKey(job.getCreateUser());
            if (creatorKey.isPresent()) {
                return creatorKey.get();
            }
        }
        throw new BusinessException("未配置 DeepSeek API Key，请前往个人中心设置");
    }

    /**
     * 按 Paper → PaperSection → QuestionGroup / Question → QuestionKnowledgePoint → PaperItem 顺序
     * 将整卷 AI 拆解结果原子落库，并在未显式给出满分时按题目分值累加回填
     */
    private Long persistStructuredResult(PaperImportJob job,
                                         StructuredPaperResult result,
                                         List<KnowledgePoint> allKnowledgePoints) {
        PaperMetadata metadata = result.getMetadata() != null ? result.getMetadata() : new PaperMetadata();
        Paper paper = buildPaper(job, metadata);
        Paper savedPaper = paperRepository.save(paper);

        Map<String, KnowledgePoint> kpByName = indexKnowledgePoints(allKnowledgePoints);
        BigDecimal totalItemScore = BigDecimal.ZERO;
        int sectionOrder = 1;
        int itemOrder = 1;
        PaperSection currentSection = null;

        List<StructuredItem> items = result.getItems() != null ? result.getItems() : List.of();
        for (StructuredItem item : items) {
            if (item == null || item.getItemType() == null) {
                continue;
            }
            if (item.getItemType() == ItemType.SECTION) {
                currentSection = saveSection(savedPaper.getId(), item, sectionOrder++);
                continue;
            }
            if (item.getItemType() == ItemType.QUESTION_GROUP) {
                BigDecimal groupScore = persistQuestionGroupItem(
                        savedPaper, currentSection, item, itemOrder++, kpByName);
                totalItemScore = totalItemScore.add(groupScore);
                continue;
            }
            if (item.getItemType() == ItemType.STANDALONE_QUESTION && item.getQuestion() != null) {
                BigDecimal questionScore = persistStandaloneItem(
                        savedPaper, currentSection, item, itemOrder++, kpByName);
                totalItemScore = totalItemScore.add(questionScore);
            }
        }

        if (savedPaper.getFullScore() == null && totalItemScore.compareTo(BigDecimal.ZERO) > 0) {
            savedPaper.setFullScore(totalItemScore);
            paperRepository.save(savedPaper);
        }

        log.info("AI 结构化拆题落库完成: [jobId={}, paperId={}, itemCount={}]",
                job.getId(), savedPaper.getId(), itemOrder - 1);
        return savedPaper.getId();
    }

    private Paper buildPaper(PaperImportJob job, PaperMetadata metadata) {
        Paper paper = new Paper();
        paper.setTitle(resolvePaperTitle(job, metadata));
        paper.setSubject(metadata.getSubject());
        paper.setGrade(metadata.getGrade());
        paper.setYear(metadata.getYear());
        paper.setSemester(metadata.getSemester());
        paper.setRegion(metadata.getRegion());
        paper.setFullScore(metadata.getFullScore());
        paper.setDuration(metadata.getDuration());
        paper.setExamSpec(parseExamSpecEnum(metadata.getExamSpec()));
        paper.setSourceType(PaperSourceType.UPLOAD);
        paper.setFileId(job.getSourceFileId());
        paper.setStatus(ReviewStatus.PENDING_REVIEW);
        return paper;
    }

    private String resolvePaperTitle(PaperImportJob job, PaperMetadata metadata) {
        if (StringUtils.hasText(metadata.getTitle())) {
            return metadata.getTitle().trim();
        }
        if (job.getSourceFileId() != null) {
            String originalName = fileRecordRepository.findById(job.getSourceFileId())
                    .map(FileRecord::getOriginalName)
                    .orElse(null);
            if (StringUtils.hasText(originalName)) {
                return originalName;
            }
        }
        return "未命名导入试卷";
    }

    private PaperSection saveSection(Long paperId, StructuredItem item, int sectionOrder) {
        PaperSection section = new PaperSection();
        section.setPaperId(paperId);
        section.setName(item.getName());
        section.setMaterial(item.getDescription());
        section.setSortOrder(sectionOrder);
        return paperSectionRepository.save(section);
    }

    /**
     * 落库情境题组及其下属子题、知识点关联，并创建对应的 {@link PaperItemType#GROUP} 试卷编排项
     */
    private BigDecimal persistQuestionGroupItem(Paper paper,
                                                PaperSection section,
                                                StructuredItem item,
                                                int itemOrder,
                                                Map<String, KnowledgePoint> kpByName) {
        QuestionGroup group = new QuestionGroup();
        group.setSubject(paper.getSubject());
        group.setGrade(paper.getGrade());
        group.setTitle(StringUtils.hasText(item.getTitle()) ? item.getTitle().trim() : "综合情境题组");
        group.setSharedMaterial(item.getSharedMaterial());
        group.setContextType(parseContextTypeEnum(item.getContextType()));
        group.setSourceYear(paper.getYear());
        group.setSourceRegion(paper.getRegion());
        group.setSourcePaperType(paper.getPaperType());
        group.setStatus(ReviewStatus.PENDING_REVIEW);
        QuestionGroup savedGroup = questionGroupRepository.save(group);

        BigDecimal groupScore = BigDecimal.ZERO;
        List<StructuredQuestion> subs = item.getSubQuestions() != null ? item.getSubQuestions() : List.of();
        String firstNo = null;
        String lastNo = null;
        int subOrder = 1;
        for (StructuredQuestion sq : subs) {
            if (sq == null) {
                continue;
            }
            if (firstNo == null && StringUtils.hasText(sq.getQuestionNo())) {
                firstNo = sq.getQuestionNo().trim();
            }
            if (StringUtils.hasText(sq.getQuestionNo())) {
                lastNo = sq.getQuestionNo().trim();
            }
            Question subEntity = buildQuestionEntity(paper, savedGroup, savedGroup.getContextType(), sq, subOrder++);
            Question savedSub = questionRepository.save(subEntity);
            linkKnowledgePoints(savedSub.getId(), paper.getSubject(), sq.getKnowledgePointNames(), kpByName);
            if (sq.getScore() != null) {
                groupScore = groupScore.add(sq.getScore());
            }
        }

        PaperItem paperItem = new PaperItem();
        paperItem.setPaperId(paper.getId());
        paperItem.setSectionId(section != null ? section.getId() : null);
        paperItem.setItemType(PaperItemType.GROUP);
        paperItem.setGroupId(savedGroup.getId());
        paperItem.setDisplayNo(buildGroupDisplayNo(firstNo, lastNo, itemOrder));
        paperItem.setScore(groupScore.compareTo(BigDecimal.ZERO) > 0 ? groupScore : null);
        paperItem.setSortOrder(itemOrder);
        paperItemRepository.save(paperItem);

        return groupScore;
    }

    /**
     * 落库独立单题及其知识点关联，并创建对应的 {@link PaperItemType#STANDALONE} 试卷编排项
     */
    private BigDecimal persistStandaloneItem(Paper paper,
                                             PaperSection section,
                                             StructuredItem item,
                                             int itemOrder,
                                             Map<String, KnowledgePoint> kpByName) {
        StructuredQuestion sq = item.getQuestion();
        ContextType contextType = parseContextTypeEnum(item.getContextType());
        Question entity = buildQuestionEntity(paper, null, contextType, sq, 0);
        Question saved = questionRepository.save(entity);
        linkKnowledgePoints(saved.getId(), paper.getSubject(), sq.getKnowledgePointNames(), kpByName);

        PaperItem paperItem = new PaperItem();
        paperItem.setPaperId(paper.getId());
        paperItem.setSectionId(section != null ? section.getId() : null);
        paperItem.setItemType(PaperItemType.STANDALONE);
        paperItem.setQuestionId(saved.getId());
        paperItem.setDisplayNo(StringUtils.hasText(sq.getQuestionNo())
                ? sq.getQuestionNo().trim()
                : String.valueOf(itemOrder));
        paperItem.setScore(sq.getScore());
        paperItem.setSortOrder(itemOrder);
        paperItemRepository.save(paperItem);

        return sq.getScore() != null ? sq.getScore() : BigDecimal.ZERO;
    }

    /**
     * 将结构化小题模型装配为题库 {@link Question} 实体（默认进入待审状态并标记 AI 已标注）
     */
    private Question buildQuestionEntity(Paper paper,
                                         QuestionGroup group,
                                         ContextType contextType,
                                         StructuredQuestion sq,
                                         int subOrder) {
        Question question = new Question();
        question.setQuestionGroup(group);
        question.setSubOrder(subOrder);
        question.setLocalMaterial(sq.getLocalMaterial());
        question.setSubject(paper.getSubject());
        question.setGrade(paper.getGrade());
        question.setQuestionType(sq.getQuestionType());
        question.setStem(sq.getStem());
        question.setOptions(writeJsonOrNull(sq.getOptions()));
        question.setAnswer(sq.getAnswer());
        question.setScoringRubric(writeJsonOrNull(sq.getScoringRubric()));
        question.setAnalysis(sq.getAnalysis());
        question.setDifficultyValue(sq.getDifficultyValue());
        question.setDifficultyLevel(sq.getDifficultyLevel());
        question.setCognitiveLevel(sq.getCognitiveLevel());
        question.setThinkingLevel(sq.getThinkingLevel());
        question.setContextType(contextType);
        question.setCoreCompetencies(writeJsonOrNull(sq.getCoreCompetencies()));
        question.setRecommendedScore(sq.getScore());
        question.setSourceYear(paper.getYear());
        question.setSourceRegion(paper.getRegion());
        question.setSourcePaperType(paper.getPaperType());
        question.setStatus(ReviewStatus.PENDING_REVIEW);
        question.setAiAnnotated(Boolean.TRUE);
        return question;
    }

    private void linkKnowledgePoints(Long questionId,
                                     Subject subject,
                                     List<String> kpNames,
                                     Map<String, KnowledgePoint> kpByName) {
        if (CollectionUtils.isEmpty(kpNames)) {
            return;
        }
        List<QuestionKnowledgePoint> links = new ArrayList<>();
        int idx = 0;
        for (String name : kpNames) {
            KnowledgePoint matched = matchKnowledgePoint(name, subject, kpByName);
            if (matched == null) {
                continue;
            }
            BigDecimal weight = idx == 0 ? BigDecimal.ONE : new BigDecimal("0.50");
            links.add(new QuestionKnowledgePoint(new QuestionKnowledgePointId(questionId, matched.getId()), weight));
            idx++;
        }
        if (!links.isEmpty()) {
            questionKnowledgePointRepository.saveAll(links);
        }
    }

    private KnowledgePoint matchKnowledgePoint(String name, Subject subject, Map<String, KnowledgePoint> kpByName) {
        if (!StringUtils.hasText(name)) {
            return null;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        if (subject != null) {
            KnowledgePoint bySubject = kpByName.get(subject.name() + "::" + normalized);
            if (bySubject != null) {
                return bySubject;
            }
        }
        return kpByName.get("*::" + normalized);
    }

    private Map<String, KnowledgePoint> indexKnowledgePoints(List<KnowledgePoint> allKnowledgePoints) {
        Map<String, KnowledgePoint> map = new LinkedHashMap<>();
        for (KnowledgePoint kp : allKnowledgePoints) {
            if (!StringUtils.hasText(kp.getName())) {
                continue;
            }
            String normalized = kp.getName().trim().toLowerCase(Locale.ROOT);
            if (kp.getSubject() != null) {
                map.putIfAbsent(kp.getSubject().name() + "::" + normalized, kp);
            }
            map.putIfAbsent("*::" + normalized, kp);
        }
        return map;
    }

    private String buildGroupDisplayNo(String firstNo, String lastNo, int fallbackOrder) {
        if (StringUtils.hasText(firstNo) && StringUtils.hasText(lastNo) && !firstNo.equals(lastNo)) {
            return firstNo + "-" + lastNo;
        }
        if (StringUtils.hasText(firstNo)) {
            return firstNo;
        }
        return "组" + fallbackOrder;
    }

    private ExamSpec parseExamSpecEnum(String raw) {
        if (!StringUtils.hasText(raw)) {
            return ExamSpec.CUSTOM;
        }
        String normalized = EnumNormalizer.parseExamSpec(raw);
        try {
            return ExamSpec.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            return ExamSpec.CUSTOM;
        }
    }

    private ContextType parseContextTypeEnum(String raw) {
        String normalized = EnumNormalizer.parseContextType(raw);
        if (!StringUtils.hasText(normalized)) {
            return ContextType.PURE_DISCIPLINE;
        }
        try {
            return ContextType.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            return ContextType.PURE_DISCIPLINE;
        }
    }

    private String writeJsonOrNull(List<?> list) {
        if (CollectionUtils.isEmpty(list)) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(list);
        } catch (JacksonException ex) {
            throw new BusinessException("序列化结构化题目列表字段失败", ex);
        }
    }

}
