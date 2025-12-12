package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 年级枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum Grade {

    /**
     * 高一
     */
    GRADE_10("高一"),

    /**
     * 高二
     */
    GRADE_11("高二"),

    /**
     * 高三
     */
    GRADE_12("高三");

    private final String description;

    Grade(String description) {
        this.description = description;
    }

}
