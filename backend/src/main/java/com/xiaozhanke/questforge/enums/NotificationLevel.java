package com.xiaozhanke.questforge.enums;

import lombok.Getter;

/**
 * 站内消息重要级别枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum NotificationLevel {

    INFO("信息"),
    SUCCESS("成功"),
    WARNING("提醒"),
    ERROR("异常");

    private final String description;

    NotificationLevel(String description) {
        this.description = description;
    }

}
