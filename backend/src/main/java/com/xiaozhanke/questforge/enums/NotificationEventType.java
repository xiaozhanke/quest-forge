package com.xiaozhanke.questforge.enums;

import lombok.Getter;

/**
 * 站内消息事件类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum NotificationEventType {

    /**
     * 试卷 OCR 解析完成，等待人工校对
     */
    IMPORT_MD_READY("解析完成待校对"),

    /**
     * AI 结构化拆题入库完成
     */
    IMPORT_COMPLETED("AI 拆题完成"),

    /**
     * 试卷导入或拆题失败
     */
    IMPORT_FAILED("导入处理失败"),

    /**
     * 系统提醒
     */
    SYSTEM_NOTICE("系统通知");

    private final String description;

    NotificationEventType(String description) {
        this.description = description;
    }

}
