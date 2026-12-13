package com.xiaozhanke.questforge.service.llm;

import com.sun.net.httpserver.HttpServer;
import com.xiaozhanke.questforge.exception.LlmClientException;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatCitationVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatUsageVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link DeepSeekChatClient} 单元测试，使用本地真实 HTTP SSE 服务器校验流式事件解析、
 * DeepSeek 协议参数互斥规则、多轮回传结构、错误映射与客户端中断取消机制。
 *
 * @author xiaozhanke
 */
class DeepSeekChatClientTest {

    private ObjectMapper objectMapper;
    private DeepSeekChatClient client;
    private HttpServer mockServer;
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        objectMapper = JsonMapper.builder().build();
        client = new DeepSeekChatClient(objectMapper);
        mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockServer.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        mockServer.start();
        baseUrl = "http://127.0.0.1:" + mockServer.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (mockServer != null) {
            mockServer.stop(0);
        }
    }

    @Test
    void 完整解析SSE流中的thinking_content_toolCalls_serverToolBlocks_citations_title与usage() throws Exception {
        AtomicReference<String> capturedAuth = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        String ssePayload = String.join("\n",
                ": keep-alive",
                "data: {\"id\":\"chatcmpl-1\",\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"先检查细目表难度分布\"}}]}",
                "",
                "data: {\"id\":\"chatcmpl-1\",\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"，再检索最新物理情境。\",\"server_tool_calls\":[{\"index\":0,\"id\":\"st_1\",\"type\":\"deepseek_web_search\",\"query\":\"2026上海物理等级考\"}]}}]}",
                "",
                "data: {\"id\":\"chatcmpl-1\",\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_001\",\"type\":\"function\",\"function\":{\"name\":\"get_paper_specification\",\"arguments\":\"{\\\"paper\"}}]}}]}",
                "",
                "data: {\"id\":\"chatcmpl-1\",\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"Id\\\":12}\"}}]}}]}",
                "",
                "data: {\"id\":\"chatcmpl-1\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"根据当前多维细目表，\",\"annotations\":[{\"type\":\"url_citation\",\"url_citation\":{\"title\":\"上海市教育考试院\",\"url\":\"https://www.shmeea.edu.cn/test\",\"snippet\":\"等级考命题要求\"}}]}}]}",
                "",
                "data: {\"id\":\"chatcmpl-1\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"建议提高第3题区分度。\"},\"finish_reason\":\"tool_calls\"}]}",
                "",
                "data: {\"id\":\"chatcmpl-1\",\"title\":\"高二物理期末卷-细目表优化\",\"choices\":[],\"usage\":{\"prompt_tokens\":18200,\"prompt_cache_hit_tokens\":17500,\"prompt_cache_miss_tokens\":700,\"completion_tokens\":920,\"completion_tokens_details\":{\"reasoning_tokens\":310},\"total_tokens\":19120}}",
                "",
                "data: [DONE]",
                ""
        );

        mockServer.createContext("/chat/completions", exchange -> {
            capturedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream; charset=utf-8");
            byte[] bytes = ssePayload.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        List<String> thinkingChunks = new ArrayList<>();
        List<String> contentChunks = new ArrayList<>();
        List<PaperChatCitationVO> citationEvents = new ArrayList<>();
        AtomicReference<String> titleEvent = new AtomicReference<>();
        AtomicReference<PaperChatUsageVO> usageEvent = new AtomicReference<>();
        List<JsonNode> serverBlockEvents = new ArrayList<>();

        DeepSeekChatClient.ChatStreamRequest request = DeepSeekChatClient.ChatStreamRequest.builder()
                .apiKey("sk-stream-key")
                .baseUrl(baseUrl)
                .thinkingEnabled(true)
                .reasoningEffort("high")
                // 开启思考模式时即使误传 temperature，客户端也必须过滤掉
                .temperature(0.9d)
                .enableTitle(true)
                .messages(List.of(
                        Map.of("role", "system", "content", "上海命题规范"),
                        Map.of("role", "user", "content", "帮我诊断本卷细目表")
                ))
                .tools(List.of(
                        Map.of("type", "deepseek_web_search"),
                        Map.of("type", "function", "function", Map.of("name", "get_paper_specification"))
                ))
                .build();

        DeepSeekChatClient.ChatStreamResult result = client.streamChat(
                request,
                new DeepSeekChatClient.ChatStreamListener() {
                    @Override
                    public void onThinkingDelta(String delta) {
                        thinkingChunks.add(delta);
                    }

                    @Override
                    public void onContentDelta(String delta) {
                        contentChunks.add(delta);
                    }

                    @Override
                    public void onServerToolBlock(JsonNode block) {
                        serverBlockEvents.add(block);
                    }

                    @Override
                    public void onCitation(PaperChatCitationVO citation) {
                        citationEvents.add(citation);
                    }

                    @Override
                    public void onTitle(String title) {
                        titleEvent.set(title);
                    }

                    @Override
                    public void onUsage(PaperChatUsageVO usage) {
                        usageEvent.set(usage);
                    }
                },
                null
        );

        // 1. 校验请求协议体：默认 deepseek-flash、开启 thinking 时不传 temperature
        assertThat(capturedAuth.get()).isEqualTo("Bearer sk-stream-key");
        JsonNode sentJson = objectMapper.readTree(capturedBody.get());
        assertThat(sentJson.path("model").asString()).isEqualTo("deepseek-flash");
        assertThat(sentJson.path("stream").asBoolean()).isTrue();
        assertThat(sentJson.path("thinking").path("type").asString()).isEqualTo("enabled");
        assertThat(sentJson.path("reasoning_effort").asString()).isEqualTo("high");
        assertThat(sentJson.has("temperature")).isFalse();
        assertThat(sentJson.has("top_p")).isFalse();
        assertThat(sentJson.has("presence_penalty")).isFalse();
        assertThat(sentJson.has("frequency_penalty")).isFalse();
        assertThat(sentJson.path("title").path("enabled").asBoolean()).isTrue();
        assertThat(sentJson.path("safety_check").path("level").asString()).isEqualTo("high");
        assertThat(sentJson.path("stream_options").path("include_usage").asBoolean()).isTrue();

        // 2. 校验流式回调与聚合结果
        assertThat(thinkingChunks).containsExactly("先检查细目表难度分布", "，再检索最新物理情境。");
        assertThat(contentChunks).containsExactly("根据当前多维细目表，", "建议提高第3题区分度。");
        assertThat(result.reasoningContent()).isEqualTo("先检查细目表难度分布，再检索最新物理情境。");
        assertThat(result.content()).isEqualTo("根据当前多维细目表，建议提高第3题区分度。");
        assertThat(result.finishReason()).isEqualTo("tool_calls");
        assertThat(result.cancelled()).isFalse();

        // 3. 校验增量拼接的自定义工具调用与服务端工具块
        assertThat(result.hasToolCalls()).isTrue();
        assertThat(result.toolCalls()).hasSize(1);
        DeepSeekChatClient.ToolCall toolCall = result.toolCalls().getFirst();
        assertThat(toolCall.id()).isEqualTo("call_001");
        assertThat(toolCall.name()).isEqualTo("get_paper_specification");
        assertThat(toolCall.arguments()).isEqualTo("{\"paperId\":12}");

        assertThat(serverBlockEvents).hasSize(1);
        assertThat(result.serverToolCalls()).hasSize(1);
        assertThat(result.serverToolCalls().getFirst()).containsEntry("type", "deepseek_web_search");

        // 4. 校验引用、标题、用量与多轮 assistant 回传 Map
        assertThat(citationEvents).hasSize(1);
        assertThat(result.citations().getFirst().getTitle()).isEqualTo("上海市教育考试院");
        assertThat(result.citations().getFirst().getUrl()).isEqualTo("https://www.shmeea.edu.cn/test");
        assertThat(titleEvent.get()).isEqualTo("高二物理期末卷-细目表优化");
        assertThat(result.generatedTitle()).isEqualTo("高二物理期末卷-细目表优化");
        assertThat(usageEvent.get()).isNotNull();
        assertThat(result.usage().getPromptTokens()).isEqualTo(18200);
        assertThat(result.usage().getCacheHitTokens()).isEqualTo(17500);
        assertThat(result.usage().getCacheMissTokens()).isEqualTo(700);
        assertThat(result.usage().getCompletionTokens()).isEqualTo(920);
        assertThat(result.usage().getReasoningTokens()).isEqualTo(310);

        Map<String, Object> assistantWithTools = result.toAssistantMessageMap(true);
        assertThat(assistantWithTools).containsKeys("role", "content", "reasoning_content", "tool_calls", "server_tool_calls");

        Map<String, Object> assistantPlain = result.toAssistantMessageMap(false);
        assertThat(assistantPlain).containsKeys("role", "content", "server_tool_calls");
        assertThat(assistantPlain).doesNotContainKeys("reasoning_content", "tool_calls");
    }

    @Test
    void 关闭思考模式时发送thinking_disabled与默认temperature0_4() {
        DeepSeekChatClient.ChatStreamRequest request = DeepSeekChatClient.ChatStreamRequest.builder()
                .apiKey("sk-key")
                .thinkingEnabled(false)
                .messages(List.of(Map.of("role", "user", "content", "润色一下题干")))
                .build();

        Map<String, Object> body = client.buildRequestBody(request);
        assertThat(body.get("model")).isEqualTo("deepseek-flash");
        assertThat(body.get("thinking")).isEqualTo(Map.of("type", "disabled"));
        assertThat(body.get("temperature")).isEqualTo(0.4d);
        assertThat(body).doesNotContainKey("reasoning_effort");
    }

    @Test
    void 状态码401与402以及流内error正确抛出LlmClientException() {
        mockServer.createContext("/err401/chat/completions", exchange -> {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });
        mockServer.createContext("/err402/chat/completions", exchange -> {
            exchange.sendResponseHeaders(402, -1);
            exchange.close();
        });
        mockServer.createContext("/errStream/chat/completions", exchange -> {
            String payload = "data: {\"error\":{\"code\":400,\"message\":\"invalid tools schema\"}}\n\n";
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        DeepSeekChatClient.ChatStreamRequest req401 = DeepSeekChatClient.ChatStreamRequest.builder()
                .apiKey("bad-key")
                .baseUrl(baseUrl + "/err401")
                .messages(List.of(Map.of("role", "user", "content", "hi")))
                .build();
        assertThatThrownBy(() -> client.streamChat(req401, null, null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(401);
                    assertThat(llmEx.getFriendlyMessage()).contains("认证失败");
                });

        DeepSeekChatClient.ChatStreamRequest req402 = DeepSeekChatClient.ChatStreamRequest.builder()
                .apiKey("no-balance")
                .baseUrl(baseUrl + "/err402")
                .messages(List.of(Map.of("role", "user", "content", "hi")))
                .build();
        assertThatThrownBy(() -> client.streamChat(req402, null, null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(402);
                    assertThat(llmEx.getFriendlyMessage()).contains("余额不足");
                });

        DeepSeekChatClient.ChatStreamRequest reqStreamErr = DeepSeekChatClient.ChatStreamRequest.builder()
                .apiKey("sk-ok")
                .baseUrl(baseUrl + "/errStream")
                .messages(List.of(Map.of("role", "user", "content", "hi")))
                .build();
        assertThatThrownBy(() -> client.streamChat(reqStreamErr, null, null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(400);
                    assertThat(llmEx.getFriendlyMessage()).contains("invalid tools schema");
                });
    }

    @Test
    void 客户端调用StreamCancellation立即中止上游SSE并保留已生成内容() throws Exception {
        CountDownLatch serverBlocked = new CountDownLatch(1);
        CountDownLatch releaseServer = new CountDownLatch(1);

        mockServer.createContext("/slow/chat/completions", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream; charset=utf-8");
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream os = exchange.getResponseBody()) {
                String chunk1 = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"第一段已输出\"}}]}\n\n";
                os.write(chunk1.getBytes(StandardCharsets.UTF_8));
                os.flush();
                serverBlocked.countDown();
                // 模拟上游长时间生成，等待测试结束或流被关闭
                releaseServer.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // 客户端主动断开连接属于预期行为
            }
        });

        DeepSeekChatClient.StreamCancellation cancellation = new DeepSeekChatClient.StreamCancellation();
        DeepSeekChatClient.ChatStreamRequest request = DeepSeekChatClient.ChatStreamRequest.builder()
                .apiKey("sk-cancel")
                .baseUrl(baseUrl + "/slow")
                .messages(List.of(Map.of("role", "user", "content", "请写长篇分析")))
                .build();

        long startMs = System.currentTimeMillis();
        DeepSeekChatClient.ChatStreamResult result = client.streamChat(
                request,
                new DeepSeekChatClient.ChatStreamListener() {
                    @Override
                    public void onContentDelta(String delta) {
                        cancellation.cancel();
                    }
                },
                cancellation
        );
        long elapsedMs = System.currentTimeMillis() - startMs;
        releaseServer.countDown();

        assertThat(serverBlocked.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(result.cancelled()).isTrue();
        assertThat(result.content()).isEqualTo("第一段已输出");
        assertThat(elapsedMs).isLessThan(3000L);
    }

}
