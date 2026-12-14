package com.xiaozhanke.questforge.enums;

import lombok.Getter;

/**
 * 工作台核心业务动态类型枚举（仅收录试卷导入与工坊自组试卷两类）
 *
 * @author xiaozhanke
 */
@Getter
public enum WorkspaceActivityType {

    /**
     * 试卷正在上传、OCR 解析或 AI 拆题中
     */
    IMPORT_IN_PROGRESS("试卷处理中"),

    /**
     * 试卷 OCR 解析完成待校对
     */
    IMPORT_MD_READY("待人工校对"),

    /**
     * AI 结构化拆题入库完成
     */
    IMPORT_COMPLETED("AI 拆题完成"),

    /**
     * 试卷导入或拆题失败
     */
    IMPORT_FAILED("试卷导入失败"),

    /**
     * 工坊新建自组试卷
     */
    PAPER_CREATED("新建组卷");

    private final String description;

    WorkspaceActivityType(String description) {
        this.description = description;
    }

}
