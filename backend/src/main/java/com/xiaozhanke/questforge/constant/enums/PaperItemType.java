package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 试卷编排项类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum PaperItemType {

    /**
     * 引用独立母题
     */
    STANDALONE("STANDALONE", "独立题"),

    /**
     * 整组引用情境题组
     */
    GROUP("GROUP", "情境题组");

    private final String code;
    private final String description;

    PaperItemType(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
