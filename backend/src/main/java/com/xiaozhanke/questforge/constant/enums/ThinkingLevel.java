package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 思维层级枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum ThinkingLevel {

    /**
     * Level 1: 形象思维与操作思维 (低阶)
     */
    LEVEL_1("LEVEL_1", "形象思维与操作思维"),

    /**
     * Level 2: 逻辑思维与批判性思维 (中阶)
     */
    LEVEL_2("LEVEL_2", "逻辑思维与批判性思维"),

    /**
     * Level 3: 创造性思维与系统思维 (高阶)
     */
    LEVEL_3("LEVEL_3", "创造性思维与系统思维");

    private final String code;
    private final String description;

    ThinkingLevel(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
