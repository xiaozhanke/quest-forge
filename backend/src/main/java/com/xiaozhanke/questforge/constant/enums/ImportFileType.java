package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 支持导入的试卷原文件类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum ImportFileType {

    /**
     * PDF 文档
     */
    PDF("PDF", "pdf"),

    /**
     * Word 文档 (.docx)
     */
    DOCX("DOCX", "docx");

    private final String code;
    private final String extension;

    ImportFileType(String code, String extension) {
        this.code = code;
        this.extension = extension;
    }

}
