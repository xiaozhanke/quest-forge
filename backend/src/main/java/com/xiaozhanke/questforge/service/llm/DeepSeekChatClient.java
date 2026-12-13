package com.xiaozhanke.questforge.service.llm;

import com.xiaozhanke.questforge.exception.LlmClientException;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatCitationVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatUsageVO;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 基于 JDK 21 {@link HttpClient} 的 DeepSeek Chat Completions 流式 SSE 客户端（{@code POST /chat/completions}）。
 *
 * <p>默认模型固定为 {@code deepseek-flash}；严格遵守 DeepSeek 协议规范：
 * 开启深度思考（{@code thinking.type=enabled}）时不传递 {@code temperature}/{@code top_p}/惩罚系数等冲突参数；
 * 流式逐行解析 {@code delta.reasoning_content}、{@code delta.content}、{@code delta.tool_calls}、
 * 服务端工具块（{@code server_tool_calls} / {@code server_tool_results} / {@code annotations}）、
 * 首轮自动标题 {@code title} 及 {@code usage}（含前缀缓存命中统计），并支持通过 {@link StreamCancellation}
 * 在客户端断开时立即中止上游 HTTP 流。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class DeepSeekChatClient {

    /**
     * 默认 DeepSeek API 基础地址
     */
    public static final String DEFAULT_BASE_URL = "https://api.deepseek.com";

    /**
     * 默认对话模型名称
     */
    public static final String DEFAULT_MODEL = "deepseek-flash";

    /**
     * 关闭思考模式时的默认温度参数
     */
    public static final double DEFAULT_NON_THINKING_TEMPERATURE = 0.4d;

    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(180);
    private static final String SSE_DATA_PREFIX = "data:";
    private static final String SSE_DONE_MARKER = "[DONE]";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public DeepSeekChatClient(ObjectMapper objectMapper) {
        this(buildDefaultHttpClient(), objectMapper);
    }

    /**
     * 可注入定制 {@link HttpClient} 的构造器（便于单元测试与超时策略定制）
     *
     * @param httpClient   JDK HttpClient 实例
     * @param objectMapper JSON 序列化工具
     */
    public DeepSeekChatClient(HttpClient httpClient, ObjectMapper objectMapper) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    private static HttpClient buildDefaultHttpClient() {
        return HttpClient.newBuilder()
                .connectTimeout(DEFAULT_CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * 发起流式对话请求并实时回调解析事件，最终返回当前单轮聚合结果
     *
     * @param request      流式对话请求参数
     * @param listener     流式事件回调监听器（可为空）
     * @param cancellation 可选取消令牌，调用 {@link StreamCancellation#cancel()} 将立即中止上游 HTTP 流
     * @return 单轮聚合结果（包含完整正文、思考内容、合并后的工具调用、服务端工具块、引用来源、标题与用量）
     */
    public ChatStreamResult streamChat(
            ChatStreamRequest request,
            ChatStreamListener listener,
            StreamCancellation cancellation) {
        if (request == null) {
            throw new IllegalArgumentException("流式对话请求参数不能为空");
        }
        if (!StringUtils.hasText(request.getApiKey())) {
            throw new LlmClientException(401, "未提供有效的模型 API Key，请先配置凭证。");
        }
        if (CollectionUtils.isEmpty(request.getMessages())) {
            throw new IllegalArgumentException("对话消息列表不能为空");
        }

        StreamCancellation token = cancellation != null ? cancellation : new StreamCancellation();
        ChatStreamListener safeListener = listener != null ? listener : new ChatStreamListener() {
        };

        if (token.isCancelled()) {
            return ChatStreamResult.cancelledEmpty();
        }

        String endpoint = resolveCompletionsEndpoint(request.getBaseUrl());
        Map<String, Object> bodyMap = buildRequestBody(request);
        String requestJson = serializeRequestBody(bodyMap);
        Duration readTimeout = request.getReadTimeout() != null ? request.getReadTimeout() : DEFAULT_READ_TIMEOUT;

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(readTimeout)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + request.getApiKey().trim())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE)
                .POST(HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                .build();

        CompletableFuture<HttpResponse<InputStream>> responseFuture =
                httpClient.sendAsync(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
        token.onCancel(() -> responseFuture.cancel(true));

        HttpResponse<InputStream> response = awaitResponse(responseFuture, readTimeout, token);
        if (response == null) {
            return ChatStreamResult.cancelledEmpty();
        }

        try (InputStream bodyStream = response.body()) {
            token.onCancel(() -> closeQuietly(bodyStream));

            int statusCode = response.statusCode();
            if (statusCode < 200 || statusCode >= 300) {
                String errorBody = readBodySafely(bodyStream);
                log.warn("DeepSeek Chat 流式接口返回非 2xx 状态码: [status={}, endpoint={}]", statusCode, endpoint);
                throw mapHttpError(statusCode, errorBody);
            }

            return consumeSseStream(bodyStream, safeListener, token);
        } catch (IOException ex) {
            if (token.isCancelled()) {
                log.debug("DeepSeek Chat 上游流已被取消中止");
                return ChatStreamResult.cancelledEmpty();
            }
            log.error("读取 DeepSeek Chat SSE 流发生 I/O 异常: {}", ex.getMessage());
            throw new LlmClientException(504, "读取模型流式响应中断或超时，请稍后重试。", ex);
        }
    }

    /**
     * 构建严格符合 DeepSeek {@code POST /chat/completions} 规范的请求体 Map
     *
     * @param request 请求参数
     * @return 请求体 Map
     */
    Map<String, Object> buildRequestBody(ChatStreamRequest request) {
        String resolvedModel = StringUtils.hasText(request.getModel())
                ? request.getModel().trim()
                : DEFAULT_MODEL;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolvedModel);
        body.put("messages", request.getMessages());
        body.put("stream", Boolean.TRUE);

        if (request.isIncludeUsage()) {
            body.put("stream_options", Map.of("include_usage", Boolean.TRUE));
        }

        if (request.isThinkingEnabled()) {
            // 开启思考模式时，严禁传入 temperature / top_p / presence_penalty / frequency_penalty
            body.put("thinking", Map.of("type", "enabled"));
            String effort = normalizeReasoningEffort(request.getReasoningEffort());
            if (effort != null) {
                body.put("reasoning_effort", effort);
            }
        } else {
            body.put("thinking", Map.of("type", "disabled"));
            double temp = request.getTemperature() != null
                    ? request.getTemperature()
                    : DEFAULT_NON_THINKING_TEMPERATURE;
            body.put("temperature", temp);
        }

        if (!CollectionUtils.isEmpty(request.getTools())) {
            body.put("tools", request.getTools());
        }

        if (request.getMaxTokens() != null && request.getMaxTokens() > 0) {
            body.put("max_tokens", request.getMaxTokens());
        }

        if (request.isEnableTitle()) {
            body.put("title", Map.of("enabled", Boolean.TRUE));
        }

        if (StringUtils.hasText(request.getSafetyCheckLevel())) {
            String level = request.getSafetyCheckLevel().trim().toLowerCase(Locale.ROOT);
            if (!"off".equals(level) && !"none".equals(level)) {
                body.put("safety_check", Map.of("level", level));
            }
        }
        return body;
    }

    /**
     * 规范化拼接 {@code /chat/completions} 端点
     *
     * @param baseUrl 基础地址
     * @return 完整请求 URL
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

    private HttpResponse<InputStream> awaitResponse(
            CompletableFuture<HttpResponse<InputStream>> future,
            Duration readTimeout,
            StreamCancellation token) {
        try {
            return future.get(readTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (CancellationException ex) {
            if (token.isCancelled()) {
                return null;
            }
            throw new LlmClientException(503, "模型流式请求被取消。", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (token.isCancelled()) {
                return null;
            }
            throw new LlmClientException(503, "等待模型流式响应被中断。", ex);
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw new LlmClientException(504, "调用模型流式接口超时，请稍后重试。", ex);
        } catch (ExecutionException | CompletionException ex) {
            if (token.isCancelled()) {
                return null;
            }
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            throw new LlmClientException(504, "连接模型服务失败或网络超时，请稍后重试。", cause);
        }
    }

    private ChatStreamResult consumeSseStream(
            InputStream bodyStream,
            ChatStreamListener listener,
            StreamCancellation token) throws IOException {
        StreamAccumulator accumulator = new StreamAccumulator();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(bodyStream, StandardCharsets.UTF_8))) {
            String line;
            while (!token.isCancelled() && (line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith(":")) {
                    continue;
                }
                if (!line.startsWith(SSE_DATA_PREFIX)) {
                    continue;
                }
                String payload = line.substring(SSE_DATA_PREFIX.length()).trim();
                if (payload.isEmpty()) {
                    continue;
                }
                if (SSE_DONE_MARKER.equals(payload)) {
                    break;
                }
                processChunkPayload(payload, accumulator, listener);
            }
        } catch (IOException ex) {
            if (token.isCancelled()) {
                return accumulator.toResult(true);
            }
            throw ex;
        }
        return accumulator.toResult(token.isCancelled());
    }

    private void processChunkPayload(
            String payload,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        JsonNode root = parseChunkJson(payload);
        if (root == null) {
            return;
        }

        // 1. 流内内嵌错误检查
        JsonNode errorNode = root.get("error");
        if (errorNode != null && !errorNode.isNull()) {
            int code = errorNode.path("code").asInt(502);
            String msg = errorNode.path("message").asText("模型流式生成返回错误");
            throw new LlmClientException(code >= 400 && code < 600 ? code : 502, "模型生成失败：" + msg);
        }

        // 2. 顶层自动标题与顶层 annotations
        extractTitle(root.get("title"), accumulator, listener);
        extractAnnotations(root.get("annotations"), accumulator, listener);

        // 3. Token 用量统计
        JsonNode usageNode = root.get("usage");
        if (usageNode != null && !usageNode.isNull() && usageNode.isObject()) {
            PaperChatUsageVO usage = parseUsage(usageNode);
            accumulator.usage = usage;
            listener.onUsage(usage);
        }

        // 4. 解析 choices[0] 增量
        JsonNode choices = root.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) {
            return;
        }
        JsonNode firstChoice = choices.get(0);
        String finishReason = firstChoice.path("finish_reason").asText("");
        if (StringUtils.hasText(finishReason)) {
            accumulator.finishReason = finishReason;
        }
        extractAnnotations(firstChoice.get("annotations"), accumulator, listener);

        JsonNode delta = firstChoice.get("delta");
        if (delta == null || delta.isNull() || !delta.isObject()) {
            return;
        }
        processDeltaNode(delta, accumulator, listener);
    }

    private void processDeltaNode(
            JsonNode delta,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        extractTitle(delta.get("title"), accumulator, listener);

        String reasoningDelta = textValue(delta.get("reasoning_content"));
        if (reasoningDelta != null && !reasoningDelta.isEmpty()) {
            accumulator.reasoningBuilder.append(reasoningDelta);
            listener.onThinkingDelta(reasoningDelta);
        }

        String contentDelta = textValue(delta.get("content"));
        if (contentDelta != null && !contentDelta.isEmpty()) {
            accumulator.contentBuilder.append(contentDelta);
            listener.onContentDelta(contentDelta);
        }

        JsonNode toolCallsNode = delta.get("tool_calls");
        if (toolCallsNode != null && toolCallsNode.isArray()) {
            for (JsonNode tcNode : toolCallsNode) {
                processToolCallNode(tcNode, accumulator, listener);
            }
        }

        processServerToolBlocks(delta.get("server_tool_calls"), accumulator, listener);
        processServerToolBlocks(delta.get("server_tool_results"), accumulator, listener);
        extractAnnotations(delta.get("annotations"), accumulator, listener);
    }

    private void processToolCallNode(
            JsonNode tcNode,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        String type = tcNode.path("type").asText("");
        if (isServerToolType(type)) {
            appendServerToolBlock(tcNode, accumulator, listener);
            return;
        }

        int index = tcNode.path("index").asInt(accumulator.toolCalls.size());
        ToolCallAccumulator acc = accumulator.toolCalls.computeIfAbsent(index, k -> new ToolCallAccumulator());

        String id = textValue(tcNode.get("id"));
        if (StringUtils.hasText(id)) {
            acc.id = id;
        }
        if (StringUtils.hasText(type)) {
            acc.type = type;
        }

        String nameDelta = null;
        String argsDelta = null;
        JsonNode fnNode = tcNode.get("function");
        if (fnNode != null && fnNode.isObject()) {
            nameDelta = textValue(fnNode.get("name"));
            if (nameDelta != null && !nameDelta.isEmpty()) {
                acc.nameBuilder.append(nameDelta);
            }
            argsDelta = textValue(fnNode.get("arguments"));
            if (argsDelta != null && !argsDelta.isEmpty()) {
                acc.argumentsBuilder.append(argsDelta);
            }
        }

        listener.onToolCallDelta(new ToolCallDelta(index, acc.id, acc.type, nameDelta, argsDelta));
    }

    private void processServerToolBlocks(
            JsonNode blocksNode,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        if (blocksNode == null || blocksNode.isNull()) {
            return;
        }
        if (blocksNode.isArray()) {
            for (JsonNode block : blocksNode) {
                appendServerToolBlock(block, accumulator, listener);
            }
        } else if (blocksNode.isObject()) {
            appendServerToolBlock(blocksNode, accumulator, listener);
        }
    }

    private void appendServerToolBlock(
            JsonNode block,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        if (block == null || block.isNull() || !block.isObject()) {
            return;
        }
        Map<String, Object> rawMap = jsonNodeToMap(block);
        if (block.has("index") && block.get("index").canConvertToInt()) {
            int idx = block.get("index").asInt();
            Map<String, Object> existing = accumulator.indexedServerBlocks.get(idx);
            if (existing == null) {
                accumulator.indexedServerBlocks.put(idx, rawMap);
            } else {
                mergeServerBlockMaps(existing, rawMap);
            }
        } else {
            accumulator.unindexedServerBlocks.add(rawMap);
        }
        listener.onServerToolBlock(block);
        extractCitationsFromServerBlock(block, accumulator, listener);
    }

    private void mergeServerBlockMaps(Map<String, Object> target, Map<String, Object> delta) {
        for (Map.Entry<String, Object> entry : delta.entrySet()) {
            String key = entry.getKey();
            Object incoming = entry.getValue();
            if (incoming == null) {
                continue;
            }
            Object existing = target.get(key);
            if (existing instanceof String existingStr && incoming instanceof String incomingStr
                    && ("arguments".equals(key) || "content".equals(key) || "input".equals(key))) {
                target.put(key, existingStr + incomingStr);
            } else if (existing instanceof Map<?, ?> && incoming instanceof Map<?, ?>) {
                Map<String, Object> mergedChild = new LinkedHashMap<>();
                copyStringKeyMap(existing, mergedChild);
                Map<String, Object> incomingChild = new LinkedHashMap<>();
                copyStringKeyMap(incoming, incomingChild);
                mergeServerBlockMaps(mergedChild, incomingChild);
                target.put(key, mergedChild);
            } else {
                target.put(key, incoming);
            }
        }
    }

    private void copyStringKeyMap(Object source, Map<String, Object> target) {
        if (source instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null) {
                    target.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
        }
    }

    private void extractCitationsFromServerBlock(
            JsonNode block,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        String sourceType = block.path("type").asText(block.path("name").asText("web_search"));
        JsonNode resultsNode = block.get("results");
        if (resultsNode != null && resultsNode.isArray()) {
            for (JsonNode item : resultsNode) {
                registerCitation(
                        item.path("title").asText(""),
                        item.path("url").asText(""),
                        item.path("snippet").asText(item.path("summary").asText("")),
                        sourceType,
                        accumulator,
                        listener
                );
            }
        }
        String directUrl = block.path("url").asText("");
        if (StringUtils.hasText(directUrl)) {
            registerCitation(
                    block.path("title").asText(""),
                    directUrl,
                    block.path("snippet").asText(""),
                    sourceType,
                    accumulator,
                    listener
            );
        }
    }

    private void extractAnnotations(
            JsonNode annotationsNode,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        if (annotationsNode == null || !annotationsNode.isArray()) {
            return;
        }
        for (JsonNode ann : annotationsNode) {
            if (ann == null || !ann.isObject()) {
                continue;
            }
            accumulator.rawAnnotations.add(jsonNodeToMap(ann));
            JsonNode urlCitation = ann.get("url_citation");
            JsonNode target = (urlCitation != null && urlCitation.isObject()) ? urlCitation : ann;
            String url = target.path("url").asText("");
            if (StringUtils.hasText(url)) {
                String title = target.path("title").asText("");
                String snippet = target.path("snippet").asText(target.path("content").asText(""));
                String source = ann.path("type").asText("url_citation");
                registerCitation(title, url, snippet, source, accumulator, listener);
            }
        }
    }

    private void registerCitation(
            String title,
            String url,
            String snippet,
            String source,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        if (!StringUtils.hasText(url)) {
            return;
        }
        String normalizedUrl = url.trim();
        if (!accumulator.seenCitationUrls.add(normalizedUrl)) {
            return;
        }
        PaperChatCitationVO citation = PaperChatCitationVO.builder()
                .title(StringUtils.hasText(title) ? title.trim() : normalizedUrl)
                .url(normalizedUrl)
                .snippet(StringUtils.hasText(snippet) ? snippet.trim() : null)
                .source(StringUtils.hasText(source) ? source.trim() : null)
                .build();
        accumulator.citations.add(citation);
        listener.onCitation(citation);
    }

    private void extractTitle(
            JsonNode titleNode,
            StreamAccumulator accumulator,
            ChatStreamListener listener) {
        if (titleNode == null || titleNode.isNull()) {
            return;
        }
        String title = null;
        if (titleNode.isString()) {
            title = titleNode.asText("");
        } else if (titleNode.isObject()) {
            title = titleNode.path("text").asText("");
            if (!StringUtils.hasText(title)) {
                title = titleNode.path("title").asText("");
            }
        }
        if (StringUtils.hasText(title)) {
            String trimmed = title.trim();
            if (!trimmed.equals(accumulator.generatedTitle)) {
                accumulator.generatedTitle = trimmed;
                listener.onTitle(trimmed);
            }
        }
    }

    private PaperChatUsageVO parseUsage(JsonNode usageNode) {
        Integer promptTokens = intOrNull(usageNode.get("prompt_tokens"));
        Integer cacheHit = intOrNull(usageNode.get("prompt_cache_hit_tokens"));
        if (cacheHit == null) {
            cacheHit = intOrNull(usageNode.path("prompt_tokens_details").get("cached_tokens"));
        }
        Integer cacheMiss = intOrNull(usageNode.get("prompt_cache_miss_tokens"));
        if (cacheMiss == null && promptTokens != null && cacheHit != null) {
            cacheMiss = Math.max(0, promptTokens - cacheHit);
        }
        Integer completionTokens = intOrNull(usageNode.get("completion_tokens"));
        Integer reasoningTokens = intOrNull(usageNode.path("completion_tokens_details").get("reasoning_tokens"));
        Integer totalTokens = intOrNull(usageNode.get("total_tokens"));
        if (totalTokens == null && promptTokens != null && completionTokens != null) {
            totalTokens = promptTokens + completionTokens;
        }
        return PaperChatUsageVO.builder()
                .promptTokens(promptTokens)
                .cacheHitTokens(cacheHit)
                .cacheMissTokens(cacheMiss)
                .completionTokens(completionTokens)
                .reasoningTokens(reasoningTokens)
                .totalTokens(totalTokens)
                .build();
    }

    private JsonNode parseChunkJson(String payload) {
        try {
            return objectMapper.readTree(payload);
        } catch (Exception ex) {
            log.warn("忽略无法解析的 DeepSeek SSE 数据块: {}", ex.getMessage());
            return null;
        }
    }

    private Map<String, Object> jsonNodeToMap(JsonNode node) {
        Map<String, Object> result = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = node.properties().iterator();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            result.put(entry.getKey(), jsonNodeToJavaValue(entry.getValue()));
        }
        return result;
    }

    private Object jsonNodeToJavaValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            return jsonNodeToMap(node);
        }
        if (node.isArray()) {
            List<Object> list = new ArrayList<>(node.size());
            for (JsonNode child : node) {
                list.add(jsonNodeToJavaValue(child));
            }
            return list;
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isIntegralNumber()) {
            return node.canConvertToInt() ? node.intValue() : node.longValue();
        }
        if (node.isFloatingPointNumber()) {
            return node.doubleValue();
        }
        return node.asText();
    }

    private String serializeRequestBody(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            throw new IllegalStateException("序列化 DeepSeek Chat 请求体失败", ex);
        }
    }

    private LlmClientException mapHttpError(int statusCode, String errorBody) {
        if (statusCode == 401 || statusCode == 402 || statusCode == 429 || statusCode >= 500) {
            return LlmClientException.fromHttpStatus(statusCode, null);
        }
        String upstreamMessage = extractUpstreamErrorMessage(errorBody);
        if (StringUtils.hasText(upstreamMessage)) {
            return new LlmClientException(statusCode, "模型请求失败（" + statusCode + "）：" + upstreamMessage);
        }
        return LlmClientException.fromHttpStatus(statusCode, null);
    }

    private String extractUpstreamErrorMessage(String errorBody) {
        if (!StringUtils.hasText(errorBody)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(errorBody);
            JsonNode errorNode = root.get("error");
            if (errorNode != null && !errorNode.isNull()) {
                return errorNode.path("message").asText(null);
            }
            return root.path("message").asText(null);
        } catch (Exception ex) {
            return null;
        }
    }

    private String readBodySafely(InputStream stream) {
        if (stream == null) {
            return "";
        }
        try {
            byte[] bytes = stream.readNBytes(16384);
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "";
        }
    }

    private void closeQuietly(InputStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException ex) {
                log.debug("关闭上游 SSE 流时忽略异常: {}", ex.getMessage());
            }
        }
    }

    private String normalizeReasoningEffort(String rawEffort) {
        if (!StringUtils.hasText(rawEffort)) {
            return null;
        }
        String lower = rawEffort.trim().toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "low", "medium", "high", "max" -> lower;
            default -> null;
        };
    }

    private boolean isServerToolType(String type) {
        return "deepseek_web_search".equals(type) || "deepseek_read_url".equals(type);
    }

    private String textValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.asText();
    }

    private Integer intOrNull(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        return node.isNumber() ? node.asInt() : null;
    }

    /**
     * 内部流式聚合器
     */
    private static final class StreamAccumulator {
        private final StringBuilder contentBuilder = new StringBuilder();
        private final StringBuilder reasoningBuilder = new StringBuilder();
        private final Map<Integer, ToolCallAccumulator> toolCalls = new TreeMap<>();
        private final Map<Integer, Map<String, Object>> indexedServerBlocks = new TreeMap<>();
        private final List<Map<String, Object>> unindexedServerBlocks = new ArrayList<>();
        private final List<Map<String, Object>> rawAnnotations = new ArrayList<>();
        private final Set<String> seenCitationUrls = new LinkedHashSet<>();
        private final List<PaperChatCitationVO> citations = new ArrayList<>();
        private String generatedTitle;
        private String finishReason;
        private PaperChatUsageVO usage;

        private ChatStreamResult toResult(boolean cancelled) {
            List<ToolCall> mergedTools = new ArrayList<>(toolCalls.size());
            for (ToolCallAccumulator acc : toolCalls.values()) {
                mergedTools.add(acc.toToolCall());
            }
            List<Map<String, Object>> mergedServerBlocks = new ArrayList<>(
                    indexedServerBlocks.size() + unindexedServerBlocks.size()
            );
            mergedServerBlocks.addAll(indexedServerBlocks.values());
            mergedServerBlocks.addAll(unindexedServerBlocks);

            return new ChatStreamResult(
                    contentBuilder.toString(),
                    reasoningBuilder.toString(),
                    Collections.unmodifiableList(mergedTools),
                    Collections.unmodifiableList(mergedServerBlocks),
                    Collections.unmodifiableList(new ArrayList<>(rawAnnotations)),
                    Collections.unmodifiableList(new ArrayList<>(citations)),
                    generatedTitle,
                    finishReason,
                    usage,
                    cancelled
            );
        }
    }

    private static final class ToolCallAccumulator {
        private String id = "";
        private String type = "function";
        private final StringBuilder nameBuilder = new StringBuilder();
        private final StringBuilder argumentsBuilder = new StringBuilder();

        private ToolCall toToolCall() {
            return new ToolCall(id, type, nameBuilder.toString(), argumentsBuilder.toString());
        }
    }

    /**
     * 流式请求取消令牌，线程安全，支持在客户端断开时立即中止上游 HTTP 连接
     */
    public static final class StreamCancellation {

        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final CopyOnWriteArrayList<Runnable> hooks = new CopyOnWriteArrayList<>();

        /**
         * 判断当前流是否已请求取消
         *
         * @return true 表示已取消
         */
        public boolean isCancelled() {
            return cancelled.get();
        }

        /**
         * 注册取消回调；若当前已处于取消状态则立即执行
         *
         * @param hook 取消时执行的清理回调
         */
        public void onCancel(Runnable hook) {
            if (hook == null) {
                return;
            }
            hooks.add(hook);
            if (cancelled.get()) {
                runHookSafely(hook);
            }
        }

        /**
         * 触发取消并执行全部已注册的清理回调
         */
        public void cancel() {
            if (cancelled.compareAndSet(false, true)) {
                for (Runnable hook : hooks) {
                    runHookSafely(hook);
                }
            }
        }

        private void runHookSafely(Runnable hook) {
            try {
                hook.run();
            } catch (Exception ex) {
                log.debug("执行流取消钩子时忽略异常: {}", ex.getMessage());
            }
        }
    }

    /**
     * DeepSeek Chat Completions 流式请求参数
     */
    @Data
    @Builder
    public static class ChatStreamRequest {

        /**
         * 用户个人 DeepSeek API Key
         */
        private String apiKey;

        /**
         * DeepSeek API 基础地址（可空，默认官方地址）
         */
        private String baseUrl;

        /**
         * 模型名称（固定默认 deepseek-flash）
         */
        @Builder.Default
        private String model = DEFAULT_MODEL;

        /**
         * 完整多轮消息列表（支持纯文本、多模态数组、assistant 的 reasoning_content/tool_calls/server_tool_calls 及 tool 消息）
         */
        private List<Map<String, Object>> messages;

        /**
         * 工具定义列表（自定义 function 工具及按开关附加的 deepseek_web_search / deepseek_read_url）
         */
        private List<Map<String, Object>> tools;

        /**
         * 是否开启深度思考（开启时不传 temperature 等冲突参数）
         */
        @Builder.Default
        private boolean thinkingEnabled = true;

        /**
         * 可选思考强度（low / medium / high / max），仅在开启思考模式时生效
         */
        private String reasoningEffort;

        /**
         * 温度参数（仅在 thinkingEnabled=false 时生效，默认 0.4）
         */
        private Double temperature;

        /**
         * 最大输出 Token 数（可选）
         */
        private Integer maxTokens;

        /**
         * 是否在首轮自动生成会话标题（传 title.enabled=true）
         */
        @Builder.Default
        private boolean enableTitle = false;

        /**
         * 合规审查级别（默认 high，置空或 off/none 时不下发）
         */
        @Builder.Default
        private String safetyCheckLevel = "high";

        /**
         * 是否在最后一个流式块返回完整 Token 用量
         */
        @Builder.Default
        private boolean includeUsage = true;

        /**
         * 单次请求读取超时时间（默认 180 秒）
         */
        @Builder.Default
        private Duration readTimeout = DEFAULT_READ_TIMEOUT;
    }

    /**
     * 流式事件回调接口
     */
    public interface ChatStreamListener {

        /**
         * 收到思考过程增量文本
         *
         * @param delta 增量思考文本
         */
        default void onThinkingDelta(String delta) {
            // 默认空实现，按需覆写
        }

        /**
         * 收到可见回复正文增量文本
         *
         * @param delta 增量正文文本
         */
        default void onContentDelta(String delta) {
            // 默认空实现，按需覆写
        }

        /**
         * 收到自定义函数调用增量片段
         *
         * @param delta 工具调用增量片段
         */
        default void onToolCallDelta(ToolCallDelta delta) {
            // 默认空实现，按需覆写
        }

        /**
         * 收到 DeepSeek 服务端工具块（如 deepseek_web_search / deepseek_read_url）
         *
         * @param block 服务端工具原始 JSON 节点
         */
        default void onServerToolBlock(JsonNode block) {
            // 默认空实现，按需覆写
        }

        /**
         * 收到解析后的联网/读链接引用来源
         *
         * @param citation 引用来源视图对象
         */
        default void onCitation(PaperChatCitationVO citation) {
            // 默认空实现，按需覆写
        }

        /**
         * 收到首轮自动生成的会话标题
         *
         * @param title 会话标题
         */
        default void onTitle(String title) {
            // 默认空实现，按需覆写
        }

        /**
         * 收到本轮 Token 用量统计
         *
         * @param usage Token 用量视图对象
         */
        default void onUsage(PaperChatUsageVO usage) {
            // 默认空实现，按需覆写
        }
    }

    /**
     * 自定义函数调用增量片段
     *
     * @param index          工具调用序号
     * @param id             工具调用 ID
     * @param type           工具类型（通常为 function）
     * @param nameDelta      函数名增量
     * @param argumentsDelta JSON 参数增量
     */
    public record ToolCallDelta(
            int index,
            String id,
            String type,
            String nameDelta,
            String argumentsDelta
    ) {
    }

    /**
     * 完整合并后的自定义函数调用
     *
     * @param id        工具调用 ID
     * @param type      工具类型（function）
     * @param name      函数名
     * @param arguments 完整 JSON 参数字符串
     */
    public record ToolCall(
            String id,
            String type,
            String name,
            String arguments
    ) {
        /**
         * 转换为可回传给 DeepSeek {@code messages[].tool_calls} 的标准请求结构
         *
         * @return 标准 tool_call Map
         */
        public Map<String, Object> toRequestMap() {
            Map<String, Object> fn = new LinkedHashMap<>();
            fn.put("name", name == null ? "" : name);
            fn.put("arguments", arguments == null ? "{}" : arguments);

            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", id == null ? "" : id);
            map.put("type", StringUtils.hasText(type) ? type : "function");
            map.put("function", fn);
            return map;
        }
    }

    /**
     * 单轮流式对话聚合结果
     *
     * @param content          完整可见回复正文
     * @param reasoningContent 完整思考过程原文
     * @param toolCalls        完整合并后的自定义函数调用列表
     * @param serverToolCalls  服务端工具调用原始块列表（多轮回传与落库）
     * @param rawAnnotations   原始 annotations 引用元数据列表
     * @param citations        去重后的前端展示用引用来源列表
     * @param generatedTitle   自动生成的会话标题（可能为 null）
     * @param finishReason     结束原因（stop / tool_calls / length 等）
     * @param usage            Token 用量统计（含前缀缓存命中）
     * @param cancelled        是否被客户端中断取消
     */
    public record ChatStreamResult(
            String content,
            String reasoningContent,
            List<ToolCall> toolCalls,
            List<Map<String, Object>> serverToolCalls,
            List<Map<String, Object>> rawAnnotations,
            List<PaperChatCitationVO> citations,
            String generatedTitle,
            String finishReason,
            PaperChatUsageVO usage,
            boolean cancelled
    ) {
        /**
         * 构造已取消的空结果
         *
         * @return 空的已取消结果
         */
        public static ChatStreamResult cancelledEmpty() {
            return new ChatStreamResult(
                    "",
                    "",
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    null,
                    "cancelled",
                    null,
                    true
            );
        }

        /**
         * 判断本轮是否包含需要后端继续执行的自定义工具调用
         *
         * @return true 表示模型请求调用自定义函数
         */
        public boolean hasToolCalls() {
            return toolCalls != null && !toolCalls.isEmpty();
        }

        /**
         * 组装符合 DeepSeek 多轮规范的 assistant 回传消息结构
         *
         * @param includeReasoningAndTools 是否回传 reasoning_content 与 tool_calls（工具循环内或含工具调用轮次必须为 true）
         * @return 标准 assistant message Map
         */
        public Map<String, Object> toAssistantMessageMap(boolean includeReasoningAndTools) {
            Map<String, Object> msg = new LinkedHashMap<>();
            msg.put("role", "assistant");
            msg.put("content", content != null ? content : "");
            if (includeReasoningAndTools) {
                if (StringUtils.hasText(reasoningContent)) {
                    msg.put("reasoning_content", reasoningContent);
                }
                if (toolCalls != null && !toolCalls.isEmpty()) {
                    List<Map<String, Object>> rawTools = new ArrayList<>(toolCalls.size());
                    for (ToolCall tc : toolCalls) {
                        rawTools.add(tc.toRequestMap());
                    }
                    msg.put("tool_calls", rawTools);
                }
            }
            if (serverToolCalls != null && !serverToolCalls.isEmpty()) {
                msg.put("server_tool_calls", serverToolCalls);
            }
            return msg;
        }
    }

}
