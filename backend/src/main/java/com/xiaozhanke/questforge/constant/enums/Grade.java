package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 年级枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum Grade {

    GRADE_10("高一"),
    GRADE_11("高二"),
    GRADE_12("高三");

    private final String description;

    Grade(String description) {
        this.description = description;
    }
}
