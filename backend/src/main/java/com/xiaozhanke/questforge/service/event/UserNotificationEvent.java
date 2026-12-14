package com.xiaozhanke.questforge.service.event;

import com.xiaozhanke.questforge.enums.NotificationCategory;
import com.xiaozhanke.questforge.enums.NotificationEventType;
import com.xiaozhanke.questforge.enums.NotificationLevel;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;

import java.util.Map;

/**
 * 站内消息通知发送事件
 *
 * @param recipientUsername 接收人用户名
 * @param category          消息分类
 * @param eventType         通知事件类型
 * @param level             重要级别
 * @param title             标题
 * @param content           正文内容
 * @param bizType           关联业务类型
 * @param bizId             关联业务 ID
 * @param metadata          扩展元数据
 * @author xiaozhanke
 */
public record UserNotificationEvent(
        String recipientUsername,
        NotificationCategory category,
        NotificationEventType eventType,
        NotificationLevel level,
        String title,
        String content,
        WorkspaceBizType bizType,
        Long bizId,
        Map<String, Object> metadata
) {
}
