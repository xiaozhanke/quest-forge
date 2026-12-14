package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.enums.NotificationCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 站内消息分页查询参数
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "站内消息查询条件")
public class NotificationQueryDTO {

    @Schema(description = "是否仅看未读消息")
    private Boolean unreadOnly;

    @Schema(description = "按消息分类筛选")
    private NotificationCategory category;

}
