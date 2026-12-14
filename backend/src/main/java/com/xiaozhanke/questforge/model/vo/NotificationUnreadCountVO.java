package com.xiaozhanke.questforge.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 未读站内消息计数视图对象
 *
 * @author xiaozhanke
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "未读消息计数")
public class NotificationUnreadCountVO {

    @Schema(description = "未读消息总数")
    private long unreadCount;

}
