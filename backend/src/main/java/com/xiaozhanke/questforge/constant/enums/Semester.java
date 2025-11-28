package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 学期枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum Semester {

    /**
     * 第一学期 (上学期)
     */
    FIRST("第一学期"),

    /**
     * 第二学期 (下学期)
     */
    SECOND("第二学期");

    private final String description;

    Semester(String description) {
        this.description = description;
    }

}
