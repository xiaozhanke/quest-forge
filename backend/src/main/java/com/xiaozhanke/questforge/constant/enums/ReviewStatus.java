package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 试题与试卷“三审三校”审核状态枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum ReviewStatus {

    /**
     * 草稿 / 待校对
     */
    DRAFT("DRAFT", "草稿"),

    /**
     * 待审核（含 AI 预标注待确认）
     */
    PENDING_REVIEW("PENDING_REVIEW", "待审核"),

    /**
     * 已审核入库
     */
    APPROVED("APPROVED", "已审核"),

    /**
     * 已发布归档
     */
    PUBLISHED("PUBLISHED", "已发布");

    private final String code;
    private final String description;

    ReviewStatus(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
