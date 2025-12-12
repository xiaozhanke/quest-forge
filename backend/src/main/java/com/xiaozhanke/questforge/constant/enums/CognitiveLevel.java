package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 认知水平（知识点掌握程度）枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum CognitiveLevel {

    /**
     * A级：知道/识记
     */
    REMEMBER("A", "知道/识记"),

    /**
     * B级：理解
     */
    UNDERSTAND("B", "理解"),

    /**
     * C级：掌握/应用
     */
    APPLY("C", "掌握/应用"),

    /**
     * D级：综合运用/分析评价
     */
    ANALYZE("D", "综合运用/分析评价");

    private final String code;
    private final String description;

    CognitiveLevel(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
