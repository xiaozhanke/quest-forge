package com.xiaozhanke.questforge.constant;

import lombok.Getter;

/**
 * 删除状态枚举
 *
 * @author xiaozhanke
 */
public enum DeleteStatus {

    NORMAL(0, "正常"),
    DELETED(1, "已删除");

    @Getter
    private final Integer code;
    @Getter
    private final String description;

    DeleteStatus(Integer code, String description) {
        this.code = code;
        this.description = description;
    }

}