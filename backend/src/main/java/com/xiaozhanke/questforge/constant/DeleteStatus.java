package com.xiaozhanke.questforge.constant;

import lombok.Getter;

/**
 * 删除状态枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum DeleteStatus {

    /**
     * 正常
     */
    NORMAL(0, "正常"),
    /**
     * 已删除
     */
    DELETED(1, "已删除");

    private final Integer code;
    private final String description;

    DeleteStatus(Integer code, String description) {
        this.code = code;
        this.description = description;
    }

}