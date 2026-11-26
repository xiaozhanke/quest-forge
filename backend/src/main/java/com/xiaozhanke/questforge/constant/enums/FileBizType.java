package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 文件业务用途分类枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum FileBizType {

    /**
     * 试卷原始上传文件
     */
    PAPER_SOURCE("PAPER_SOURCE", "试卷原文件"),

    /**
     * 试题内嵌插图
     */
    QUESTION_IMAGE("QUESTION_IMAGE", "试题插图"),

    /**
     * 排版导出交付文件
     */
    EXPORT_DOC("EXPORT_DOC", "导出文档");

    private final String code;
    private final String description;

    FileBizType(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
