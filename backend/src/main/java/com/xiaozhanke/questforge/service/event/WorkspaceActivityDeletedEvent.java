package com.xiaozhanke.questforge.service.event;

import com.xiaozhanke.questforge.enums.WorkspaceBizType;

import java.util.Collection;

/**
 * 工作台动态删除联动事件（当导入任务或自组试卷被删除时同步软删对应动态）
 *
 * @param bizType       业务类型
 * @param bizIds        被删除的业务 ID 集合
 * @param actorUsername 操作人用户名
 * @author xiaozhanke
 */
public record WorkspaceActivityDeletedEvent(
        WorkspaceBizType bizType,
        Collection<Long> bizIds,
        String actorUsername
) {
}
