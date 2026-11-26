package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 考试规格枚举（对标上海普通高中学业水平考试标准）
 *
 * @author xiaozhanke
 */
@Getter
public enum ExamSpec {

    /**
     * 合格性考试（60分钟，100分，难易比 8:1:1）
     */
    QUALIFYING_EXAM("QUALIFYING_EXAM", "合格性考试"),

    /**
     * 等级性考试（60分钟，100分，难易比 7:2:1，目标P值 0.70~0.75）
     */
    GRADING_EXAM("GRADING_EXAM", "等级性考试"),

    /**
     * 自定义测试 / 区校模拟
     */
    CUSTOM("CUSTOM", "自定义考试");

    private final String code;
    private final String description;

    ExamSpec(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
