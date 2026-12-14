package com.xiaozhanke.questforge.enums;

import lombok.Getter;

/**
 * 历史动态分类筛选枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum ActivityFilterCategory {

    ALL("全部"),
    IMPORT("试卷导入"),
    COMPOSED("自组试卷");

    private final String description;

    ActivityFilterCategory(String description) {
        this.description = description;
    }

}
