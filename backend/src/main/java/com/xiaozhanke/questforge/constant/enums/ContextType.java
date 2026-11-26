package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 试题背景情境类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum ContextType {

    /**
     * 纯学科情境
     */
    PURE_DISCIPLINE("PURE_DISCIPLINE", "纯学科情境"),

    /**
     * 个人生活情境
     */
    PERSONAL_LIFE("PERSONAL_LIFE", "个人生活情境"),

    /**
     * 社会生产情境
     */
    SOCIAL_PRODUCTION("SOCIAL_PRODUCTION", "社会生产情境"),

    /**
     * 学术科研前沿情境
     */
    ACADEMIC_FRONTIER("ACADEMIC_FRONTIER", "学术科研前沿情境");

    private final String code;
    private final String description;

    ContextType(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
