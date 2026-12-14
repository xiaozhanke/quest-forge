package com.xiaozhanke.questforge.service.event;

import com.xiaozhanke.questforge.enums.WorkspaceActivityType;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;

import java.util.Map;

/**
 * 工作台业务动态领域事件
 *
 * @param actorUsername 操作人用户名
 * @param activityType  动态类型
 * @param title         动态标题
 * @param description   动态描述
 * @param bizType       关联业务类型
 * @param bizId         关联业务 ID
 * @param metadata      扩展上下文元数据
 * @author xiaozhanke
 */
public record WorkspaceActivityEvent(
        String actorUsername,
        WorkspaceActivityType activityType,
        String title,
        String description,
        WorkspaceBizType bizType,
        Long bizId,
        Map<String, Object> metadata
) {
}
