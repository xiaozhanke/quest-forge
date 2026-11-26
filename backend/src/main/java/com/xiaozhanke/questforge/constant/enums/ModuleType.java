package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 课程模块类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum ModuleType {

    /**
     * 必修课程（合格考范围）
     */
    COMPULSORY("COMPULSORY", "必修课程"),

    /**
     * 选择性必修课程（等级考拓展范围）
     */
    ELECTIVE_COMPULSORY("ELECTIVE_COMPULSORY", "选择性必修课程");

    private final String code;
    private final String description;

    ModuleType(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
