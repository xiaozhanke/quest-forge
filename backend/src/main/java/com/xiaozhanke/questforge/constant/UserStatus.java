package com.xiaozhanke.questforge.constant;

import lombok.Getter;

/**
 * 用户状态枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum UserStatus {

    /**
     * 正常
     */
    ENABLED("正常"),
    /**
     * 停用
     */
    DISABLED("停用"),
    /**
     * 锁定
     */
    LOCKED("锁定");

    private final String description;

    UserStatus(String description) {
        this.description = description;
    }

}
