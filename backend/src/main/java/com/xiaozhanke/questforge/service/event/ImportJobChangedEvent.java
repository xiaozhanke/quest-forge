package com.xiaozhanke.questforge.service.event;

import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.enums.ImportJobStatus;

import java.time.LocalDateTime;

/**
 * 试卷导入任务状态/进度实时变更事件（用于驱动用户级 SSE 与工作台单条动态演进）
 *
 * @param jobId            导入任务 ID
 * @param ownerUsername    任务创建人用户名
 * @param fileName         原文件名
 * @param fileType         文件类型
 * @param status           最新状态
 * @param progress         最新进度百分比
 * @param errorMessage     错误信息（非失败时可为空）
 * @param generatedPaperId 生成试卷 ID（未完成时可为空）
 * @param createTime       任务创建时间
 * @param updateTime       任务更新时间
 * @param stateChanged     是否发生状态迁移（true 时同步 Upsert 工作台动态；false 仅推 SSE 实时进度条）
 * @param notifyUser       是否向任务创建人落库站内通知（待校对/完成/非取消失败时为 true）
 * @param manualCancel     是否由用户手动取消（手动取消不发失败站内告警）
 * @author xiaozhanke
 */
public record ImportJobChangedEvent(
        Long jobId,
        String ownerUsername,
        String fileName,
        ImportFileType fileType,
        ImportJobStatus status,
        Integer progress,
        String errorMessage,
        Long generatedPaperId,
        LocalDateTime createTime,
        LocalDateTime updateTime,
        boolean stateChanged,
        boolean notifyUser,
        boolean manualCancel
) {
}
