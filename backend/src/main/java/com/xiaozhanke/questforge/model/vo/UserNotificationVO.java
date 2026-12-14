package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.enums.NotificationCategory;
import com.xiaozhanke.questforge.enums.NotificationEventType;
import com.xiaozhanke.questforge.enums.NotificationLevel;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 站内消息通知视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "站内消息通知")
public class UserNotificationVO extends BaseVO {

    @Schema(description = "消息分类")
    private NotificationCategory category;

    @Schema(description = "通知事件类型")
    private NotificationEventType eventType;

    @Schema(description = "消息重要级别")
    private NotificationLevel level;

    @Schema(description = "消息标题")
    private String title;

    @Schema(description = "消息正文内容")
    private String content;

    @Schema(description = "关联业务类型")
    private WorkspaceBizType bizType;

    @Schema(description = "关联业务 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long bizId;

    @Schema(description = "扩展上下文元数据")
    private Map<String, Object> metadata;

    @Schema(description = "是否已读")
    private Boolean isRead;

    @Schema(description = "已读时间")
    private LocalDateTime readTime;

}
