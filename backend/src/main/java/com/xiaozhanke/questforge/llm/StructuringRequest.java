package com.xiaozhanke.questforge.llm;

import com.xiaozhanke.questforge.constant.enums.Subject;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 试卷 AI 结构化拆题与多维标注请求参数。
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StructuringRequest {

    /**
     * 经过工坊人工校对（或解析生成）的试卷 Markdown 全文
     */
    private String markdown;

    /**
     * 用户解密后的模型 API Key
     */
    private String apiKey;

    /**
     * 模型服务 Base URL（为空时回退默认 DeepSeek 地址）
     */
    private String baseUrl;

    /**
     * 模型名称（为空时回退默认模型）
     */
    private String model;

    /**
     * 调用方预设的学科提示（可选，帮助提高元数据与标注准确率）
     */
    private Subject subjectHint;

    /**
     * 候选知识点名称列表（动态注入 System Prompt 约束匹配范围）
     */
    private List<String> knowledgePointNames;

    /**
     * 学科核心素养字典名称列表（动态注入 System Prompt 约束核心素养标注）
     */
    private List<String> competencyNames;

    /**
     * 试卷内引用的多模态插图列表（用于带图结构化拆题与答案推演）
     */
    private List<LlmImageInput> images;

    /**
     * 思考模式强度（none / low / high / max）
     */
    private String reasoningEffort;

    /**
     * 单次调用最大输出 Token 上限
     */
    private Integer maxOutputTokens;

    /**
     * 单次整卷直出的最大 Markdown 字符阈值
     */
    private Integer wholePaperMaxChars;
}
