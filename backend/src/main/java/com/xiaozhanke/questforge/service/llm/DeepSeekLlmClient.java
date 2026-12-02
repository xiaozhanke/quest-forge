package com.xiaozhanke.questforge.service.llm;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import com.xiaozhanke.questforge.exception.LlmClientException;

/**
 * 基于 Spring {@link RestClient} 的 DeepSeek API 客户端。
 *
 * <p>默认模型为 {@code deepseek-flash}；{@link #completeStructured(LlmRequest)} 对接
 * DeepSeek Responses API（{@code POST /responses}），原生支持多模态 {@code input_image}、
 * {@code text.format.json_schema} 强约束输出与 {@code reasoning.effort} 思考强度控制。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class DeepSeekLlmClient implements LlmClient {

    /**
     * 默认模型服务端点（DeepSeek）
     */
    public static final String DEFAULT_BASE_URL = "https://api.deepseek.com";

    /**
     * 默认模型名称（DeepSeek V4.1 Flash 原生多模态）
     */
    public static final String DEFAULT_MODEL = "deepseek-flash";

    /**
     * 默认连接超时时间
     */
    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(15);

    /**
     * 默认读取超时时间（整卷 + 多模态 + 思考模式预留充足等待窗口）
     */
    private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(300);

    /**
     * 默认最大重试次数（不含首次请求）
     */
    private static final int DEFAULT_MAX_RETRIES = 2;

    /**
     * 默认初始重试退避毫秒数
     */
    private static final long DEFAULT_INITIAL_BACKOFF_MILLIS = 400L;

    private static final int DEFAULT_MAX_OUTPUT_TOKENS = 65536;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final int maxRetries;
    private final long initialBackoffMillis;

    @Autowired
    public DeepSeekLlmClient(RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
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
    public DeepSeekLlmClient(
            RestClient restClient,
            ObjectMapper objectMapper,
            int maxRetries,
            long initialBackoffMillis) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.maxRetries = Math.max(0, maxRetries);
        this.initialBackoffMillis = Math.max(0L, initialBackoffMillis);
    }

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
        Map<String, Object> requestBody = buildChatCompletionsBody(systemPrompt, userPrompt, resolvedModel);

        return executeWithRetry(endpoint, apiKey.trim(), resolvedModel, requestBody, this::extractChatCompletionContent);
    }

    @Override
    public String completeStructured(LlmRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("LLM 请求参数不能为空");
        }
        if (!StringUtils.hasText(request.getApiKey())) {
            throw new LlmClientException(401, "未提供有效的模型 API Key，请先配置凭证。");
        }

        String endpoint = resolveResponsesEndpoint(request.getBaseUrl());
        String resolvedModel = StringUtils.hasText(request.getModel()) ? request.getModel().trim() : DEFAULT_MODEL;
        Map<String, Object> requestBody = buildResponsesBody(request, resolvedModel);

        return executeWithRetry(endpoint, request.getApiKey().trim(), resolvedModel, requestBody,
                this::extractResponsesContent);
    }

    /**
     * 执行 DeepSeek HTTP POST 调用并在可重试 HTTP 状态码（429/5xx）或网络超时时执行线性退避重试
     */
    private String executeWithRetry(
            String endpoint,
            String apiKey,
            String model,
            Map<String, Object> requestBody,
            Function<String, String> responseExtractor) {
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

                return responseExtractor.apply(rawBody);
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

    private Map<String, Object> buildChatCompletionsBody(String systemPrompt, String userPrompt, String model) {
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

    private Map<String, Object> buildResponsesBody(LlmRequest request, String model) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        if (StringUtils.hasText(request.getSystemPrompt())) {
            body.put("instructions", request.getSystemPrompt());
        }

        List<Map<String, Object>> userContents = new ArrayList<>();
        Map<String, Object> textItem = new LinkedHashMap<>();
        textItem.put("type", "input_text");
        textItem.put("text", request.getUserPrompt() == null ? "" : request.getUserPrompt());
        userContents.add(textItem);

        if (!CollectionUtils.isEmpty(request.getImages())) {
            for (LlmImageInput image : request.getImages()) {
                if (image == null || !StringUtils.hasText(image.base64Data())) {
                    continue;
                }
                if (StringUtils.hasText(image.fileUrl())) {
                    Map<String, Object> labelItem = new LinkedHashMap<>();
                    labelItem.put("type", "input_text");
                    labelItem.put("text", "[卷面插图 " + image.fileUrl() + "]");
                    userContents.add(labelItem);
                }
                String mime = StringUtils.hasText(image.mimeType()) ? image.mimeType().trim() : "image/png";
                String detail = StringUtils.hasText(image.detail()) ? image.detail().trim() : "high";
                Map<String, Object> imageItem = new LinkedHashMap<>();
                imageItem.put("type", "input_image");
                imageItem.put("image_url", "data:" + mime + ";base64," + image.base64Data());
                imageItem.put("detail", detail);
                userContents.add(imageItem);
            }
        }

        Map<String, Object> userMessage = new LinkedHashMap<>();
        userMessage.put("role", "user");
        userMessage.put("content", userContents);
        body.put("input", List.of(userMessage));

        Map<String, Object> format = new LinkedHashMap<>();
        if (!CollectionUtils.isEmpty(request.getJsonSchema())) {
            format.put("type", "json_schema");
            format.put("name", StringUtils.hasText(request.getJsonSchemaName())
                    ? request.getJsonSchemaName().trim() : "structured_paper");
            format.put("schema", request.getJsonSchema());
        } else {
            format.put("type", "json_object");
        }
        body.put("text", Map.of("format", format));

        String effort = normalizeEffort(request.getReasoningEffort());
        body.put("reasoning", Map.of("effort", effort));

        int maxTokens = request.getMaxOutputTokens() != null && request.getMaxOutputTokens() > 0
                ? request.getMaxOutputTokens()
                : DEFAULT_MAX_OUTPUT_TOKENS;
        body.put("max_output_tokens", maxTokens);

        // DeepSeek 思考模式下 temperature 不生效，仅在显式关闭思考（none）时设置低温参数
        if ("none".equals(effort)) {
            body.put("temperature", 0.1d);
        }
        return body;
    }

    private String normalizeEffort(String rawEffort) {
        if (!StringUtils.hasText(rawEffort)) {
            return "low";
        }
        String lower = rawEffort.trim().toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "none", "low", "high", "max" -> lower;
            default -> "low";
        };
    }

    /**
     * 规范化并拼接 /chat/completions 地址
     */
    String resolveCompletionsEndpoint(String baseUrl) {
        String normalized = trimTrailingSlashes(baseUrl);
        if (normalized.endsWith("/chat/completions")) {
            return normalized;
        }
        return normalized + "/chat/completions";
    }

    /**
     * 规范化并拼接 DeepSeek Responses API 端点 {@code /responses}（自动剥离末尾误配的 {@code /v1}）
     */
    String resolveResponsesEndpoint(String baseUrl) {
        String normalized = trimTrailingSlashes(baseUrl);
        if (normalized.endsWith("/responses")) {
            return normalized;
        }
        if (normalized.endsWith("/v1")) {
            normalized = normalized.substring(0, normalized.length() - 3);
        }
        return normalized + "/responses";
    }

    private String trimTrailingSlashes(String baseUrl) {
        String normalized = StringUtils.hasText(baseUrl) ? baseUrl.trim() : DEFAULT_BASE_URL;
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private String extractChatCompletionContent(String rawBody) {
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
     * 解析 Responses API 响应 JSON：校验内嵌错误与状态，记录 Token 用量并过滤 {@code reasoning} 块，
     * 仅聚合 {@code message.output_text} 正文文本
     */
    private String extractResponsesContent(String rawBody) {
        if (!StringUtils.hasText(rawBody)) {
            throw new LlmClientException(502, "模型服务返回空响应体，请稍后重试。");
        }
        try {
            JsonNode root = objectMapper.readTree(rawBody);
            JsonNode errorNode = root.get("error");
            if (errorNode != null && !errorNode.isNull()) {
                String message = errorNode.path("message").asText("Responses API 返回错误");
                throw new LlmClientException(502, "模型服务返回错误：" + message);
            }

            String status = root.path("status").asText("");
            if ("incomplete".equalsIgnoreCase(status)) {
                String reason = root.path("incomplete_details").path("reason").asText("unknown");
                log.warn("DeepSeek Responses 输出未完整结束: [status={}, reason={}]", status, reason);
            } else if ("failed".equalsIgnoreCase(status)) {
                throw new LlmClientException(502, "模型生成失败，请稍后重试。");
            }

            logResponsesUsage(root.path("usage"));

            JsonNode outputArray = root.path("output");
            if (!outputArray.isArray() || outputArray.isEmpty()) {
                throw new LlmClientException(502, "模型 Responses 响应缺少有效的 output 内容，请稍后重试。");
            }

            StringBuilder collected = new StringBuilder();
            for (JsonNode item : outputArray) {
                if (!"message".equalsIgnoreCase(item.path("type").asText(""))) {
                    continue;
                }
                JsonNode contents = item.path("content");
                if (!contents.isArray()) {
                    continue;
                }
                for (JsonNode part : contents) {
                    if ("output_text".equalsIgnoreCase(part.path("type").asText(""))) {
                        collected.append(part.path("text").asText(""));
                    }
                }
            }

            String result = collected.toString();
            if (!StringUtils.hasText(result)) {
                throw new LlmClientException(502, "模型 Responses 响应缺少有效的 output_text 正文内容，请稍后重试。");
            }
            return result;
        } catch (LlmClientException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new LlmClientException(502, "解析 Responses 响应结构失败：" + ex.getMessage(), ex);
        }
    }

    private void logResponsesUsage(JsonNode usage) {
        if (usage == null || usage.isMissingNode() || usage.isNull()) {
            return;
        }
        int inputTokens = usage.path("input_tokens").asInt(0);
        int cachedTokens = usage.path("input_tokens_details").path("cached_tokens").asInt(0);
        int outputTokens = usage.path("output_tokens").asInt(0);
        int reasoningTokens = usage.path("output_tokens_details").path("reasoning_tokens").asInt(0);
        log.info("DeepSeek Responses 用量: [inputTokens={}, cachedTokens={}, outputTokens={}, reasoningTokens={}]",
                inputTokens, cachedTokens, outputTokens, reasoningTokens);
    }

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
