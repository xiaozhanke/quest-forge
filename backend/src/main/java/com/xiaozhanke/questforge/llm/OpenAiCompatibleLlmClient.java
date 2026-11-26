package com.xiaozhanke.questforge.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于 Spring {@link RestClient} 的 OpenAI / DeepSeek 兼容协议客户端。
 *
 * <p>默认启用 {@code response_format: {"type": "json_object"}}，内置连接/读取超时控制及针对 429 / 5xx 的轻量级退避重试。
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class OpenAiCompatibleLlmClient implements LlmClient {

    /**
     * 默认模型服务端点（DeepSeek）
     */
    public static final String DEFAULT_BASE_URL = "https://api.deepseek.com";

    /**
     * 默认模型名称
     */
    public static final String DEFAULT_MODEL = "deepseek-chat";

    /**
     * 默认连接超时时间
     */
    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(10);

    /**
     * 默认读取超时时间（结构化拆题响应较长，预留充足等待窗口）
     */
    private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(120);

    /**
     * 默认最大重试次数（不含首次请求）
     */
    private static final int DEFAULT_MAX_RETRIES = 2;

    /**
     * 默认初始重试退避毫秒数
     */
    private static final long DEFAULT_INITIAL_BACKOFF_MILLIS = 400L;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final int maxRetries;
    private final long initialBackoffMillis;

    /**
     * Spring 注入构造器，配置默认超时与重试策略
     *
     * @param restClientBuilder Spring 提供的 RestClient 构建器
     * @param objectMapper      JSON 序列化工具
     */
    @Autowired
    public OpenAiCompatibleLlmClient(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        this(buildDefaultRestClient(restClientBuilder), objectMapper, DEFAULT_MAX_RETRIES, DEFAULT_INITIAL_BACKOFF_MILLIS);
    }

    /**
     * 可定制 {@link RestClient} 与重试参数的构造器（便于测试注入 MockRestServiceServer）
     *
     * @param restClient           已配置好的 RestClient 实例
     * @param objectMapper         JSON 序列化工具
     * @param maxRetries           最大重试次数（不含首次调用）
     * @param initialBackoffMillis 初始退避间隔（毫秒）
     */
    public OpenAiCompatibleLlmClient(
            RestClient restClient,
            ObjectMapper objectMapper,
            int maxRetries,
            long initialBackoffMillis) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.maxRetries = Math.max(0, maxRetries);
        this.initialBackoffMillis = Math.max(0L, initialBackoffMillis);
    }

    /**
     * 构建带默认连接与读取超时的 RestClient
     *
     * @param builder RestClient 构建器
     * @return RestClient 实例
     */
    private static RestClient buildDefaultRestClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) DEFAULT_CONNECT_TIMEOUT.toMillis());
        factory.setReadTimeout((int) DEFAULT_READ_TIMEOUT.toMillis());
        return builder.requestFactory(factory).build();
    }

    @Override
    public String completeJson(String systemPrompt, String userPrompt, String apiKey, String baseUrl, String model) {
        if (!StringUtils.hasText(apiKey)) {
            throw new LlmClientException(401, "未提供有效的模型 API Key，请先配置凭证。");
        }

        String endpoint = resolveCompletionsEndpoint(baseUrl);
        String resolvedModel = StringUtils.hasText(model) ? model.trim() : DEFAULT_MODEL;
        Map<String, Object> requestBody = buildRequestBody(systemPrompt, userPrompt, resolvedModel);

        return executeWithRetry(endpoint, apiKey.trim(), resolvedModel, requestBody);
    }

    /**
     * 执行带轻量级退避重试的 HTTP 调用
     */
    private String executeWithRetry(
            String endpoint,
            String apiKey,
            String model,
            Map<String, Object> requestBody) {
        int attempt = 0;
        while (true) {
            try {
                String rawBody = restClient.post()
                        .uri(endpoint)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(requestBody)
                        .retrieve()
                        .body(String.class);

                return extractContentFromResponse(rawBody);
            } catch (RestClientResponseException ex) {
                int statusCode = ex.getStatusCode().value();
                if (LlmClientException.isRetryableStatus(statusCode) && attempt < maxRetries) {
                    attempt++;
                    log.warn("LLM 请求返回可重试状态码 [status={}, model={}, attempt={}/{}]，准备重试",
                            statusCode, model, attempt, maxRetries);
                    sleepBeforeRetry(attempt);
                    continue;
                }
                log.warn("LLM 请求失败 [status={}, endpoint={}, model={}]", statusCode, endpoint, model);
                throw LlmClientException.fromHttpStatus(statusCode, ex);
            } catch (ResourceAccessException ex) {
                if (attempt < maxRetries) {
                    attempt++;
                    log.warn("LLM 请求网络或超时异常 [model={}, attempt={}/{}]: {}",
                            model, attempt, maxRetries, ex.getMessage());
                    sleepBeforeRetry(attempt);
                    continue;
                }
                log.error("LLM 请求网络连接或读取超时 [endpoint={}, model={}]: {}", endpoint, model, ex.getMessage());
                throw new LlmClientException(504, "调用模型服务超时或网络不可达，请稍后重试。", ex);
            }
        }
    }

    /**
     * 构造 OpenAI 兼容的 chat/completions 请求体
     */
    private Map<String, Object> buildRequestBody(String systemPrompt, String userPrompt, String model) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt == null ? "" : systemPrompt),
                Map.of("role", "user", "content", userPrompt == null ? "" : userPrompt)
        ));
        body.put("response_format", Map.of("type", "json_object"));
        body.put("temperature", 0.1d);
        return body;
    }

    /**
     * 规范化并拼接 /chat/completions 地址
     */
    String resolveCompletionsEndpoint(String baseUrl) {
        String normalized = StringUtils.hasText(baseUrl) ? baseUrl.trim() : DEFAULT_BASE_URL;
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.endsWith("/chat/completions")) {
            return normalized;
        }
        return normalized + "/chat/completions";
    }

    /**
     * 从 OpenAI 兼容响应 JSON 中提取 choices[0].message.content
     */
    private String extractContentFromResponse(String rawBody) {
        if (!StringUtils.hasText(rawBody)) {
            throw new LlmClientException(502, "模型服务返回空响应体，请稍后重试。");
        }
        try {
            JsonNode root = objectMapper.readTree(rawBody);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                throw new LlmClientException(502, "模型响应缺少有效的 choices 内容，请稍后重试。");
            }
            String content = choices.get(0).path("message").path("content").asText("");
            if (!StringUtils.hasText(content)) {
                throw new LlmClientException(502, "模型返回的正文内容为空，请稍后重试。");
            }
            return content;
        } catch (LlmClientException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new LlmClientException(502, "解析模型响应结构失败：" + ex.getMessage(), ex);
        }
    }

    /**
     * 线性退避等待，响应线程中断信号
     */
    private void sleepBeforeRetry(int attempt) {
        if (initialBackoffMillis <= 0L) {
            return;
        }
        long delay = initialBackoffMillis * attempt;
        try {
            Thread.sleep(delay);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new LlmClientException(503, "模型重试等待被中断。", ex);
        }
    }
}
