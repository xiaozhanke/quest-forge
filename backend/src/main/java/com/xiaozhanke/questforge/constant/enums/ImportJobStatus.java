package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * 试卷导入任务状态枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum ImportJobStatus {

    /**
     * 排队等待解析
     */
    PENDING("PENDING", "排队中"),

    /**
     * Doc Worker 转换 Markdown 中
     */
    PARSING_MD("PARSING_MD", "文档转换中"),

    /**
     * 试卷工坊人工校对 Markdown
     */
    MD_REVIEW("MD_REVIEW", "待工坊校对"),

    /**
     * AI 结构化拆题与多维标注中
     */
    AI_STRUCTURING("AI_STRUCTURING", "AI结构化标注中"),

    /**
     * 导入结构化完成
     */
    COMPLETED("COMPLETED", "已完成"),

    /**
     * 任务处理失败
     */
    FAILED("FAILED", "失败");

    private final String code;
    private final String description;

    ImportJobStatus(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
