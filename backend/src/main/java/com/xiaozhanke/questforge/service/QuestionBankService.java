package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.enums.ReviewStatus;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.QuestionGroupCloneDTO;
import com.xiaozhanke.questforge.model.dto.QuestionGroupSaveDTO;
import com.xiaozhanke.questforge.model.dto.QuestionQueryDTO;
import com.xiaozhanke.questforge.model.dto.QuestionSaveDTO;
import com.xiaozhanke.questforge.model.entity.KnowledgePoint;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.Question;
import com.xiaozhanke.questforge.model.entity.QuestionGroup;
import com.xiaozhanke.questforge.model.entity.QuestionKnowledgePoint;
import com.xiaozhanke.questforge.model.entity.QuestionKnowledgePointId;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupCloneVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupVO;
import com.xiaozhanke.questforge.model.vo.QuestionUsageVO;
import com.xiaozhanke.questforge.repository.KnowledgePointRepository;
import com.xiaozhanke.questforge.repository.PaperItemRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.QuestionGroupRepository;
import com.xiaozhanke.questforge.repository.QuestionKnowledgePointRepository;
import com.xiaozhanke.questforge.repository.QuestionRepository;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 新版题库服务类
 * <p>支持独立母题与情境题组（含递进子题）的检索、详情、创建更新、三审三校状态流转与真软删。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuestionBankService {

    private static final Map<ReviewStatus, Set<ReviewStatus>> ALLOWED_STATUS_TRANSITIONS = buildTransitionMap();

    private final QuestionRepository questionRepository;
    private final QuestionGroupRepository questionGroupRepository;
    private final QuestionKnowledgePointRepository questionKnowledgePointRepository;
    private final KnowledgePointRepository knowledgePointRepository;
    private final PaperItemRepository paperItemRepository;
    private final PaperRepository paperRepository;
    private final RegionService regionService;
    private final AuthenticationHelper authenticationHelper;

    private static Map<ReviewStatus, Set<ReviewStatus>> buildTransitionMap() {
        Map<ReviewStatus, Set<ReviewStatus>> map = new EnumMap<>(ReviewStatus.class);
        map.put(ReviewStatus.DRAFT, Set.of(ReviewStatus.PENDING_REVIEW, ReviewStatus.APPROVED));
        map.put(ReviewStatus.PENDING_REVIEW, Set.of(ReviewStatus.DRAFT, ReviewStatus.APPROVED));
        map.put(ReviewStatus.APPROVED, Set.of(ReviewStatus.PENDING_REVIEW, ReviewStatus.PUBLISHED));
        map.put(ReviewStatus.PUBLISHED, Set.of(ReviewStatus.APPROVED));
        return map;
    }

    /**
     * 多维分页检索题库母题（keyword 同时匹配题干、解析与所属情境题组材料）
     *
     * @param query    多维检索参数
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<QuestionBankItemVO> queryQuestions(QuestionQueryDTO query, Pageable pageable) {
        QuestionQueryDTO safeQuery = query != null ? query : new QuestionQueryDTO();
        Page<Question> page = questionRepository.findAll(buildQuestionSpecification(safeQuery), pageable);
        List<Question> questions = page.getContent();
        if (questions.isEmpty()) {
            return new PageResult<>(Collections.emptyList(), pageable, page.getTotalElements());
        }

        Map<Long, QuestionGroup> groupMap = loadGroupMap(questions);
        Map<Long, List<Long>> kpIdsByQuestion = loadKnowledgePointIdsMap(questions);
        Map<Long, String> kpNameMap = loadKnowledgePointNameMap(kpIdsByQuestion);

        List<QuestionBankItemVO> items = questions.stream()
                .map(question -> toQuestionVo(question, groupMap.get(question.getGroupId()),
                        kpIdsByQuestion.getOrDefault(question.getId(), Collections.emptyList()), kpNameMap))
                .toList();
        return new PageResult<>(items, pageable, page.getTotalElements());
    }

    /**
     * 获取单个母题详情（若归属题组则带出题组主题与共享材料）
     *
     * @param id 母题 ID
     * @return 母题视图
     */
    @Transactional(readOnly = true)
    public QuestionBankItemVO getQuestion(Long id) {
        Question question = findQuestionOrThrow(id);
        QuestionGroup group = question.getGroupId() != null
                ? questionGroupRepository.findById(question.getGroupId()).orElse(null)
                : null;
        List<Long> kpIds = questionKnowledgePointRepository.findByIdQuestionId(id).stream()
                .map(link -> link.getId().getKnowledgePointId())
                .toList();
        Map<Long, String> kpNameMap = kpIds.isEmpty()
                ? Collections.emptyMap()
                : knowledgePointRepository.findAllById(kpIds).stream()
                        .collect(Collectors.toMap(KnowledgePoint::getId, KnowledgePoint::getName, (a, b) -> a));
        return toQuestionVo(question, group, kpIds, kpNameMap);
    }

    /**
     * 创建独立母题（或向已有情境题组追加子题）
     *
     * @param dto 保存参数
     * @return 创建后的母题视图
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionBankItemVO createQuestion(QuestionSaveDTO dto) {
        Question question = new Question();
        if (dto.getGroupId() != null) {
            QuestionGroup group = findGroupOrThrow(dto.getGroupId());
            question.setQuestionGroup(group);
        }
        applyQuestionFields(question, dto);
        if (question.getStatus() == null) {
            question.setStatus(ReviewStatus.APPROVED);
        }
        Question saved = questionRepository.save(question);
        syncKnowledgePoints(saved.getId(), dto.getKnowledgePointIds());
        log.info("创建新版题库母题成功: [questionId={}, groupId={}]", saved.getId(), dto.getGroupId());
        return getQuestion(saved.getId());
    }

    /**
     * 更新母题信息
     *
     * @param id  母题 ID
     * @param dto 保存参数
     * @return 更新后的母题视图
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionBankItemVO updateQuestion(Long id, QuestionSaveDTO dto) {
        Question question = findQuestionOrThrow(id);
        if (dto.getGroupId() != null) {
            question.setQuestionGroup(findGroupOrThrow(dto.getGroupId()));
        } else {
            question.setQuestionGroup(null);
        }
        applyQuestionFields(question, dto);
        questionRepository.save(question);
        if (dto.getKnowledgePointIds() != null) {
            syncKnowledgePoints(id, dto.getKnowledgePointIds());
        }
        log.info("更新新版题库母题成功: [questionId={}]", id);
        return getQuestion(id);
    }

    /**
     * 母题审核状态流转
     *
     * @param id           母题 ID
     * @param targetStatus 目标状态
     * @return 更新后的母题视图
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionBankItemVO updateQuestionStatus(Long id, ReviewStatus targetStatus) {
        Question question = findQuestionOrThrow(id);
        validateStatusTransition(question.getStatus(), targetStatus);
        question.setStatus(targetStatus);
        question.setReviewedBy(currentReviewer());
        question.setReviewedTime(LocalDateTime.now());
        questionRepository.save(question);
        log.info("母题审核状态流转完成: [questionId={}, targetStatus={}]", id, targetStatus);
        return getQuestion(id);
    }

    /**
     * 软删除母题
     *
     * @param id 母题 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteQuestion(Long id) {
        Question question = findQuestionOrThrow(id);
        questionRepository.delete(question);
        log.info("软删除母题成功: [questionId={}]", id);
    }

    /**
     * 分页查询情境题组列表
     *
     * @param query    查询参数
     * @param pageable 分页参数
     * @return 题组分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<QuestionGroupVO> queryGroups(QuestionQueryDTO query, Pageable pageable) {
        QuestionQueryDTO safeQuery = query != null ? query : new QuestionQueryDTO();
        Page<QuestionGroup> page = questionGroupRepository.findAll(buildGroupSpecification(safeQuery), pageable);
        List<QuestionGroup> groups = page.getContent();
        if (groups.isEmpty()) {
            return new PageResult<>(Collections.emptyList(), pageable, page.getTotalElements());
        }

        List<Long> groupIds = groups.stream().map(QuestionGroup::getId).toList();
        List<Question> allSubQuestions = questionRepository.findByGroupIdInOrderBySubOrderAsc(groupIds);
        Map<Long, List<Long>> kpIdsByQuestion = loadKnowledgePointIdsMap(allSubQuestions);
        Map<Long, String> kpNameMap = loadKnowledgePointNameMap(kpIdsByQuestion);
        Map<Long, List<Question>> subQuestionsByGroup = allSubQuestions.stream()
                .collect(Collectors.groupingBy(Question::getGroupId));

        List<QuestionGroupVO> vos = groups.stream()
                .map(group -> toGroupVo(group,
                        subQuestionsByGroup.getOrDefault(group.getId(), Collections.emptyList()),
                        kpIdsByQuestion, kpNameMap))
                .toList();
        return new PageResult<>(vos, pageable, page.getTotalElements());
    }

    /**
     * 获取情境题组详情（含完整有序子题与知识点名称）
     *
     * @param groupId 题组 ID
     * @return 情境题组视图
     */
    @Transactional(readOnly = true)
    public QuestionGroupVO getGroup(Long groupId) {
        QuestionGroup group = findGroupOrThrow(groupId);
        List<Question> subQuestions = questionRepository.findByGroupIdOrderBySubOrderAsc(groupId);
        Map<Long, List<Long>> kpIdsByQuestion = loadKnowledgePointIdsMap(subQuestions);
        Map<Long, String> kpNameMap = loadKnowledgePointNameMap(kpIdsByQuestion);
        return toGroupVo(group, subQuestions, kpIdsByQuestion, kpNameMap);
    }

    /**
     * 创建情境题组及其递进子题
     *
     * @param dto 保存参数
     * @return 情境题组视图
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionGroupVO createGroup(QuestionGroupSaveDTO dto) {
        QuestionGroup group = new QuestionGroup();
        applyGroupFields(group, dto);
        if (group.getStatus() == null) {
            group.setStatus(ReviewStatus.APPROVED);
        }
        QuestionGroup savedGroup = questionGroupRepository.save(group);
        saveGroupSubQuestions(savedGroup, dto.getSubQuestions());
        log.info("创建情境题组成功: [groupId={}, title={}]", savedGroup.getId(), savedGroup.getTitle());
        return getGroup(savedGroup.getId());
    }

    /**
     * 更新情境题组（及可选整体替换其子题列表）
     *
     * @param groupId 题组 ID
     * @param dto     保存参数
     * @return 更新后的情境题组视图
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionGroupVO updateGroup(Long groupId, QuestionGroupSaveDTO dto) {
        QuestionGroup group = findGroupOrThrow(groupId);
        applyGroupFields(group, dto);
        questionGroupRepository.save(group);

        if (dto.getSubQuestions() != null) {
            List<Question> existingSubs = questionRepository.findByGroupIdOrderBySubOrderAsc(groupId);
            if (!existingSubs.isEmpty()) {
                questionRepository.deleteAll(existingSubs);
            }
            saveGroupSubQuestions(group, dto.getSubQuestions());
        }
        log.info("更新情境题组成功: [groupId={}]", groupId);
        return getGroup(groupId);
    }

    /**
     * 查询单道母题（及其所属大题）被其他活跃试卷引用的情况
     *
     * @param questionId     母题 ID
     * @param excludePaperId 排除的当前试卷 ID（可为 null）
     * @return 引用统计结果
     */
    @Transactional(readOnly = true)
    public QuestionUsageVO getQuestionUsage(Long questionId, Long excludePaperId) {
        Question question = findQuestionOrThrow(questionId);
        Set<Long> mergedPaperIds = new LinkedHashSet<>(
                paperItemRepository.findDistinctPaperIdsByQuestionOrGroup(
                        question.getId(), question.getGroupId(), excludePaperId));
        mergedPaperIds.addAll(
                paperItemRepository.findDistinctPaperIdsByReplacementQuestion(
                        String.valueOf(question.getId()), excludePaperId));
        return buildUsageVo(new ArrayList<>(mergedPaperIds));
    }

    /**
     * 查询情境题组被其他活跃试卷引用的情况
     *
     * @param groupId        情境题组 ID
     * @param excludePaperId 排除的当前试卷 ID（可为 null）
     * @return 引用统计结果
     */
    @Transactional(readOnly = true)
    public QuestionUsageVO getGroupUsage(Long groupId, Long excludePaperId) {
        findGroupOrThrow(groupId);
        List<Long> refPaperIds = paperItemRepository.findDistinctPaperIdsByGroup(groupId, excludePaperId);
        return buildUsageVo(refPaperIds);
    }

    /**
     * 写时复制克隆情境题组及其全部递进子问（可选同步应用新标题、新开篇材料或某道子问的修改）
     *
     * @param sourceGroupId 原情境题组 ID
     * @param dto           克隆覆盖参数（可为 null）
     * @return 克隆生成的新题组详情及旧子问 ID 到新子问 ID 的映射表
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionGroupCloneVO cloneGroup(Long sourceGroupId, QuestionGroupCloneDTO dto) {
        QuestionGroup source = findGroupOrThrow(sourceGroupId);
        List<Question> sourceSubs = questionRepository.findByGroupIdOrderBySubOrderAsc(sourceGroupId);
        Map<Long, List<Long>> kpIdsMap = loadKnowledgePointIdsMap(sourceSubs);

        QuestionGroup cloneGroup = new QuestionGroup();
        cloneGroup.setSubject(source.getSubject());
        cloneGroup.setGrade(source.getGrade());
        cloneGroup.setTitle(dto != null && StringUtils.hasText(dto.getTitle())
                ? dto.getTitle().trim()
                : source.getTitle());
        cloneGroup.setSharedMaterial(dto != null && StringUtils.hasText(dto.getSharedMaterial())
                ? dto.getSharedMaterial().trim()
                : source.getSharedMaterial());
        cloneGroup.setContextType(source.getContextType());
        cloneGroup.setSourceYear(source.getSourceYear());
        cloneGroup.setSourceRegion(source.getSourceRegion());
        cloneGroup.setSourcePaperType(source.getSourcePaperType());
        cloneGroup.setStatus(ReviewStatus.APPROVED);

        QuestionGroup savedGroup = questionGroupRepository.save(cloneGroup);
        Map<String, String> subIdMap = new LinkedHashMap<>();

        for (Question oldSub : sourceSubs) {
            Question newSub = copySubQuestionEntity(oldSub, savedGroup);
            List<Long> targetKpIds = kpIdsMap.getOrDefault(oldSub.getId(), Collections.emptyList());

            boolean isEditedTarget = dto != null
                    && dto.getEditedQuestionId() != null
                    && dto.getEditedQuestionId().equals(oldSub.getId())
                    && dto.getEditedQuestion() != null;
            if (isEditedTarget) {
                applyQuestionFields(newSub, dto.getEditedQuestion());
                newSub.setQuestionGroup(savedGroup);
                if (dto.getEditedQuestion().getSubOrder() == null) {
                    newSub.setSubOrder(oldSub.getSubOrder());
                }
                if (newSub.getStatus() == null) {
                    newSub.setStatus(ReviewStatus.APPROVED);
                }
                if (dto.getEditedQuestion().getKnowledgePointIds() != null) {
                    targetKpIds = dto.getEditedQuestion().getKnowledgePointIds();
                }
            }

            Question savedSub = questionRepository.save(newSub);
            if (!CollectionUtils.isEmpty(targetKpIds)) {
                syncKnowledgePoints(savedSub.getId(), targetKpIds);
            }
            subIdMap.put(String.valueOf(oldSub.getId()), String.valueOf(savedSub.getId()));
        }

        log.info("写时复制克隆情境题组成功: [sourceGroupId={}, newGroupId={}, subCount={}]",
                sourceGroupId, savedGroup.getId(), subIdMap.size());
        return QuestionGroupCloneVO.builder()
                .group(getGroup(savedGroup.getId()))
                .subQuestionIdMap(subIdMap)
                .build();
    }

    private QuestionUsageVO buildUsageVo(List<Long> refPaperIds) {
        if (CollectionUtils.isEmpty(refPaperIds)) {
            return QuestionUsageVO.builder()
                    .otherPaperCount(0)
                    .referencedByUploadPaper(false)
                    .build();
        }
        // Paper 实体带 @SQLRestriction("deleted = 0")，findAllById 自动过滤已软删试卷
        List<Paper> activePapers = paperRepository.findAllById(refPaperIds);
        boolean hasUpload = activePapers.stream()
                .anyMatch(p -> p.getSourceType() == PaperSourceType.UPLOAD);
        return QuestionUsageVO.builder()
                .otherPaperCount(activePapers.size())
                .referencedByUploadPaper(hasUpload)
                .build();
    }

    private Question copySubQuestionEntity(Question source, QuestionGroup targetGroup) {
        Question copy = new Question();
        copy.setQuestionGroup(targetGroup);
        copy.setSubOrder(source.getSubOrder());
        copy.setLocalMaterial(source.getLocalMaterial());
        copy.setSubject(source.getSubject());
        copy.setGrade(source.getGrade());
        copy.setQuestionType(source.getQuestionType());
        copy.setStem(source.getStem());
        copy.setOptions(source.getOptions());
        copy.setAnswer(source.getAnswer());
        copy.setScoringRubric(source.getScoringRubric());
        copy.setAnalysis(source.getAnalysis());
        copy.setDifficultyValue(source.getDifficultyValue());
        copy.setDifficultyLevel(source.getDifficultyLevel());
        copy.setCognitiveLevel(source.getCognitiveLevel());
        copy.setThinkingLevel(source.getThinkingLevel());
        copy.setContextType(source.getContextType());
        copy.setCoreCompetencies(source.getCoreCompetencies());
        copy.setRecommendedScore(source.getRecommendedScore());
        copy.setSourceYear(source.getSourceYear());
        copy.setSourceRegion(source.getSourceRegion());
        copy.setSourcePaperType(source.getSourcePaperType());
        copy.setStatus(ReviewStatus.APPROVED);
        copy.setAiAnnotated(source.getAiAnnotated());
        return copy;
    }

    /**
     * 情境题组审核状态流转（同步推进其下属子题状态）
     *
     * @param groupId      题组 ID
     * @param targetStatus 目标状态
     * @return 更新后的题组视图
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionGroupVO updateGroupStatus(Long groupId, ReviewStatus targetStatus) {
        QuestionGroup group = findGroupOrThrow(groupId);
        validateStatusTransition(group.getStatus(), targetStatus);
        String reviewer = currentReviewer();
        LocalDateTime now = LocalDateTime.now();

        group.setStatus(targetStatus);
        group.setReviewedBy(reviewer);
        group.setReviewedTime(now);
        questionGroupRepository.save(group);

        List<Question> subQuestions = questionRepository.findByGroupIdOrderBySubOrderAsc(groupId);
        for (Question sub : subQuestions) {
            sub.setStatus(targetStatus);
            sub.setReviewedBy(reviewer);
            sub.setReviewedTime(now);
        }
        if (!subQuestions.isEmpty()) {
            questionRepository.saveAll(subQuestions);
        }

        log.info("情境题组审核状态流转完成: [groupId={}, targetStatus={}, subCount={}]",
                groupId, targetStatus, subQuestions.size());
        return getGroup(groupId);
    }

    /**
     * 软删除情境题组及关联子题
     *
     * @param groupId 题组 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteGroup(Long groupId) {
        QuestionGroup group = findGroupOrThrow(groupId);
        List<Question> subQuestions = questionRepository.findByGroupIdOrderBySubOrderAsc(groupId);
        if (!subQuestions.isEmpty()) {
            questionRepository.deleteAll(subQuestions);
        }
        questionGroupRepository.delete(group);
        log.info("软删除情境题组成功: [groupId={}, subCount={}]", groupId, subQuestions.size());
    }

    /**
     * 批量软删除无其他试卷引用的独占独立母题与情境题组（含下属子题）
     *
     * @param standaloneQuestionIds 待软删独立母题 ID 集合
     * @param groupIds              待软删情境题组 ID 集合
     * @return 实际软删除的小题总数（独立母题 + 题组子题）
     */
    @Transactional(rollbackFor = Exception.class)
    public int deleteQuestionsAndGroups(Collection<Long> standaloneQuestionIds, Collection<Long> groupIds) {
        int deletedCount = 0;
        if (!CollectionUtils.isEmpty(standaloneQuestionIds)) {
            List<Question> standaloneQuestions = questionRepository.findAllById(standaloneQuestionIds);
            if (!standaloneQuestions.isEmpty()) {
                questionRepository.deleteAll(standaloneQuestions);
                deletedCount += standaloneQuestions.size();
            }
        }
        if (!CollectionUtils.isEmpty(groupIds)) {
            List<Question> subQuestions = questionRepository.findByGroupIdInOrderBySubOrderAsc(groupIds);
            if (!subQuestions.isEmpty()) {
                questionRepository.deleteAll(subQuestions);
                deletedCount += subQuestions.size();
            }
            List<QuestionGroup> groups = questionGroupRepository.findAllById(groupIds);
            if (!groups.isEmpty()) {
                questionGroupRepository.deleteAll(groups);
            }
        }
        log.info("批量软删除独占试题与题组完成: [standaloneIds={}, groupIds={}, deletedQuestionCount={}]",
                standaloneQuestionIds != null ? standaloneQuestionIds.size() : 0,
                groupIds != null ? groupIds.size() : 0,
                deletedCount);
        return deletedCount;
    }

    /**
     * 批量按 ID 加载独立母题视图映射，供试卷编排预览与细目表计算复用
     *
     * @param questionIds 母题 ID 集合
     * @return 母题 ID 到视图对象的映射
     */
    @Transactional(readOnly = true)
    public Map<Long, QuestionBankItemVO> loadQuestionVoMap(Collection<Long> questionIds) {
        if (CollectionUtils.isEmpty(questionIds)) {
            return Collections.emptyMap();
        }
        List<Question> questions = questionRepository.findAllById(questionIds);
        if (questions.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, QuestionGroup> groupMap = loadGroupMap(questions);
        Map<Long, List<Long>> kpIdsByQuestion = loadKnowledgePointIdsMap(questions);
        Map<Long, String> kpNameMap = loadKnowledgePointNameMap(kpIdsByQuestion);
        return questions.stream()
                .collect(Collectors.toMap(
                        Question::getId,
                        q -> toQuestionVo(q, groupMap.get(q.getGroupId()),
                                kpIdsByQuestion.getOrDefault(q.getId(), Collections.emptyList()), kpNameMap),
                        (a, b) -> a
                ));
    }

    /**
     * 批量加载情境题组下属子题 ID 列表（用于列表页高效统计展开后的实际小题数）
     *
     * @param groupIds 题组 ID 集合
     * @return 题组 ID 到子题 ID 列表的映射
     */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> loadGroupSubQuestionIdsMap(Collection<Long> groupIds) {
        if (CollectionUtils.isEmpty(groupIds)) {
            return Collections.emptyMap();
        }
        return questionRepository.findByGroupIdInOrderBySubOrderAsc(groupIds).stream()
                .collect(Collectors.groupingBy(
                        Question::getGroupId,
                        Collectors.mapping(Question::getId, Collectors.toList())
                ));
    }

    /**
     * 批量按 ID 加载情境题组视图映射（含完整有序子题与知识点名称）
     *
     * @param groupIds 题组 ID 集合
     * @return 题组 ID 到视图对象的映射
     */
    @Transactional(readOnly = true)
    public Map<Long, QuestionGroupVO> loadGroupVoMap(Collection<Long> groupIds) {
        if (CollectionUtils.isEmpty(groupIds)) {
            return Collections.emptyMap();
        }
        List<QuestionGroup> groups = questionGroupRepository.findAllById(groupIds);
        if (groups.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Question> allSubQuestions = questionRepository.findByGroupIdInOrderBySubOrderAsc(groupIds);
        Map<Long, List<Long>> kpIdsByQuestion = loadKnowledgePointIdsMap(allSubQuestions);
        Map<Long, String> kpNameMap = loadKnowledgePointNameMap(kpIdsByQuestion);
        Map<Long, List<Question>> subQuestionsByGroup = allSubQuestions.stream()
                .collect(Collectors.groupingBy(Question::getGroupId));

        return groups.stream()
                .collect(Collectors.toMap(
                        QuestionGroup::getId,
                        group -> toGroupVo(group,
                                subQuestionsByGroup.getOrDefault(group.getId(), Collections.emptyList()),
                                kpIdsByQuestion, kpNameMap),
                        (a, b) -> a
                ));
    }

    /**
     * 批量保存情境题组下属子题，未单独指定学科/年级/情境类型/审核状态时继承题组默认属性
     */
    private void saveGroupSubQuestions(QuestionGroup group, List<QuestionSaveDTO> subDtos) {
        if (CollectionUtils.isEmpty(subDtos)) {
            return;
        }
        int order = 1;
        for (QuestionSaveDTO subDto : subDtos) {
            Question sub = new Question();
            sub.setQuestionGroup(group);
            applyQuestionFields(sub, subDto);
            if (sub.getSubject() == null) {
                sub.setSubject(group.getSubject());
            }
            if (sub.getGrade() == null) {
                sub.setGrade(group.getGrade());
            }
            if (sub.getContextType() == null) {
                sub.setContextType(group.getContextType());
            }
            if (sub.getStatus() == null) {
                sub.setStatus(group.getStatus());
            }
            if (subDto.getSubOrder() == null) {
                sub.setSubOrder(order);
            }
            order++;
            Question savedSub = questionRepository.save(sub);
            syncKnowledgePoints(savedSub.getId(), subDto.getKnowledgePointIds());
        }
    }

    private void applyGroupFields(QuestionGroup group, QuestionGroupSaveDTO dto) {
        group.setSubject(dto.getSubject());
        group.setGrade(dto.getGrade());
        group.setTitle(dto.getTitle());
        group.setSharedMaterial(dto.getSharedMaterial());
        group.setContextType(dto.getContextType());
        group.setSourceYear(dto.getSourceYear());
        group.setSourceRegion(dto.getSourceRegion());
        group.setSourcePaperType(dto.getSourcePaperType());
        if (dto.getStatus() != null) {
            group.setStatus(dto.getStatus());
        }
    }

    /**
     * 将题库母题保存参数中的题干、答案解析及多维命题属性拷贝到实体
     */
    private void applyQuestionFields(Question target, QuestionSaveDTO dto) {
        target.setSubOrder(dto.getSubOrder() != null ? dto.getSubOrder() : 0);
        target.setLocalMaterial(dto.getLocalMaterial());
        target.setSubject(dto.getSubject());
        target.setGrade(dto.getGrade());
        target.setQuestionType(dto.getQuestionType());
        target.setStem(dto.getStem());
        target.setOptions(dto.getOptions());
        target.setAnswer(dto.getAnswer());
        target.setScoringRubric(dto.getScoringRubric());
        target.setAnalysis(dto.getAnalysis());
        target.setDifficultyValue(dto.getDifficultyValue());
        target.setDifficultyLevel(dto.getDifficultyLevel());
        target.setCognitiveLevel(dto.getCognitiveLevel());
        target.setThinkingLevel(dto.getThinkingLevel());
        target.setContextType(dto.getContextType());
        target.setCoreCompetencies(dto.getCoreCompetencies());
        target.setRecommendedScore(dto.getRecommendedScore());
        target.setSourceYear(dto.getSourceYear());
        target.setSourceRegion(dto.getSourceRegion());
        target.setSourcePaperType(dto.getSourcePaperType());
        if (dto.getStatus() != null) {
            target.setStatus(dto.getStatus());
        }
    }

    private void syncKnowledgePoints(Long questionId, List<Long> kpIds) {
        if (kpIds == null) {
            return;
        }
        questionKnowledgePointRepository.deleteByIdQuestionId(questionId);
        // 显式 flush 确保旧关联先从数据库与持久化上下文移除，避免保留同一知识点时触发主键冲突
        questionKnowledgePointRepository.flush();
        if (kpIds.isEmpty()) {
            return;
        }
        Set<Long> uniqueKpIds = new LinkedHashSet<>();
        for (Long kpId : kpIds) {
            if (kpId != null) {
                uniqueKpIds.add(kpId);
            }
        }
        List<QuestionKnowledgePoint> links = new ArrayList<>();
        int index = 0;
        for (Long kpId : uniqueKpIds) {
            BigDecimal weight = index == 0 ? BigDecimal.ONE : new BigDecimal("0.50");
            links.add(new QuestionKnowledgePoint(new QuestionKnowledgePointId(questionId, kpId), weight));
            index++;
        }
        if (!links.isEmpty()) {
            questionKnowledgePointRepository.saveAll(links);
        }
    }

    private void validateStatusTransition(ReviewStatus current, ReviewStatus target) {
        if (current == target) {
            return;
        }
        Set<ReviewStatus> allowed = ALLOWED_STATUS_TRANSITIONS.getOrDefault(current, Collections.emptySet());
        if (!allowed.contains(target)) {
            throw new InvalidOperationException("不允许从状态 " + current + " 直接流转至 " + target);
        }
    }

    private String currentReviewer() {
        return authenticationHelper.getCurrentUserName().orElse("system");
    }

    private Question findQuestionOrThrow(Long id) {
        return questionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("题库母题不存在或已被删除"));
    }

    private QuestionGroup findGroupOrThrow(Long id) {
        return questionGroupRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("情境题组不存在或已被删除"));
    }

    private Map<Long, QuestionGroup> loadGroupMap(List<Question> questions) {
        Set<Long> groupIds = questions.stream()
                .map(Question::getGroupId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (groupIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return questionGroupRepository.findAllById(groupIds).stream()
                .collect(Collectors.toMap(QuestionGroup::getId, g -> g, (a, b) -> a));
    }

    private Map<Long, List<Long>> loadKnowledgePointIdsMap(List<Question> questions) {
        if (questions.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> questionIds = questions.stream().map(Question::getId).toList();
        return questionKnowledgePointRepository.findByIdQuestionIdIn(questionIds).stream()
                .collect(Collectors.groupingBy(
                        link -> link.getId().getQuestionId(),
                        Collectors.mapping(link -> link.getId().getKnowledgePointId(), Collectors.toList())
                ));
    }

    private Map<Long, String> loadKnowledgePointNameMap(Map<Long, List<Long>> kpIdsByQuestion) {
        Set<Long> allKpIds = kpIdsByQuestion.values().stream()
                .flatMap(List::stream)
                .collect(Collectors.toSet());
        if (allKpIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return knowledgePointRepository.findAllById(allKpIds).stream()
                .collect(Collectors.toMap(KnowledgePoint::getId, KnowledgePoint::getName, (a, b) -> a));
    }

    /**
     * 将母题实体装配为题库视图对象，补齐所属题组背景材料与关联知识点名称列表
     */
    private QuestionBankItemVO toQuestionVo(Question q,
                                            QuestionGroup group,
                                            List<Long> kpIds,
                                            Map<Long, String> kpNameMap) {
        QuestionBankItemVO vo = new QuestionBankItemVO();
        vo.setId(q.getId());
        vo.setCreateUser(q.getCreateUser());
        vo.setCreateTime(q.getCreateTime());
        vo.setUpdateUser(q.getUpdateUser());
        vo.setUpdateTime(q.getUpdateTime());
        vo.setGroupId(q.getGroupId());
        if (group != null) {
            vo.setGroupTitle(group.getTitle());
            vo.setSharedMaterial(group.getSharedMaterial());
        }
        vo.setSubOrder(q.getSubOrder());
        vo.setLocalMaterial(q.getLocalMaterial());
        vo.setSubject(q.getSubject());
        vo.setGrade(q.getGrade());
        vo.setQuestionType(q.getQuestionType());
        vo.setStem(q.getStem());
        vo.setOptions(q.getOptions());
        vo.setAnswer(q.getAnswer());
        vo.setScoringRubric(q.getScoringRubric());
        vo.setAnalysis(q.getAnalysis());
        vo.setDifficultyValue(q.getDifficultyValue());
        vo.setDifficultyLevel(q.getDifficultyLevel());
        vo.setCognitiveLevel(q.getCognitiveLevel());
        vo.setThinkingLevel(q.getThinkingLevel());
        vo.setContextType(q.getContextType());
        vo.setCoreCompetencies(q.getCoreCompetencies());
        vo.setRecommendedScore(q.getRecommendedScore());
        vo.setSourceYear(q.getSourceYear());
        vo.setSourceRegion(q.getSourceRegion());
        vo.setSourcePaperType(q.getSourcePaperType());
        vo.setStatus(q.getStatus());
        vo.setAiAnnotated(q.getAiAnnotated());
        vo.setReviewedBy(q.getReviewedBy());
        vo.setReviewedTime(q.getReviewedTime());
        vo.setKnowledgePointIds(kpIds);
        vo.setKnowledgePointNames(kpIds.stream()
                .map(kpNameMap::get)
                .filter(Objects::nonNull)
                .toList());
        return vo;
    }

    /**
     * 将情境题组实体及其子题列表装配为题组视图对象
     */
    private QuestionGroupVO toGroupVo(QuestionGroup group,
                                      List<Question> subQuestions,
                                      Map<Long, List<Long>> kpIdsByQuestion,
                                      Map<Long, String> kpNameMap) {
        QuestionGroupVO vo = new QuestionGroupVO();
        vo.setId(group.getId());
        vo.setCreateUser(group.getCreateUser());
        vo.setCreateTime(group.getCreateTime());
        vo.setUpdateUser(group.getUpdateUser());
        vo.setUpdateTime(group.getUpdateTime());
        vo.setSubject(group.getSubject());
        vo.setGrade(group.getGrade());
        vo.setTitle(group.getTitle());
        vo.setSharedMaterial(group.getSharedMaterial());
        vo.setContextType(group.getContextType());
        vo.setSourceYear(group.getSourceYear());
        vo.setSourceRegion(group.getSourceRegion());
        vo.setSourcePaperType(group.getSourcePaperType());
        vo.setStatus(group.getStatus());
        vo.setReviewedBy(group.getReviewedBy());
        vo.setReviewedTime(group.getReviewedTime());
        vo.setSubQuestions(subQuestions.stream()
                .map(sub -> toQuestionVo(sub, group,
                        kpIdsByQuestion.getOrDefault(sub.getId(), Collections.emptyList()), kpNameMap))
                .toList());
        return vo;
    }

    /**
     * 构建题库母题多维度动态查询条件（支持题型、多维标签、独立题过滤、知识点子查询及关键词模糊匹配）
     */
    private Specification<Question> buildQuestionSpecification(QuestionQueryDTO params) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            addCommonDimensionPredicates(predicates, root, cb, params);

            if (params.getQuestionType() != null) {
                predicates.add(cb.equal(root.get("questionType"), params.getQuestionType()));
            }
            if (params.getDifficultyLevel() != null) {
                predicates.add(cb.equal(root.get("difficultyLevel"), params.getDifficultyLevel()));
            }
            if (params.getCognitiveLevel() != null) {
                predicates.add(cb.equal(root.get("cognitiveLevel"), params.getCognitiveLevel()));
            }
            if (params.getThinkingLevel() != null) {
                predicates.add(cb.equal(root.get("thinkingLevel"), params.getThinkingLevel()));
            }
            if (Boolean.TRUE.equals(params.getStandaloneOnly())) {
                predicates.add(cb.isNull(root.get("groupId")));
            }
            if (params.getKnowledgePointId() != null && query != null) {
                Subquery<Long> kpSubquery = query.subquery(Long.class);
                Root<QuestionKnowledgePoint> kpRoot = kpSubquery.from(QuestionKnowledgePoint.class);
                kpSubquery.select(kpRoot.get("id").get("questionId"))
                        .where(cb.equal(kpRoot.get("id").get("knowledgePointId"), params.getKnowledgePointId()));
                predicates.add(root.get("id").in(kpSubquery));
            }
            if (StringUtils.hasText(params.getKeyword())) {
                String pattern = "%" + params.getKeyword().trim().toLowerCase(Locale.ROOT) + "%";
                Join<Question, QuestionGroup> groupJoin = root.join("questionGroup", JoinType.LEFT);
                if (query != null) {
                    query.distinct(true);
                }
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("stem")), pattern),
                        cb.like(cb.lower(root.get("analysis")), pattern),
                        cb.like(cb.lower(groupJoin.get("title")), pattern),
                        cb.like(cb.lower(groupJoin.get("sharedMaterial")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private Specification<QuestionGroup> buildGroupSpecification(QuestionQueryDTO params) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            addCommonDimensionPredicates(predicates, root, cb, params);

            if (StringUtils.hasText(params.getKeyword())) {
                String pattern = "%" + params.getKeyword().trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(root.get("sharedMaterial")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private void addCommonDimensionPredicates(List<Predicate> predicates,
                                              Root<?> root,
                                              jakarta.persistence.criteria.CriteriaBuilder cb,
                                              QuestionQueryDTO params) {
        if (params.getSubject() != null) {
            predicates.add(cb.equal(root.get("subject"), params.getSubject()));
        }
        if (params.getGrade() != null) {
            predicates.add(cb.equal(root.get("grade"), params.getGrade()));
        }
        if (params.getContextType() != null) {
            predicates.add(cb.equal(root.get("contextType"), params.getContextType()));
        }
        if (params.getStatus() != null) {
            predicates.add(cb.equal(root.get("status"), params.getStatus()));
        }
        if (StringUtils.hasText(params.getSourceYear())) {
            predicates.add(cb.equal(root.get("sourceYear"), params.getSourceYear()));
        }
        if (StringUtils.hasText(params.getSourceRegion())) {
            Set<String> matchedRegions = regionService.resolveMatchingRegionValues(params.getSourceRegion());
            if (matchedRegions.size() == 1) {
                predicates.add(cb.equal(root.get("sourceRegion"), matchedRegions.iterator().next()));
            } else if (!matchedRegions.isEmpty()) {
                predicates.add(root.get("sourceRegion").in(matchedRegions));
            }
        }
    }

}
