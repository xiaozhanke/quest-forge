package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.enums.NotificationCategory;
import com.xiaozhanke.questforge.enums.NotificationEventType;
import com.xiaozhanke.questforge.enums.NotificationLevel;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 站内消息通知实体类
 * <p>严格按接收人用户名隔离，记录异步导入完成/失败与系统级提醒的持久化状态与已读生命周期。</p>
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE user_notification SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(name = "user_notification", indexes = {
        @Index(name = "idx_notification_recipient_read_time",
                columnList = "recipient_username, is_read, deleted, create_time"),
        @Index(name = "idx_notification_recipient_del_time",
                columnList = "recipient_username, deleted, create_time"),
        @Index(name = "idx_notification_biz", columnList = "biz_type, biz_id")
})
@Comment("站内消息通知表")
public class UserNotification extends BaseEntity {

    @Comment("消息接收人用户名")
    @Column(name = "recipient_username", nullable = false, length = 64)
    private String recipientUsername;

    @Comment("消息分类")
    @Column(nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private NotificationCategory category = NotificationCategory.IMPORT;

    @Comment("通知事件类型")
    @Column(name = "event_type", nullable = false, length = 64)
    @Enumerated(EnumType.STRING)
    private NotificationEventType eventType;

    @Comment("重要级别")
    @Column(nullable = false, length = 16)
    @Enumerated(EnumType.STRING)
    private NotificationLevel level = NotificationLevel.INFO;

    @Comment("消息标题")
    @Column(nullable = false, length = 160)
    private String title;

    @Comment("消息正文内容")
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Comment("关联业务对象类型")
    @Column(name = "biz_type", length = 32)
    @Enumerated(EnumType.STRING)
    private WorkspaceBizType bizType;

    @Comment("关联业务对象 ID")
    @Column(name = "biz_id")
    private Long bizId;

    @Comment("扩展上下文元数据 (JSONB)")
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", nullable = false, columnDefinition = "jsonb")
    private String metadataJson = "{}";

    @Comment("是否已读")
    @Column(name = "is_read", nullable = false)
    private Boolean isRead = Boolean.FALSE;

    @Comment("已读时间")
    @Column(name = "read_time")
    private LocalDateTime readTime;

}
