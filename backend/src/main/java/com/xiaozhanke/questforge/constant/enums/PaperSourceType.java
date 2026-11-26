package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 试卷来源类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum PaperSourceType {

    /**
     * 上传原卷
     */
    UPLOAD("UPLOAD", "上传原卷"),

    /**
     * 智能组卷
     */
    GENERATED("GENERATED", "智能组卷"),

    /**
     * 工坊细目表组卷
     */
    COMPOSED("COMPOSED", "细目表组卷");

    private final String code;
    private final String description;

    PaperSourceType(String code, String description) {
        this.code = code;
        this.description = description;
    }
}
