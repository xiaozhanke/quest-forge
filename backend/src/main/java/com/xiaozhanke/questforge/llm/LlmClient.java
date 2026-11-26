package com.xiaozhanke.questforge.llm;

/**
 * 统一大语言模型调用客户端接口。
 *
 * @author xiaozhanke
 */
public interface LlmClient {

    /**
     * 以 JSON 输出模式调用大语言模型完成对话补全。
     *
     * @param systemPrompt 系统提示词
     * @param userPrompt   用户提示词
     * @param apiKey       用户级 API Key
     * @param baseUrl      模型服务基础地址（为空时使用客户端默认地址）
     * @param model        模型名称（为空时使用客户端默认模型）
     * @return 模型返回的 JSON 字符串内容
     */
    String completeJson(String systemPrompt, String userPrompt, String apiKey, String baseUrl, String model);
}
