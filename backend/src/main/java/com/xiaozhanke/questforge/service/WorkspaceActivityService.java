package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.ActivityFilterCategory;
import com.xiaozhanke.questforge.enums.DashboardScope;
import com.xiaozhanke.questforge.enums.WorkspaceActivityType;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.model.entity.PaperImportJob;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import com.xiaozhanke.questforge.model.entity.WorkspaceActivity;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.WorkspaceActivityVO;
import com.xiaozhanke.questforge.repository.PaperImportJobRepository;
import com.xiaozhanke.questforge.repository.PlatformUserRepository;
import com.xiaozhanke.questforge.repository.WorkspaceActivityRepository;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工作台业务动态服务
 * <p>负责单任务原地 Upsert 演进、自组试卷动态写入、删除联动清理，以及支持活跃导入置顶与分类筛选的统一动态查询。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceActivityService {

    private static final Sort DEFAULT_ACTIVITY_SORT = Sort.by(
            Sort.Order.asc("priorityRank"),
            Sort.Order.desc("eventTime"),
            Sort.Order.desc("id")
    );

    private final WorkspaceActivityRepository activityRepository;
    private final PaperImportJobRepository importJobRepository;
    private final PlatformUserRepository platformUserRepository;
    private final AuthenticationHelper authenticationHelper;
    private final ObjectMapper objectMapper;

    /**
     * 按导入任务 ID 原地新增或更新单条工作台动态（每份导入任务始终仅占 1 条记录）
     *
     * @param actorUsername 操作人用户名
     * @param jobId         导入任务 ID
     * @param activityType  动态类型
     * @param title         标题
     * @param description   描述（进行中/待校对/失败为原文件名，已完成为生成试卷名）
     * @param pinned        是否置顶（进行中与待校对为 true，已完成与失败为 false）
     * @param eventTime     排序时间（导入最新状态时间）
     * @param metadata      扩展元数据
     * @return 保存后的动态实体
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public WorkspaceActivity upsertImportActivity(String actorUsername,
                                                  Long jobId,
                                                  WorkspaceActivityType activityType,
                                                  String title,
                                                  String description,
                                                  boolean pinned,
                                                  LocalDateTime eventTime,
                                                  Map<String, Object> metadata) {
        if (jobId == null) {
            return null;
        }
        String safeActor = StringUtils.hasText(actorUsername) ? actorUsername : "system";
        WorkspaceActivity activity = activityRepository
                .findFirstByBizTypeAndBizIdOrderByIdDesc(WorkspaceBizType.IMPORT_JOB, jobId)
                .orElseGet(WorkspaceActivity::new);

        if (activity.getId() == null) {
            activity.setActorUsername(safeActor);
            activity.setBizType(WorkspaceBizType.IMPORT_JOB);
            activity.setBizId(jobId);
        } else if (StringUtils.hasText(actorUsername)) {
            activity.setActorUsername(actorUsername);
        }
        activity.setActivityType(activityType);
        activity.setTitle(title);
        activity.setDescription(description);
        activity.setPriorityRank(pinned ? WorkspaceActivity.PRIORITY_PINNED : WorkspaceActivity.PRIORITY_NORMAL);
        activity.setEventTime(eventTime != null ? eventTime : LocalDateTime.now());
        activity.setMetadataJson(serializeMetadata(metadata));
        return activityRepository.save(activity);
    }

    /**
     * 在独立可写事务中记录一条新建自组试卷动态
     *
     * @param actorUsername 操作人用户名
     * @param activityType  动态类型
     * @param title         标题
     * @param description   描述
     * @param bizType       业务类型
     * @param bizId         业务 ID
     * @param eventTime     排序时间（自组试卷创建时间）
     * @param metadata      扩展元数据
     * @return 保存后的动态实体
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public WorkspaceActivity recordActivity(String actorUsername,
                                            WorkspaceActivityType activityType,
                                            String title,
                                            String description,
                                            WorkspaceBizType bizType,
                                            Long bizId,
                                            LocalDateTime eventTime,
                                            Map<String, Object> metadata) {
        String safeActor = StringUtils.hasText(actorUsername) ? actorUsername : "system";
        WorkspaceActivity activity = new WorkspaceActivity();
        activity.setActorUsername(safeActor);
        activity.setActivityType(activityType);
        activity.setTitle(title);
        activity.setDescription(description);
        activity.setBizType(bizType);
        activity.setBizId(bizId);
        activity.setPriorityRank(WorkspaceActivity.PRIORITY_NORMAL);
        activity.setEventTime(eventTime != null ? eventTime : LocalDateTime.now());
        activity.setMetadataJson(serializeMetadata(metadata));
        return activityRepository.save(activity);
    }

    /**
     * 软删除指定业务对象对应的工作台动态（删除导入任务或自组试卷时联动清理）
     *
     * @param bizType       业务类型
     * @param bizIds        业务 ID 集合
     * @param actorUsername 操作人用户名
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void softDeleteByBiz(WorkspaceBizType bizType, Collection<Long> bizIds, String actorUsername) {
        if (bizType == null || CollectionUtils.isEmpty(bizIds)) {
            return;
        }
        String safeActor = StringUtils.hasText(actorUsername) ? actorUsername : "system";
        activityRepository.softDeleteByBizTypeAndBizIdIn(bizType, bizIds, LocalDateTime.now(), safeActor);
    }

    /**
     * 按视角查询首页近期核心动态列表（活跃导入置顶，其余按业务时间倒序）
     *
     * @param scope    数据视角
     * @param username 当前用户名
     * @param limit    返回条数上限
     * @return 动态视图列表
     */
    @Transactional(readOnly = true)
    public List<WorkspaceActivityVO> listRecent(DashboardScope scope, String username, int limit) {
        Pageable pageable = PageRequest.of(0, Math.max(1, limit), DEFAULT_ACTIVITY_SORT);
        Page<WorkspaceActivity> page = activityRepository.findAll(
                buildSpecification(scope, username, ActivityFilterCategory.ALL), pageable);
        return convertToVos(page.getContent());
    }

    /**
     * 分页查询工作台历史业务动态（按角色自动判定全员/个人视角，支持全部分类/试卷导入/自组试卷筛选）
     *
     * @param category 分类筛选
     * @param pageable 分页参数
     * @return 动态分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<WorkspaceActivityVO> queryPageForCurrentUser(ActivityFilterCategory category, Pageable pageable) {
        String username = authenticationHelper.getCurrentUserName()
                .orElseThrow(() -> new IllegalStateException("用户未认证"));
        DashboardScope scope = authenticationHelper.isTeamOverviewViewer()
                ? DashboardScope.ALL
                : DashboardScope.PERSONAL;
        ActivityFilterCategory safeCategory = category != null ? category : ActivityFilterCategory.ALL;
        Pageable orderedPageable = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                DEFAULT_ACTIVITY_SORT
        );
        Page<WorkspaceActivity> page = activityRepository.findAll(
                buildSpecification(scope, username, safeCategory), orderedPageable);
        return new PageResult<>(convertToVos(page.getContent()), orderedPageable, page.getTotalElements());
    }

    private Specification<WorkspaceActivity> buildSpecification(DashboardScope scope,
                                                                String username,
                                                                ActivityFilterCategory category) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (scope != DashboardScope.ALL) {
                predicates.add(cb.equal(root.get("actorUsername"), username));
            }
            if (category == ActivityFilterCategory.IMPORT) {
                predicates.add(cb.equal(root.get("bizType"), WorkspaceBizType.IMPORT_JOB));
            } else if (category == ActivityFilterCategory.COMPOSED) {
                predicates.add(cb.equal(root.get("bizType"), WorkspaceBizType.PAPER));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private List<WorkspaceActivityVO> convertToVos(List<WorkspaceActivity> entities) {
        if (entities.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> usernames = entities.stream()
                .map(WorkspaceActivity::getActorUsername)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        Map<String, String> nicknameMap = resolveNicknames(usernames);

        Set<Long> importJobIds = entities.stream()
                .filter(item -> item.getBizType() == WorkspaceBizType.IMPORT_JOB && item.getBizId() != null)
                .map(WorkspaceActivity::getBizId)
                .collect(Collectors.toSet());
        Map<Long, PaperImportJob> importJobMap = importJobIds.isEmpty()
                ? Collections.emptyMap()
                : importJobRepository.findAllById(importJobIds).stream()
                .collect(Collectors.toMap(PaperImportJob::getId, job -> job, (left, right) -> left));

        return entities.stream()
                .map(entity -> toVo(
                        entity,
                        nicknameMap.getOrDefault(entity.getActorUsername(), entity.getActorUsername()),
                        entity.getBizType() == WorkspaceBizType.IMPORT_JOB
                                ? importJobMap.get(entity.getBizId())
                                : null
                ))
                .toList();
    }

    private Map<String, String> resolveNicknames(Set<String> usernames) {
        if (usernames.isEmpty()) {
            return Collections.emptyMap();
        }
        return platformUserRepository.findByUsernameIn(usernames).stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(
                        PlatformUser::getUsername,
                        user -> StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername(),
                        (left, right) -> left
                ));
    }

    private WorkspaceActivityVO toVo(WorkspaceActivity entity, String nickname, PaperImportJob importJob) {
        WorkspaceActivityVO vo = new WorkspaceActivityVO();
        vo.setId(entity.getId());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        vo.setCreateUser(entity.getCreateUser());
        vo.setUpdateUser(entity.getUpdateUser());
        vo.setActorUsername(entity.getActorUsername());
        vo.setActorNickname(nickname);
        vo.setActivityType(entity.getActivityType());
        vo.setTitle(entity.getTitle());
        vo.setDescription(entity.getDescription());
        vo.setBizType(entity.getBizType());
        vo.setBizId(entity.getBizId());
        vo.setEventTime(entity.getEventTime() != null ? entity.getEventTime() : entity.getCreateTime());
        vo.setMetadata(parseMetadata(entity.getMetadataJson()));

        if (importJob != null) {
            vo.setImportStatus(importJob.getStatus());
            vo.setImportProgress(importJob.getProgress());
            vo.setFileType(importJob.getFileType());
            vo.setGeneratedPaperId(importJob.getGeneratedPaperId());
            vo.setErrorMessage(importJob.getErrorMessage());
        }
        return vo;
    }

    private String serializeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JacksonException ex) {
            log.warn("序列化动态元数据失败，降级为空对象: {}", ex.getMessage());
            return "{}";
        }
    }

    private Map<String, Object> parseMetadata(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(rawJson, new TypeReference<Map<String, Object>>() {
            });
        } catch (JacksonException ex) {
            log.debug("反序列化动态元数据失败: {}", ex.getMessage());
            return Collections.emptyMap();
        }
    }

}
