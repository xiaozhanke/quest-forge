package com.xiaozhanke.questforge.llm;

import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * {@link OpenAiCompatibleLlmClient} 单元测试，使用 {@link MockRestServiceServer} 校验请求格式与错误重试。
 *
 * @author xiaozhanke
 */
class OpenAiCompatibleLlmClientTest {

    private MockRestServiceServer mockServer;
    private OpenAiCompatibleLlmClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        client = new OpenAiCompatibleLlmClient(builder.build(), JsonMapper.builder().build(), 2, 0L);
    }

    @Test
    void 正确发送_JsonObject_请求体与认证头并提取内容() {
        String apiResponse = """
                {
                  "id": "chatcmpl-123",
                  "choices": [
                    {
                      "index": 0,
                      "message": {
                        "role": "assistant",
                        "content": "{\\"items\\":[{\\"itemType\\":\\"SECTION\\",\\"name\\":\\"一、选择题\\"}]}"
                      }
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sk-test-key"))
                .andExpect(header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(jsonPath("$.model").value("deepseek-chat"))
                .andExpect(jsonPath("$.response_format.type").value("json_object"))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[0].content").value("系统提示"))
                .andExpect(jsonPath("$.messages[1].role").value("user"))
                .andExpect(jsonPath("$.messages[1].content").value("用户输入"))
                .andRespond(withSuccess(apiResponse, MediaType.APPLICATION_JSON));

        String result = client.completeJson("系统提示", "用户输入", "sk-test-key", "https://api.deepseek.com/", "");

        assertThat(result).contains("SECTION").contains("一、选择题");
        mockServer.verify();
    }

    @Test
    void apiKey_为空时直接拦截并抛出_401_异常() {
        assertThatThrownBy(() -> client.completeJson("sys", "usr", "  ", null, null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(401);
                    assertThat(llmEx.getFriendlyMessage()).contains("API Key");
                });
    }

    @Test
    void 状态码_401_与_402_直接映射中文异常且不重试() {
        mockServer.expect(times(1), requestTo("https://llm.local/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.completeJson("sys", "usr", "bad-key", "https://llm.local/v1", "gpt-4o"))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(401);
                    assertThat(llmEx.getFriendlyMessage()).contains("认证失败");
                });
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(times(1), requestTo("https://llm.local/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.PAYMENT_REQUIRED));

        assertThatThrownBy(() -> client.completeJson("sys", "usr", "no-balance", "https://llm.local/v1", "gpt-4o"))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(402);
                    assertThat(llmEx.getFriendlyMessage()).contains("余额不足");
                });
        mockServer.verify();
    }

    @Test
    void 状态码_429_触发轻量重试并在恢复后成功返回() {
        String okResponse = """
                {"choices":[{"message":{"content":"{\\"ok\\":true}"}}]}
                """;
        mockServer.expect(times(1), requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        mockServer.expect(times(1), requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withSuccess(okResponse, MediaType.APPLICATION_JSON));

        String result = client.completeJson("sys", "usr", "sk-ok", null, null);
        assertThat(result).isEqualTo("{\"ok\":true}");
        mockServer.verify();
    }

    @Test
    void 状态码_503_重试耗尽后抛出_503_友好异常() {
        mockServer.expect(times(3), requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.completeJson("sys", "usr", "sk-ok", null, null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(503);
                    assertThat(llmEx.getFriendlyMessage()).contains("暂时不可用");
                });
        mockServer.verify();
    }

    @Test
    void 响应缺少_choices_时抛出_502_异常() {
        mockServer.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withSuccess("{\"choices\":[]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.completeJson("sys", "usr", "sk-ok", null, null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> assertThat(((LlmClientException) ex).getStatusCode()).isEqualTo(502));
    }
}
