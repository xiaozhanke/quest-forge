package com.xiaozhanke.questforge.enums;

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
     * 自组试卷
     */
    COMPOSED("COMPOSED", "自组试卷");

    private final String code;
    private final String description;

    PaperSourceType(String code, String description) {
        this.code = code;
        this.description = description;
    }
}
