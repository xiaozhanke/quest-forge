package com.xiaozhanke.questforge.enums;

import lombok.Getter;

/**
 * 试卷类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum PaperType {

    /**
     * 真题
     */
    REAL("真题"),

    /**
     * 模拟考试
     */
    MOCK("模拟考试"),

    /**
     * 一模考试
     */
    MOCK_1("一模考试"),

    /**
     * 二模考试
     */
    MOCK_2("二模考试"),

    /**
     * 三模考试
     */
    MOCK_3("三模考试"),

    /**
     * 联考
     */
    JOINT("联考"),

    /**
     * 期末
     */
    FINAL("期末"),

    /**
     * 期中
     */
    MIDTERM("期中"),

    /**
     * 月考
     */
    MONTHLY("月考"),

    /**
     * 单元测试
     */
    UNIT("单元测试"),

    /**
     * 同步
     */
    SYNC("同步"),

    /**
     * 学业考试
     */
    ACADEMIC("学业考试"),

    /**
     * 开学考
     */
    START("开学考"),

    /**
     * 合格性考试
     */
    QUALIFYING_EXAM("合格性考试"),

    /**
     * 等级性考试
     */
    GRADING_EXAM("等级性考试");

    private final String description;

    PaperType(String description) {
        this.description = description;
    }
}
