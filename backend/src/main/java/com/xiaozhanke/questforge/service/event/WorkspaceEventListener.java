package com.xiaozhanke.questforge.service.event;

import com.xiaozhanke.questforge.enums.ImportJobStatus;
import com.xiaozhanke.questforge.enums.NotificationCategory;
import com.xiaozhanke.questforge.enums.NotificationEventType;
import com.xiaozhanke.questforge.enums.NotificationLevel;
import com.xiaozhanke.questforge.enums.WorkspaceActivityType;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.repository.PaperItemRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.service.NotificationService;
import com.xiaozhanke.questforge.service.WorkspaceActivityService;
import com.xiaozhanke.questforge.service.notification.NotificationSseBroker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工作台与消息中心领域事件监听器
 * <p>在主业务事务提交后（或无事务异步线程中）解耦完成单任务动态 Upsert 演进、自组试卷动态落库、
 * 删除联动清理、个人站内信落库与 SSE 精准分流推送。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkspaceEventListener {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final NotificationService notificationService;
    private final WorkspaceActivityService activityService;
    private final NotificationSseBroker sseBroker;
    private final PaperRepository paperRepository;
    private final PaperItemRepository paperItemRepository;

    /**
     * 处理自组试卷新建动态事件：落盘动态并通知归属人及在线管理员/教研员刷新工作台
     *
     * @param event 业务动态事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onWorkspaceActivity(WorkspaceActivityEvent event) {
        try {
            activityService.recordActivity(
                    event.actorUsername(),
                    event.activityType(),
                    event.title(),
                    event.description(),
                    event.bizType(),
                    event.bizId(),
                    LocalDateTime.now(),
                    event.metadata()
            );
            sseBroker.sendToUserAndTeamViewers(
                    event.actorUsername(),
                    "dashboard_refresh",
                    Map.of(
                            "reason", event.activityType().name(),
                            "bizType", event.bizType() != null ? event.bizType().name() : "",
                            "bizId", event.bizId() != null ? String.valueOf(event.bizId()) : ""
                    )
            );
        } catch (RuntimeException ex) {
            log.warn("处理工作台动态事件失败（已隔离不影响主业务）: [type={}, error={}]",
                    event.activityType(), ex.getMessage());
        }
    }

    /**
     * 处理业务对象删除联动事件：同步软删关联工作台动态并通知工作台静默刷新
     *
     * @param event 删除联动事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onWorkspaceActivityDeleted(WorkspaceActivityDeletedEvent event) {
        try {
            activityService.softDeleteByBiz(event.bizType(), event.bizIds(), event.actorUsername());
            sseBroker.sendToUserAndTeamViewers(
                    event.actorUsername(),
                    "dashboard_refresh",
                    Map.of("reason", "DELETED_" + event.bizType().name())
            );
        } catch (RuntimeException ex) {
            log.warn("处理动态删除联动事件失败（已隔离不影响主业务）: [bizType={}, error={}]",
                    event.bizType(), ex.getMessage());
        }
    }

    /**
     * 处理直接站内消息事件：落盘消息并定向推送给接收人
     *
     * @param event 站内消息事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onUserNotification(UserNotificationEvent event) {
        try {
            notificationService.createAndPush(
                    event.recipientUsername(),
                    event.category(),
                    event.eventType(),
                    event.level(),
                    event.title(),
                    event.content(),
                    event.bizType(),
                    event.bizId(),
                    event.metadata()
            );
        } catch (RuntimeException ex) {
            log.warn("处理站内消息事件失败（已隔离不影响主业务）: [recipient={}, type={}, error={}]",
                    event.recipientUsername(), event.eventType(), ex.getMessage());
        }
    }

    /**
     * 处理导入任务进度与状态迁移事件：
     * 1. 实时推送 import_job_update 给创建人及在线管理员/教研员；
     * 2. 当发生状态迁移时，按 jobId 原地 Upsert 工作台单条动态；
     * 3. 当进入 MD_REVIEW / COMPLETED / FAILED（非手动取消）时，向上传者本人落库并推送站内通知。
     *
     * @param event 导入任务变更事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onImportJobChanged(ImportJobChangedEvent event) {
        try {
            Map<String, Object> jobPayload = buildImportJobPayload(event);
            sseBroker.sendToUserAndTeamViewers(event.ownerUsername(), "import_job_update", jobPayload);

            if (event.stateChanged()) {
                upsertImportActivity(event);
                notifyDashboardRefresh(event.ownerUsername(), "IMPORT_" + event.status().name());
            }
            if (event.notifyUser()) {
                dispatchUserNotification(event);
            }
        } catch (RuntimeException ex) {
            log.warn("处理导入任务变更事件失败（已隔离不影响主业务）: [jobId={}, status={}, error={}]",
                    event.jobId(), event.status(), ex.getMessage());
        }
    }

    private void upsertImportActivity(ImportJobChangedEvent event) {
        String displayName = StringUtils.hasText(event.fileName())
                ? event.fileName()
                : "导入任务 #" + event.jobId();
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("jobId", String.valueOf(event.jobId()));
        meta.put("fileName", displayName);
        if (event.fileType() != null) {
            meta.put("fileType", event.fileType().name());
        }
        if (event.generatedPaperId() != null) {
            meta.put("paperId", String.valueOf(event.generatedPaperId()));
        }
        if (StringUtils.hasText(event.errorMessage())) {
            meta.put("errorMessage", truncate(event.errorMessage().trim(), 120));
        }

        WorkspaceActivityType activityType;
        String title;
        String description;
        boolean pinned;

        switch (event.status()) {
            case MD_REVIEW -> {
                activityType = WorkspaceActivityType.IMPORT_MD_READY;
                title = "待人工校对";
                description = displayName;
                pinned = true;
            }
            case COMPLETED -> {
                String paperTitle = resolvePaperTitle(event.generatedPaperId(), displayName);
                meta.put("paperTitle", paperTitle);
                activityType = WorkspaceActivityType.IMPORT_COMPLETED;
                title = "AI 拆题完成";
                description = paperTitle;
                pinned = false;
            }
            case FAILED -> {
                activityType = WorkspaceActivityType.IMPORT_FAILED;
                title = event.manualCancel() ? "导入已取消" : "试卷导入失败";
                description = displayName;
                pinned = false;
            }
            case AI_STRUCTURING -> {
                activityType = WorkspaceActivityType.IMPORT_IN_PROGRESS;
                title = "AI 拆题中";
                description = displayName;
                pinned = true;
            }
            default -> {
                activityType = WorkspaceActivityType.IMPORT_IN_PROGRESS;
                title = "试卷解析中";
                description = displayName;
                pinned = true;
            }
        }

        LocalDateTime eventTime = event.updateTime() != null ? event.updateTime() : LocalDateTime.now();
        activityService.upsertImportActivity(
                event.ownerUsername(),
                event.jobId(),
                activityType,
                title,
                description,
                pinned,
                eventTime,
                meta
        );
    }

    private void dispatchUserNotification(ImportJobChangedEvent event) {
        String displayName = StringUtils.hasText(event.fileName())
                ? event.fileName()
                : "试卷任务 #" + event.jobId();

        if (event.status() == ImportJobStatus.MD_REVIEW) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("jobId", String.valueOf(event.jobId()));
            meta.put("fileName", displayName);
            String desc = displayName + " 已完成图文识别，请前往核对公式与排版后触发 AI 拆题";
            notificationService.createAndPush(
                    event.ownerUsername(),
                    NotificationCategory.IMPORT,
                    NotificationEventType.IMPORT_MD_READY,
                    NotificationLevel.INFO,
                    "试卷解析完成，等待校对",
                    desc,
                    WorkspaceBizType.IMPORT_JOB,
                    event.jobId(),
                    meta
            );
            return;
        }

        if (event.status() == ImportJobStatus.COMPLETED) {
            String paperTitle = resolvePaperTitle(event.generatedPaperId(), displayName);
            int itemCount = countPaperItems(event.generatedPaperId());
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("jobId", String.valueOf(event.jobId()));
            meta.put("fileName", displayName);
            if (event.generatedPaperId() != null) {
                meta.put("paperId", String.valueOf(event.generatedPaperId()));
            }
            meta.put("paperTitle", paperTitle);
            meta.put("itemCount", itemCount);

            String countSuffix = itemCount > 0 ? "（共 " + itemCount + " 项试题/题组）" : "";
            String desc = "《" + paperTitle + "》已完成 AI 结构化拆题并入库" + countSuffix;
            WorkspaceBizType targetBizType = event.generatedPaperId() != null
                    ? WorkspaceBizType.PAPER
                    : WorkspaceBizType.IMPORT_JOB;
            Long targetBizId = event.generatedPaperId() != null ? event.generatedPaperId() : event.jobId();
            notificationService.createAndPush(
                    event.ownerUsername(),
                    NotificationCategory.IMPORT,
                    NotificationEventType.IMPORT_COMPLETED,
                    NotificationLevel.SUCCESS,
                    "AI 结构化拆题完成",
                    desc,
                    targetBizType,
                    targetBizId,
                    meta
            );
            return;
        }

        if (event.status() == ImportJobStatus.FAILED && !event.manualCancel()) {
            String errSummary = StringUtils.hasText(event.errorMessage())
                    ? truncate(event.errorMessage().trim(), 120)
                    : "处理过程中发生未知异常";
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("jobId", String.valueOf(event.jobId()));
            meta.put("fileName", displayName);
            meta.put("errorMessage", errSummary);

            notificationService.createAndPush(
                    event.ownerUsername(),
                    NotificationCategory.IMPORT,
                    NotificationEventType.IMPORT_FAILED,
                    NotificationLevel.ERROR,
                    "试卷导入处理失败",
                    displayName + " 处理失败：" + errSummary,
                    WorkspaceBizType.IMPORT_JOB,
                    event.jobId(),
                    meta
            );
        }
    }

    private void notifyDashboardRefresh(String ownerUsername, String reason) {
        sseBroker.sendToUserAndTeamViewers(
                ownerUsername,
                "dashboard_refresh",
                Map.of("reason", reason)
        );
    }

    private Map<String, Object> buildImportJobPayload(ImportJobChangedEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", String.valueOf(event.jobId()));
        payload.put("fileName", event.fileName() != null ? event.fileName() : "");
        payload.put("fileType", event.fileType() != null ? event.fileType().name() : "");
        payload.put("status", event.status() != null ? event.status().name() : "");
        payload.put("progress", event.progress() != null ? event.progress() : 0);
        payload.put("errorMessage", event.errorMessage() != null ? event.errorMessage() : "");
        payload.put("generatedPaperId", event.generatedPaperId() != null ? String.valueOf(event.generatedPaperId()) : "");
        payload.put("createUser", event.ownerUsername() != null ? event.ownerUsername() : "");
        payload.put("createTime", event.createTime() != null ? event.createTime().format(DATE_TIME_FORMATTER) : "");
        payload.put("updateTime", event.updateTime() != null ? event.updateTime().format(DATE_TIME_FORMATTER) : "");
        return payload;
    }

    private String resolvePaperTitle(Long paperId, String fallback) {
        if (paperId == null) {
            return fallback;
        }
        return paperRepository.findById(paperId)
                .map(Paper::getTitle)
                .filter(StringUtils::hasText)
                .orElse(fallback);
    }

    private int countPaperItems(Long paperId) {
        if (paperId == null) {
            return 0;
        }
        return paperItemRepository.findByPaperIdOrderBySortOrderAsc(paperId).size();
    }

    private String truncate(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...";
    }

}
