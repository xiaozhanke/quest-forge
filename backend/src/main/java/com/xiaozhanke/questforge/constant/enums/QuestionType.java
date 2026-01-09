package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 试题类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum QuestionType {

    /**
     * 单选题
     */
    SINGLE_CHOICE("SINGLE_CHOICE", "单选题"),

    /**
     * 多选题
     */
    MULTIPLE_CHOICE("MULTIPLE_CHOICE", "多选题"),

    /**
     * 判断题
     */
    TRUE_FALSE("TRUE_FALSE", "判断题"),

    /**
     * 填空题
     */
    FILL_IN_THE_BLANK("FILL_IN_THE_BLANK", "填空题"),

    /**
     * 编号选填
     */
    NUMBER_SELECTION("NUMBER_SELECTION", "编号选填"),

    /**
     * 问答题
     */
    ESSAY("ESSAY", "问答题"),

    /**
     * 复合题
     */
    COMPOSITE("COMPOSITE", "复合题");

    private final String code;
    private final String description;

    QuestionType(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
