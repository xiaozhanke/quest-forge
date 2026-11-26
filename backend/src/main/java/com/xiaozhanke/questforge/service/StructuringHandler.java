package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.model.entity.PaperImportJob;

/**
 * 试卷导入任务 AI 结构化拆题扩展接口
 * <p>由 Wave 2 集成阶段对接 Java 统一 LLM 编排引擎实现，将校对后的 Markdown 拆解并入库生成试卷。</p>
 *
 * @author xiaozhanke
 */
@FunctionalInterface
public interface StructuringHandler {

    /**
     * 对导入任务执行结构化拆题与多维标注并入库
     *
     * @param job 导入任务实体（包含 rawMarkdown / editedMarkdown）
     * @return 生成的试卷 ID
     */
    Long structure(PaperImportJob job);

}
