package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 试题状态枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum QuestionStatus {

    /**
     * 处理中
     */
    PROCESSING("PROCESSING", "处理中"),

    /**
     * 待校对
     */
    PENDING_REVIEW("PENDING_REVIEW", "待校对"),

    /**
     * 已入库
     */
    PUBLISHED("PUBLISHED", "已入库");

    private final String code;
    private final String description;

    QuestionStatus(String code, String description) {
        this.code = code;
        this.description = description;
    }

}