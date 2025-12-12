package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 难度等级枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum DifficultyLevel {

    /**
     * 容易题 (P >= 0.75)
     */
    EASY("EASY", "容易题"),

    /**
     * 中等题 (0.45 < P < 0.75)
     */
    MEDIUM("MEDIUM", "中等题"),

    /**
     * 较难题 (P <= 0.45)
     */
    HARD("HARD", "较难题");

    private final String code;
    private final String description;

    DifficultyLevel(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
