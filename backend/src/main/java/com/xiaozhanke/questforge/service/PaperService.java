package com.xiaozhanke.questforge.service;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.enums.ReviewStatus;
import com.xiaozhanke.questforge.enums.WorkspaceActivityType;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.service.event.WorkspaceActivityDeletedEvent;
import com.xiaozhanke.questforge.service.event.WorkspaceActivityEvent;
import org.springframework.context.ApplicationEventPublisher;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.dto.PaperItemsSaveDTO;
import com.xiaozhanke.questforge.model.dto.PaperItemsSaveDTO.ItemSaveDTO;
import com.xiaozhanke.questforge.model.dto.PaperItemsSaveDTO.SectionSaveDTO;
import com.xiaozhanke.questforge.model.dto.ReviewStatusUpdateDTO;
import com.xiaozhanke.questforge.model.dto.SubItemOverrideDTO;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperItem;
import com.xiaozhanke.questforge.model.entity.PaperImportJob;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;
import com.xiaozhanke.questforge.model.entity.PaperSection;
import com.xiaozhanke.questforge.model.mapper.PaperMapper;
import com.xiaozhanke.questforge.model.mapper.PaperQuestionMapper;
import com.xiaozhanke.questforge.model.mapper.PaperSectionMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.PaperDeleteResultVO;
import com.xiaozhanke.questforge.model.vo.PaperItemVO;
import com.xiaozhanke.questforge.model.vo.PaperQuestionVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupVO;
import com.xiaozhanke.questforge.repository.PaperImportJobRepository;
import com.xiaozhanke.questforge.repository.PaperItemRepository;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 试卷服务类
 * <p>负责试卷创建、分页与详情查询、三审三校流转、新版大题/编排项保存与删除。</p>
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
    private final PaperItemRepository paperItemRepository;
    private final PaperImportJobRepository paperImportJobRepository;
    private final PaperMapper paperMapper;
    private final PaperQuestionMapper paperQuestionMapper;
    private final PaperSectionMapper paperSectionMapper;
    private final FileStorageService fileStorageService;
    private final QuestionBankService questionBankService;
    private final RegionService regionService;
    private final AuthenticationHelper authenticationHelper;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 手动创建试卷（支持直接从试题篮传入大题栏目与编排项）
     *
     * @param dto 创建参数
     * @return 试卷信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO createPaper(PaperDTO dto) {
        Paper paper = paperMapper.dtoToEntity(dto);
        if (paper.getStatus() == null) {
            paper.setStatus(ReviewStatus.DRAFT);
        }
        Paper saved = paperRepository.save(paper);
        log.info("创建试卷成功: [paperId={}, title={}]", saved.getId(), saved.getTitle());
        if (saved.getSourceType() == PaperSourceType.COMPOSED) {
            publishPaperActivity(saved, WorkspaceActivityType.PAPER_CREATED, "新建组卷",
                    StringUtils.hasText(saved.getTitle()) ? saved.getTitle() : "未命名试卷");
        }

        if (dto.getSections() != null || dto.getItems() != null) {
            PaperItemsSaveDTO composition = new PaperItemsSaveDTO();
            composition.setSections(dto.getSections());
            composition.setItems(dto.getItems());
            savePaperComposition(saved.getId(), composition);
            return queryPaper(saved.getId());
        }
        return paperMapper.entityToVo(saved);
    }

    /**
     * 上传原卷文件并生成试卷基础记录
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
        paper.setStatus(ReviewStatus.PUBLISHED);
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
            List<PaperItem> pageItems = paperItemRepository.findByPaperIdIn(paperIds);
            Map<Long, List<PaperItem>> itemsByPaperId = pageItems.stream()
                    .collect(Collectors.groupingBy(PaperItem::getPaperId));
            Set<Long> groupIds = pageItems.stream()
                    .filter(i -> i.getItemType() == PaperItemType.GROUP && i.getGroupId() != null)
                    .map(PaperItem::getGroupId)
                    .collect(Collectors.toSet());
            Map<Long, List<Long>> groupSubIdsMap = questionBankService.loadGroupSubQuestionIdsMap(groupIds);
            Map<Long, Long> legacyCountMap = paperQuestionRepository.findAllByPaperIdIn(paperIds).stream()
                    .collect(Collectors.groupingBy(PaperQuestion::getPaperId, Collectors.counting()));

            for (PaperVO vo : paperList) {
                List<PaperItem> paperItems = itemsByPaperId.get(vo.getId());
                if (!CollectionUtils.isEmpty(paperItems)) {
                    vo.setQuestionCount(countExpandedPaperItems(paperItems, groupSubIdsMap));
                } else {
                    vo.setQuestionCount(legacyCountMap.getOrDefault(vo.getId(), 0L).intValue());
                }
            }
        }

        return new PageResult<>(paperList, pageable, page.getTotalElements());
    }

    /**
     * 查询试卷详情（优先组装新版 PaperItem 并兼容旧版 PaperQuestion）
     *
     * @param id 试卷 ID
     * @return 试卷详情
     */
    @Transactional(readOnly = true)
    public PaperVO queryPaper(Long id) {
        Paper paper = getPaper(id);
        PaperVO vo = paperMapper.entityToVo(paper);

        List<PaperSection> sectionEntities = paperSectionRepository.findByPaperIdOrderBySortOrderAsc(id);
        List<PaperSectionVO> sections = paperSectionMapper.entityListToVoList(sectionEntities);

        List<PaperItem> itemEntities = paperItemRepository.findByPaperIdOrderBySortOrderAsc(id);
        List<PaperItemVO> items = assemblePaperItemVos(itemEntities, sectionEntities);

        List<PaperQuestionVO> questions =
                paperQuestionMapper.entityListToVoList(paperQuestionRepository.findByPaperIdOrderBySortOrderAsc(id));

        vo.setSections(sections);
        vo.setItems(items);
        vo.setQuestions(questions);
        vo.setQuestionCount(!items.isEmpty() ? countExpandedQuestions(items) : questions.size());

        return vo;
    }

    /**
     * 试卷三审三校状态流转
     *
     * @param id  试卷 ID
     * @param dto 状态流转请求
     * @return 更新后的试卷详情
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO updatePaperStatus(Long id, ReviewStatusUpdateDTO dto) {
        Paper paper = getPaper(id);
        ReviewStatus currentStatus = paper.getStatus() != null ? paper.getStatus() : ReviewStatus.DRAFT;
        ReviewStatus targetStatus = dto.getStatus();
        if (!currentStatus.canTransitionTo(targetStatus)) {
            throw new InvalidOperationException("不允许从状态 " + currentStatus + " 直接流转至 " + targetStatus);
        }

        String reviewer = authenticationHelper != null
                ? authenticationHelper.getCurrentUserName().orElse("system")
                : "system";
        paper.setStatus(targetStatus);
        paperRepository.save(paper);

        log.info("试卷三审三校状态流转完成: [paperId={}, from={}, to={}, reviewer={}, time={}, comment={}]",
                id, currentStatus, targetStatus, reviewer, LocalDateTime.now(), dto.getComment());
        return queryPaper(id);
    }

    /**
     * 获取试卷结构化编排详情（大题栏目与编排项）
     *
     * @param id 试卷 ID
     * @return 试卷编排总览
     */
    @Transactional(readOnly = true)
    public PaperCompositionVO getPaperComposition(Long id) {
        Paper paper = getPaper(id);
        List<PaperSection> sectionEntities = paperSectionRepository.findByPaperIdOrderBySortOrderAsc(id);
        List<PaperItem> itemEntities = paperItemRepository.findByPaperIdOrderBySortOrderAsc(id);

        PaperCompositionVO vo = new PaperCompositionVO();
        vo.setPaperId(paper.getId());
        vo.setTitle(paper.getTitle());
        vo.setSubject(paper.getSubject());
        vo.setGrade(paper.getGrade());
        vo.setPaperType(paper.getPaperType());
        vo.setSourceType(paper.getSourceType());
        vo.setStatus(paper.getStatus());
        vo.setRegion(paper.getRegion());
        vo.setExamNotice(paper.getExamNotice());
        vo.setFullScore(paper.getFullScore());
        vo.setDuration(paper.getDuration());
        vo.setSections(paperSectionMapper.entityListToVoList(sectionEntities));
        vo.setItems(assemblePaperItemVos(itemEntities, sectionEntities));
        return vo;
    }

    /**
     * 保存/重排试卷大题栏目与编排项（支持独立母题与情境题组及子问分值微调）
     *
     * @param id  试卷 ID
     * @param dto 编排保存请求
     * @return 保存后的试卷编排总览
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperCompositionVO savePaperComposition(Long id, PaperItemsSaveDTO dto) {
        Paper paper = getPaper(id);
        assertPaperEditableForCompose(paper);
        PaperItemsSaveDTO payload = dto != null ? dto : new PaperItemsSaveDTO();

        if (StringUtils.hasText(payload.getTitle())) {
            paper.setTitle(payload.getTitle().trim());
        }
        if (payload.getRegion() != null) {
            paper.setRegion(StringUtils.hasText(payload.getRegion()) ? payload.getRegion().trim() : null);
        }
        if (payload.getExamNotice() != null) {
            paper.setExamNotice(StringUtils.hasText(payload.getExamNotice()) ? payload.getExamNotice().trim() : null);
        }
        if (payload.getFullScore() != null) {
            paper.setFullScore(payload.getFullScore());
        }
        if (payload.getDuration() != null) {
            paper.setDuration(payload.getDuration());
        }
        paperRepository.save(paper);

        // 先删除旧编排项（避免外键依赖 section_id 阻断栏目清理）
        List<PaperItem> existingItems = paperItemRepository.findByPaperIdOrderBySortOrderAsc(id);
        if (!existingItems.isEmpty()) {
            paperItemRepository.deleteAll(existingItems);
            paperItemRepository.flush();
        }

        SectionMappingResult sectionMapping = rebuildOrKeepSections(id, payload.getSections());
        persistPaperItems(id, payload.getItems(), sectionMapping);

        log.info("保存试卷编排成功: [paperId={}, sectionCount={}, itemCount={}]",
                id, sectionMapping.sections().size(),
                payload.getItems() != null ? payload.getItems().size() : 0);
        return getPaperComposition(id);
    }

    /**
     * 深拷贝一份已有试卷为可编辑的自组草稿卷（用于基于历史上传原卷或已归档卷二次改编）
     *
     * @param sourcePaperId 源试卷 ID
     * @param customTitle   可选新标题，未传时默认在原标题后追加“（副本）”
     * @return 新创建的试卷详情
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO clonePaper(Long sourcePaperId, String customTitle) {
        Paper source = getPaper(sourcePaperId);

        Paper copy = new Paper();
        String baseTitle;
        if (StringUtils.hasText(customTitle)) {
            baseTitle = customTitle.trim();
        } else if (StringUtils.hasText(source.getTitle())) {
            baseTitle = source.getTitle().trim() + "（副本）";
        } else {
            baseTitle = "未命名试卷（副本）";
        }
        copy.setTitle(baseTitle);
        copy.setSubject(source.getSubject());
        copy.setGrade(source.getGrade());
        copy.setYear(source.getYear());
        copy.setSemester(source.getSemester());
        copy.setRegion(source.getRegion());
        copy.setPaperType(source.getPaperType());
        copy.setFullScore(source.getFullScore());
        copy.setDuration(source.getDuration());
        copy.setBlueprintConfig(source.getBlueprintConfig());
        copy.setExamNotice(source.getExamNotice());
        copy.setSourceType(PaperSourceType.COMPOSED);
        copy.setStatus(ReviewStatus.DRAFT);
        copy.setFileId(null);

        Paper savedCopy = paperRepository.save(copy);

        List<PaperSection> sourceSections = paperSectionRepository.findByPaperIdOrderBySortOrderAsc(sourcePaperId);
        Map<Long, Long> sectionIdMap = new HashMap<>();
        for (PaperSection sec : sourceSections) {
            PaperSection clonedSec = new PaperSection();
            clonedSec.setPaperId(savedCopy.getId());
            clonedSec.setName(sec.getName());
            clonedSec.setMaterial(sec.getMaterial());
            clonedSec.setSortOrder(sec.getSortOrder());
            PaperSection savedSec = paperSectionRepository.save(clonedSec);
            sectionIdMap.put(sec.getId(), savedSec.getId());
        }

        List<PaperItem> sourceItems = paperItemRepository.findByPaperIdOrderBySortOrderAsc(sourcePaperId);
        if (!sourceItems.isEmpty()) {
            List<PaperItem> clonedItems = new ArrayList<>(sourceItems.size());
            for (PaperItem item : sourceItems) {
                PaperItem clonedItem = new PaperItem();
                clonedItem.setPaperId(savedCopy.getId());
                clonedItem.setSectionId(item.getSectionId() != null ? sectionIdMap.get(item.getSectionId()) : null);
                clonedItem.setItemType(item.getItemType());
                clonedItem.setQuestionId(item.getQuestionId());
                clonedItem.setGroupId(item.getGroupId());
                clonedItem.setDisplayNo(item.getDisplayNo());
                clonedItem.setScore(item.getScore());
                clonedItem.setSortOrder(item.getSortOrder());
                clonedItem.setSubItemOverrides(item.getSubItemOverrides());
                clonedItem.setOverrideTitle(item.getOverrideTitle());
                clonedItem.setOverrideSharedMaterial(item.getOverrideSharedMaterial());
                clonedItems.add(clonedItem);
            }
            paperItemRepository.saveAll(clonedItems);
        }

        log.info("深拷贝试卷成功: [sourcePaperId={}, newPaperId={}, title={}, sectionCount={}, itemCount={}]",
                sourcePaperId, savedCopy.getId(), savedCopy.getTitle(), sourceSections.size(), sourceItems.size());
        return queryPaper(savedCopy.getId());
    }

    private void publishPaperActivity(Paper paper, WorkspaceActivityType type, String title, String description) {
        if (eventPublisher == null || paper == null || paper.getId() == null) {
            return;
        }
        String actor = authenticationHelper != null
                ? authenticationHelper.getCurrentUserName().orElse("system")
                : "system";
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("paperId", String.valueOf(paper.getId()));
        metadata.put("paperTitle", paper.getTitle() != null ? paper.getTitle() : "");
        if (paper.getSubject() != null) {
            metadata.put("subject", paper.getSubject().name());
        }
        eventPublisher.publishEvent(new WorkspaceActivityEvent(
                actor,
                type,
                title,
                description,
                WorkspaceBizType.PAPER,
                paper.getId(),
                metadata
        ));
    }

    /**
     * 校验试卷是否允许在组卷工坊直接修改编排（上传原卷与已发布归档卷处于只读保护态）
     */
    private void assertPaperEditableForCompose(Paper paper) {
        if (paper.getSourceType() == PaperSourceType.UPLOAD) {
            throw new InvalidOperationException("历史上传原卷已归档，不支持直接修改编排，请先另存为新组卷");
        }
        if (paper.getStatus() == ReviewStatus.PUBLISHED) {
            throw new InvalidOperationException("已发布归档的试卷不支持直接修改编排，请先另存为新组卷");
        }
    }

    /**
     * 更新试卷基础信息
     *
     * @param id  试卷 ID
     * @param dto 更新参数
     * @return 更新后的试卷信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperVO updatePaper(Long id, PaperDTO dto) {
        Paper paper = getPaper(id);
        paperMapper.replaceEntityFromDto(dto, paper);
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
     * 删除试卷（默认保留题库关联试题）
     *
     * @param id 试卷 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deletePaper(Long id) {
        deletePaper(id, false);
    }

    /**
     * 删除试卷，支持可选连带清理仅属于上传导入试卷的独占关联试题
     *
     * @param id              试卷 ID
     * @param deleteQuestions 是否连带删除仅属于上传试卷的独占关联试题（被其他试卷引用的试题将自动保留）
     * @return 删除结果统计
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperDeleteResultVO deletePaper(Long id, boolean deleteQuestions) {
        if (id == null) {
            return PaperDeleteResultVO.builder().build();
        }
        return deletePapers(List.of(id), deleteQuestions);
    }

    /**
     * 批量删除试卷（默认保留题库关联试题）
     *
     * @param ids 试卷 ID 列表
     */
    @Transactional(rollbackFor = Exception.class)
    public void deletePapers(List<Long> ids) {
        deletePapers(ids, false);
    }

    /**
     * 批量删除试卷，支持可选连带清理仅属于上传导入试卷的独占关联试题
     *
     * <p>安全守卫：仅对 {@link PaperSourceType#UPLOAD} 来源的试卷执行关联试题清理，
     * 自组试卷永远不删题库母题；且任何仍被其他未删除试卷引用的试题/题组均自动保留。</p>
     *
     * @param ids             试卷 ID 列表
     * @param deleteQuestions 是否连带删除上传试卷的独占关联试题
     * @return 删除结果统计
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperDeleteResultVO deletePapers(List<Long> ids, boolean deleteQuestions) {
        if (CollectionUtils.isEmpty(ids)) {
            return PaperDeleteResultVO.builder().build();
        }
        List<Long> targetIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (targetIds.isEmpty()) {
            return PaperDeleteResultVO.builder().build();
        }

        List<Paper> targetPapers = paperRepository.findAllById(targetIds);
        Set<Long> uploadPaperIds = targetPapers.stream()
                .filter(p -> p.getSourceType() == PaperSourceType.UPLOAD)
                .map(Paper::getId)
                .collect(Collectors.toSet());

        List<PaperItem> items = paperItemRepository.findByPaperIdIn(targetIds);
        Set<Long> candidateQuestionIds = new LinkedHashSet<>();
        Set<Long> candidateGroupIds = new LinkedHashSet<>();
        if (deleteQuestions && !uploadPaperIds.isEmpty()) {
            collectUploadCandidates(items, uploadPaperIds, candidateQuestionIds, candidateGroupIds);
        }

        if (!items.isEmpty()) {
            paperItemRepository.deleteAll(items);
            paperItemRepository.flush();
        }
        paperQuestionRepository.deleteByPaperIdIn(targetIds);
        paperSectionRepository.deleteByPaperIdIn(targetIds);
        paperRepository.deleteAllById(targetIds);
        clearImportJobPaperLinks(targetIds);
        if (eventPublisher != null) {
            String actor = authenticationHelper != null
                    ? authenticationHelper.getCurrentUserName().orElse("system")
                    : "system";
            eventPublisher.publishEvent(new WorkspaceActivityDeletedEvent(
                    WorkspaceBizType.PAPER, targetIds, actor
            ));
        }

        int deletedQuestionCount = 0;
        int preservedSharedCount = 0;
        if (deleteQuestions && (!candidateQuestionIds.isEmpty() || !candidateGroupIds.isEmpty())) {
            int[] cleanupCounts = cleanupExclusiveQuestions(targetIds, candidateQuestionIds, candidateGroupIds);
            deletedQuestionCount = cleanupCounts[0];
            preservedSharedCount = cleanupCounts[1];
        }

        int deletedPaperCount = !targetPapers.isEmpty() ? targetPapers.size() : targetIds.size();
        log.info("删除试卷完成: [paperCount={}, ids={}, deleteQuestions={}, deletedQuestionCount={}, preservedSharedCount={}]",
                deletedPaperCount, targetIds, deleteQuestions, deletedQuestionCount, preservedSharedCount);
        return PaperDeleteResultVO.builder()
                .deletedPaperCount(deletedPaperCount)
                .deletedQuestionCount(deletedQuestionCount)
                .preservedSharedQuestionCount(preservedSharedCount)
                .build();
    }

    private void collectUploadCandidates(List<PaperItem> items,
                                         Set<Long> uploadPaperIds,
                                         Set<Long> candidateQuestionIds,
                                         Set<Long> candidateGroupIds) {
        for (PaperItem item : items) {
            if (!uploadPaperIds.contains(item.getPaperId())) {
                continue;
            }
            if (item.getItemType() == PaperItemType.STANDALONE && item.getQuestionId() != null) {
                candidateQuestionIds.add(item.getQuestionId());
            } else if (item.getItemType() == PaperItemType.GROUP && item.getGroupId() != null) {
                candidateGroupIds.add(item.getGroupId());
            }
        }
    }

    private void clearImportJobPaperLinks(List<Long> deletedPaperIds) {
        List<PaperImportJob> relatedJobs = paperImportJobRepository.findByGeneratedPaperIdIn(deletedPaperIds);
        if (CollectionUtils.isEmpty(relatedJobs)) {
            return;
        }
        for (PaperImportJob job : relatedJobs) {
            job.setGeneratedPaperId(null);
        }
        paperImportJobRepository.saveAll(relatedJobs);
    }

    private int[] cleanupExclusiveQuestions(List<Long> excludedPaperIds,
                                            Set<Long> candidateQuestionIds,
                                            Set<Long> candidateGroupIds) {
        Set<Long> referencedQuestionIds = candidateQuestionIds.isEmpty()
                ? Collections.emptySet()
                : paperItemRepository.findByQuestionIdInAndPaperIdNotIn(candidateQuestionIds, excludedPaperIds).stream()
                        .map(PaperItem::getQuestionId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());

        Set<Long> referencedGroupIds = candidateGroupIds.isEmpty()
                ? Collections.emptySet()
                : paperItemRepository.findByGroupIdInAndPaperIdNotIn(candidateGroupIds, excludedPaperIds).stream()
                        .map(PaperItem::getGroupId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());

        Set<Long> orphanQuestionIds = new LinkedHashSet<>(candidateQuestionIds);
        orphanQuestionIds.removeAll(referencedQuestionIds);

        Set<Long> orphanGroupIds = new LinkedHashSet<>(candidateGroupIds);
        orphanGroupIds.removeAll(referencedGroupIds);

        int deletedQuestionCount = questionBankService.deleteQuestionsAndGroups(orphanQuestionIds, orphanGroupIds);
        int preservedSharedCount = referencedQuestionIds.size() + countSubQuestionsInGroups(referencedGroupIds);
        return new int[]{deletedQuestionCount, preservedSharedCount};
    }

    private int countSubQuestionsInGroups(Set<Long> groupIds) {
        if (CollectionUtils.isEmpty(groupIds)) {
            return 0;
        }
        Map<Long, List<Long>> subIdsMap = questionBankService.loadGroupSubQuestionIdsMap(groupIds);
        int total = 0;
        for (Long groupId : groupIds) {
            List<Long> subIds = subIdsMap.get(groupId);
            total += CollectionUtils.isEmpty(subIds) ? 1 : subIds.size();
        }
        return total;
    }

    /**
     * 解析 PaperItem 的 subItemOverrides JSON 字符串（兼容对象与数字简写格式）
     *
     * @param rawJson 原始 JSON
     * @return 子问微调映射
     */
    public Map<String, SubItemOverrideDTO> parseSubItemOverrides(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            return Collections.emptyMap();
        }
        try {
            Map<String, Object> rawMap = objectMapper.readValue(
                    rawJson, new TypeReference<LinkedHashMap<String, Object>>() {
                    }
            );
            Map<String, SubItemOverrideDTO> result = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : rawMap.entrySet()) {
                SubItemOverrideDTO parsed = convertOverrideEntry(entry.getValue());
                if (parsed != null) {
                    result.put(entry.getKey(), parsed);
                }
            }
            return result;
        } catch (JacksonException ex) {
            log.warn("解析 subItemOverrides JSON 失败，将忽略微调配置: [error={}]", ex.getMessage());
            return Collections.emptyMap();
        }
    }

    private SubItemOverrideDTO convertOverrideEntry(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number num) {
            return new SubItemOverrideDTO(new BigDecimal(num.toString()), Boolean.FALSE);
        }
        return objectMapper.convertValue(value, SubItemOverrideDTO.class);
    }

    /**
     * 当请求携带大题栏目列表时重建栏目并维护旧 ID 与新 ID 映射；若为 null 则保留既有栏目
     */
    private SectionMappingResult rebuildOrKeepSections(Long paperId, List<SectionSaveDTO> sectionDtos) {
        List<PaperSection> existingSections = paperSectionRepository.findByPaperIdOrderBySortOrderAsc(paperId);
        if (sectionDtos == null) {
            Set<Long> validIds = existingSections.stream().map(PaperSection::getId).collect(Collectors.toSet());
            Map<Long, Long> identityMap = existingSections.stream()
                    .collect(Collectors.toMap(PaperSection::getId, PaperSection::getId));
            return new SectionMappingResult(existingSections, identityMap, validIds);
        }

        if (!existingSections.isEmpty()) {
            paperSectionRepository.deleteAll(existingSections);
            paperSectionRepository.flush();
        }

        List<PaperSection> savedSections = new ArrayList<>();
        Map<Long, Long> oldIdToNewId = new HashMap<>();
        int index = 0;
        for (SectionSaveDTO sectionDto : sectionDtos) {
            PaperSection section = new PaperSection();
            section.setPaperId(paperId);
            section.setName(StringUtils.hasText(sectionDto.getName()) ? sectionDto.getName().trim() : "未命名大题");
            section.setMaterial(sectionDto.getMaterial());
            section.setSortOrder(sectionDto.getSortOrder() != null ? sectionDto.getSortOrder() : index + 1);
            PaperSection saved = paperSectionRepository.save(section);
            savedSections.add(saved);
            if (sectionDto.getId() != null) {
                oldIdToNewId.put(sectionDto.getId(), saved.getId());
            }
            index++;
        }
        Set<Long> validIds = savedSections.stream().map(PaperSection::getId).collect(Collectors.toSet());
        return new SectionMappingResult(savedSections, oldIdToNewId, validIds);
    }

    /**
     * 批量校验并持久化试卷编排项（独立单题与情境题组）
     */
    private void persistPaperItems(Long paperId, List<ItemSaveDTO> itemDtos, SectionMappingResult sectionMapping) {
        if (CollectionUtils.isEmpty(itemDtos)) {
            return;
        }

        Set<Long> questionIds = itemDtos.stream()
                .filter(item -> item.getItemType() == PaperItemType.STANDALONE && item.getQuestionId() != null)
                .map(ItemSaveDTO::getQuestionId)
                .collect(Collectors.toSet());
        Set<Long> groupIds = itemDtos.stream()
                .filter(item -> item.getItemType() == PaperItemType.GROUP && item.getGroupId() != null)
                .map(ItemSaveDTO::getGroupId)
                .collect(Collectors.toSet());

        Map<Long, QuestionBankItemVO> questionMap = questionBankService.loadQuestionVoMap(questionIds);
        Map<Long, QuestionGroupVO> groupMap = questionBankService.loadGroupVoMap(groupIds);

        List<PaperItem> toSave = new ArrayList<>();
        int order = 1;
        for (ItemSaveDTO dto : itemDtos) {
            PaperItem entity = buildPaperItemEntity(paperId, dto, order++, sectionMapping, questionMap, groupMap);
            toSave.add(entity);
        }
        paperItemRepository.saveAll(toSave);
    }

    /**
     * 根据保存 DTO 构建单个试卷编排项实体，绑定所属栏目并解析或汇总分值
     */
    private PaperItem buildPaperItemEntity(Long paperId,
                                           ItemSaveDTO dto,
                                           int defaultOrder,
                                           SectionMappingResult sectionMapping,
                                           Map<Long, QuestionBankItemVO> questionMap,
                                           Map<Long, QuestionGroupVO> groupMap) {
        PaperItem item = new PaperItem();
        item.setPaperId(paperId);
        item.setSectionId(resolveTargetSectionId(dto, sectionMapping));
        item.setItemType(dto.getItemType());
        item.setDisplayNo(StringUtils.hasText(dto.getDisplayNo())
                ? dto.getDisplayNo().trim()
                : String.valueOf(defaultOrder));
        item.setSortOrder(dto.getSortOrder() != null ? dto.getSortOrder() : defaultOrder);
        item.setSubItemOverrides(serializeOverrides(dto.getSubItemOverrides()));
        item.setOverrideTitle(StringUtils.hasText(dto.getOverrideTitle()) ? dto.getOverrideTitle().trim() : null);
        item.setOverrideSharedMaterial(StringUtils.hasText(dto.getOverrideSharedMaterial())
                ? dto.getOverrideSharedMaterial().trim()
                : null);

        if (dto.getItemType() == PaperItemType.STANDALONE) {
            if (dto.getQuestionId() == null) {
                throw new InvalidOperationException("独立题编排项必须指定 questionId");
            }
            QuestionBankItemVO questionVo = questionMap.get(dto.getQuestionId());
            if (questionVo == null) {
                throw new ResourceNotFoundException("引用的母题不存在: " + dto.getQuestionId());
            }
            item.setQuestionId(dto.getQuestionId());
            item.setScore(dto.getScore() != null ? dto.getScore() : questionVo.getRecommendedScore());
        } else {
            if (dto.getGroupId() == null) {
                throw new InvalidOperationException("情境题组编排项必须指定 groupId");
            }
            QuestionGroupVO groupVo = groupMap.get(dto.getGroupId());
            if (groupVo == null) {
                throw new ResourceNotFoundException("引用的情境题组不存在: " + dto.getGroupId());
            }
            item.setGroupId(dto.getGroupId());
            item.setScore(dto.getScore() != null
                    ? dto.getScore()
                    : sumGroupScore(groupVo, dto.getSubItemOverrides()));
        }
        return item;
    }

    private Long resolveTargetSectionId(ItemSaveDTO dto, SectionMappingResult sectionMapping) {
        List<PaperSection> sections = sectionMapping.sections();
        if (dto.getSectionIndex() != null
                && dto.getSectionIndex() >= 0
                && dto.getSectionIndex() < sections.size()) {
            return sections.get(dto.getSectionIndex()).getId();
        }
        if (dto.getSectionId() != null) {
            Long mapped = sectionMapping.oldIdToNewId().get(dto.getSectionId());
            if (mapped != null) {
                return mapped;
            }
            if (sectionMapping.validIds().contains(dto.getSectionId())) {
                return dto.getSectionId();
            }
        }
        return null;
    }

    private BigDecimal sumGroupScore(QuestionGroupVO groupVo, Map<String, SubItemOverrideDTO> overrides) {
        if (CollectionUtils.isEmpty(groupVo.getSubQuestions())) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (QuestionBankItemVO sub : groupVo.getSubQuestions()) {
            SubItemOverrideDTO override = SubItemOverrideDTO.resolveFor(
                    overrides, sub.getOriginalSubQuestionId(), sub.getId());
            if (override != null && Boolean.TRUE.equals(override.getHidden())) {
                continue;
            }
            BigDecimal subScore = override != null && override.getScore() != null
                    ? override.getScore()
                    : sub.getRecommendedScore();
            if (subScore != null) {
                total = total.add(subScore);
            }
        }
        return total;
    }

    private String serializeOverrides(Map<String, SubItemOverrideDTO> overrides) {
        if (CollectionUtils.isEmpty(overrides)) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(overrides);
        } catch (JacksonException ex) {
            throw new BusinessException("序列化子题微调配置失败", ex);
        }
    }

    /**
     * 将试卷编排项实体批量装配为视图对象，关联补全栏目名称、母题详情或情境题组详情
     */
    private List<PaperItemVO> assemblePaperItemVos(List<PaperItem> items, List<PaperSection> sections) {
        if (CollectionUtils.isEmpty(items)) {
            return Collections.emptyList();
        }
        Map<Long, String> sectionNameMap = sections.stream()
                .collect(Collectors.toMap(PaperSection::getId,
                        s -> s.getName() != null ? s.getName() : "", (a, b) -> a));

        List<Map<String, SubItemOverrideDTO>> parsedOverridesList = new ArrayList<>(items.size());
        Set<Long> questionIds = new LinkedHashSet<>();
        Set<Long> groupIds = new LinkedHashSet<>();
        for (PaperItem item : items) {
            Map<String, SubItemOverrideDTO> parsedOverrides = parseSubItemOverrides(item.getSubItemOverrides());
            parsedOverridesList.add(parsedOverrides);
            if (item.getItemType() == PaperItemType.STANDALONE && item.getQuestionId() != null) {
                questionIds.add(item.getQuestionId());
            } else if (item.getItemType() == PaperItemType.GROUP && item.getGroupId() != null) {
                groupIds.add(item.getGroupId());
                if (!CollectionUtils.isEmpty(parsedOverrides)) {
                    for (SubItemOverrideDTO ov : parsedOverrides.values()) {
                        if (ov != null && ov.getReplacementQuestionId() != null) {
                            questionIds.add(ov.getReplacementQuestionId());
                        }
                    }
                }
            }
        }

        Map<Long, QuestionBankItemVO> questionVoMap = questionBankService.loadQuestionVoMap(questionIds);
        Map<Long, QuestionGroupVO> groupVoMap = questionBankService.loadGroupVoMap(groupIds);

        List<PaperItemVO> result = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            PaperItem entity = items.get(i);
            Map<String, SubItemOverrideDTO> parsedOverrides = parsedOverridesList.get(i);
            PaperItemVO vo = new PaperItemVO();
            vo.setId(entity.getId());
            vo.setCreateUser(entity.getCreateUser());
            vo.setCreateTime(entity.getCreateTime());
            vo.setUpdateUser(entity.getUpdateUser());
            vo.setUpdateTime(entity.getUpdateTime());
            vo.setPaperId(entity.getPaperId());
            vo.setSectionId(entity.getSectionId());
            vo.setSectionName(entity.getSectionId() != null ? sectionNameMap.get(entity.getSectionId()) : null);
            vo.setItemType(entity.getItemType());
            vo.setQuestionId(entity.getQuestionId());
            vo.setGroupId(entity.getGroupId());
            vo.setDisplayNo(entity.getDisplayNo());
            vo.setScore(entity.getScore());
            vo.setSortOrder(entity.getSortOrder());
            vo.setSubItemOverrides(parsedOverrides);
            vo.setOverrideTitle(entity.getOverrideTitle());
            vo.setOverrideSharedMaterial(entity.getOverrideSharedMaterial());
            if (entity.getItemType() == PaperItemType.STANDALONE && entity.getQuestionId() != null) {
                vo.setQuestion(questionVoMap.get(entity.getQuestionId()));
            } else if (entity.getItemType() == PaperItemType.GROUP && entity.getGroupId() != null) {
                vo.setGroup(applyGroupItemOverrides(
                        groupVoMap.get(entity.getGroupId()),
                        entity.getOverrideTitle(),
                        entity.getOverrideSharedMaterial(),
                        parsedOverrides,
                        questionVoMap));
            }
            result.add(vo);
        }
        return result;
    }

    /**
     * 为情境题组编排项应用本卷级标题/开篇材料覆写与单小题写时替换（不污染共享缓存对象）
     */
    private QuestionGroupVO applyGroupItemOverrides(QuestionGroupVO sourceGroup,
                                                    String overrideTitle,
                                                    String overrideSharedMaterial,
                                                    Map<String, SubItemOverrideDTO> overrides,
                                                    Map<Long, QuestionBankItemVO> questionVoMap) {
        if (sourceGroup == null) {
            return null;
        }
        boolean hasTextOverride = StringUtils.hasText(overrideTitle) || StringUtils.hasText(overrideSharedMaterial);
        boolean hasSubReplacement = !CollectionUtils.isEmpty(overrides)
                && overrides.values().stream().anyMatch(ov -> ov != null && ov.getReplacementQuestionId() != null);
        if (!hasTextOverride && !hasSubReplacement) {
            return sourceGroup;
        }

        QuestionGroupVO copyGroup = new QuestionGroupVO();
        BeanUtils.copyProperties(sourceGroup, copyGroup);
        if (StringUtils.hasText(overrideTitle)) {
            copyGroup.setTitle(overrideTitle);
        }
        if (StringUtils.hasText(overrideSharedMaterial)) {
            copyGroup.setSharedMaterial(overrideSharedMaterial);
        }

        List<QuestionBankItemVO> sourceSubs = sourceGroup.getSubQuestions();
        if (!CollectionUtils.isEmpty(sourceSubs)) {
            List<QuestionBankItemVO> mergedSubs = new ArrayList<>(sourceSubs.size());
            for (QuestionBankItemVO origSub : sourceSubs) {
                SubItemOverrideDTO ov = overrides != null ? overrides.get(String.valueOf(origSub.getId())) : null;
                QuestionBankItemVO replacement = ov != null && ov.getReplacementQuestionId() != null
                        ? questionVoMap.get(ov.getReplacementQuestionId())
                        : null;
                if (replacement != null) {
                    QuestionBankItemVO replacedCopy = new QuestionBankItemVO();
                    BeanUtils.copyProperties(replacement, replacedCopy);
                    replacedCopy.setOriginalSubQuestionId(origSub.getId());
                    replacedCopy.setSubOrder(origSub.getSubOrder());
                    mergedSubs.add(replacedCopy);
                } else {
                    mergedSubs.add(origSub);
                }
            }
            copyGroup.setSubQuestions(mergedSubs);
        }
        return copyGroup;
    }

    private int countExpandedPaperItems(List<PaperItem> items, Map<Long, List<Long>> groupSubIdsMap) {
        int count = 0;
        for (PaperItem item : items) {
            if (item.getItemType() == PaperItemType.STANDALONE) {
                count++;
                continue;
            }
            List<Long> subIds = item.getGroupId() != null ? groupSubIdsMap.get(item.getGroupId()) : null;
            if (!CollectionUtils.isEmpty(subIds)) {
                Map<String, SubItemOverrideDTO> overrides = parseSubItemOverrides(item.getSubItemOverrides());
                int visibleSubs = 0;
                for (Long subId : subIds) {
                    SubItemOverrideDTO override = overrides != null ? overrides.get(String.valueOf(subId)) : null;
                    if (override == null || !Boolean.TRUE.equals(override.getHidden())) {
                        visibleSubs++;
                    }
                }
                count += visibleSubs;
            } else {
                count++;
            }
        }
        return count;
    }

    private int countExpandedQuestions(List<PaperItemVO> items) {
        int count = 0;
        for (PaperItemVO item : items) {
            if (item.getItemType() == PaperItemType.STANDALONE) {
                count++;
                continue;
            }
            if (item.getGroup() != null && !CollectionUtils.isEmpty(item.getGroup().getSubQuestions())) {
                Map<String, SubItemOverrideDTO> overrides = item.getSubItemOverrides();
                int visibleSubs = 0;
                for (QuestionBankItemVO sub : item.getGroup().getSubQuestions()) {
                    SubItemOverrideDTO override = SubItemOverrideDTO.resolveFor(
                            overrides, sub.getOriginalSubQuestionId(), sub.getId());
                    if (override == null || !Boolean.TRUE.equals(override.getHidden())) {
                        visibleSubs++;
                    }
                }
                count += visibleSubs;
            } else {
                count++;
            }
        }
        return count;
    }

    private Paper getPaper(Long id) {
        return paperRepository.findById(id)
                .orElseThrow(() -> {
                    log.warn("查询试卷失败，ID 不存在: [paperId={}]", id);
                    return new ResourceNotFoundException("试卷不存在或已被删除");
                });
    }

    /**
     * 根据查询参数动态构建试卷 JPA Specification 多条件过滤条件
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
                Set<String> matchedRegions = regionService.resolveMatchingRegionValues(params.getRegion());
                if (matchedRegions.size() == 1) {
                    predicateList.add(criteriaBuilder.equal(root.get("region"), matchedRegions.iterator().next()));
                } else if (!matchedRegions.isEmpty()) {
                    predicateList.add(root.get("region").in(matchedRegions));
                }
            }
            if (params.getPaperType() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("paperType"), params.getPaperType()));
            }
            if (params.getSourceType() != null) {
                if (params.getSourceType() == PaperSourceType.COMPOSED) {
                    predicateList.add(root.get("sourceType").in(
                            List.of(PaperSourceType.COMPOSED, PaperSourceType.GENERATED)));
                } else {
                    predicateList.add(criteriaBuilder.equal(root.get("sourceType"), params.getSourceType()));
                }
            }
            if (params.getExcludeSourceType() != null) {
                predicateList.add(criteriaBuilder.notEqual(root.get("sourceType"), params.getExcludeSourceType()));
            }
            if (params.getStatus() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("status"), params.getStatus()));
            }

            return criteriaBuilder.and(predicateList.toArray(new Predicate[0]));
        };
    }

    private record SectionMappingResult(
            List<PaperSection> sections,
            Map<Long, Long> oldIdToNewId,
            Set<Long> validIds) {
    }

}
