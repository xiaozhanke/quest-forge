package com.xiaozhanke.questforge.service.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 统一大模型结构化调用请求参数（支持纯文本与图文多模态、JSON Schema 强约束及思考强度配置）。
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmRequest {

    /**
     * 系统指令提示词（对应 Responses API 的 instructions）
     */
    private String systemPrompt;

    /**
     * 用户输入提示词
     */
    private String userPrompt;

    /**
     * 附带的多模态卷面插图列表（为空时纯文本请求）
     */
    private List<LlmImageInput> images;

    /**
     * JSON Schema 名称（传入 jsonSchema 时必填）
     */
    private String jsonSchemaName;

    /**
     * Responses API {@code text.format.schema} 定义；为空时退回 {@code json_object}
     */
    private Map<String, Object> jsonSchema;

    /**
     * 用户级模型 API Key
     */
    private String apiKey;

    /**
     * 模型服务基础地址
     */
    private String baseUrl;

    /**
     * 模型名称（为空时默认 deepseek-flash）
     */
    private String model;

    /**
     * 思考模式强度（none / low / high / max）
     */
    private String reasoningEffort;

    /**
     * 最大输出 Token 上限
     */
    private Integer maxOutputTokens;
}
