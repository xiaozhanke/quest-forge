package com.xiaozhanke.questforge.enums;

import lombok.Getter;

/**
 * 站内消息分类枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum NotificationCategory {

    /**
     * 试卷导入流水线通知
     */
    IMPORT("试卷导入"),

    /**
     * 系统通知
     */
    SYSTEM("系统通知");

    private final String description;

    NotificationCategory(String description) {
        this.description = description;
    }

}
