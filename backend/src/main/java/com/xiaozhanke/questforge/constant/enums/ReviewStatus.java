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

    /**
     * 校验三审三校状态流转是否合法
     *
     * @param target 目标审核状态
     * @return 是否允许流转
     */
    public boolean canTransitionTo(ReviewStatus target) {
        if (target == null) {
            return false;
        }
        if (this == target) {
            return true;
        }
        return switch (this) {
            case DRAFT -> target == PENDING_REVIEW || target == APPROVED;
            case PENDING_REVIEW -> target == DRAFT || target == APPROVED;
            case APPROVED -> target == PENDING_REVIEW || target == PUBLISHED;
            case PUBLISHED -> target == APPROVED;
        };
    }

}
