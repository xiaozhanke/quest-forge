package com.xiaozhanke.questforge.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * {@link AiClient} 请求体构造行为测试。
 *
 * <p>重点验证：apiKey 为空 / 空白字符串时不写入请求体，避免把无效 Key 透传给 ai-service。
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class AiClientTest {

    private static final String AI_SERVICE_URL = "http://ai.local";
    private static final String CALLBACK_URL_BASE = "http://backend.local/api/webhook/paper-analysis";

    @Mock
    private RestClient.Builder builder;

    @Mock
    private RestClient restClient;

    @Mock
    private RestClient.RequestBodyUriSpec uriSpec;

    @Mock
    private RestClient.RequestBodySpec bodySpec;

    @Mock
    private RestClient.ResponseSpec responseSpec;

    private AiClient aiClient;

    @BeforeEach
    void setUp() {
        when(builder.requestFactory(any())).thenReturn(builder);
        when(builder.build()).thenReturn(restClient);
        aiClient = new AiClient(builder);
        ReflectionTestUtils.setField(aiClient, "aiServiceUrl", AI_SERVICE_URL);
        ReflectionTestUtils.setField(aiClient, "callbackUrlBase", CALLBACK_URL_BASE);

        when(restClient.post()).thenReturn(uriSpec);
        when(uriSpec.uri(any(URI.class))).thenReturn(bodySpec);
        when(bodySpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(bodySpec);
        when(bodySpec.body(any(Object.class))).thenReturn(bodySpec);
        when(bodySpec.retrieve()).thenReturn(responseSpec);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 提供有效_apiKey_时写入请求体() {
        aiClient.analyzePaper(42L, "/abs/p.pdf", "sk-real-key");

        Map<String, String> body = captureBody();
        assertThat(body)
                .containsEntry("file_path", "/abs/p.pdf")
                .containsEntry("api_key", "sk-real-key");
    }

    @Test
    @SuppressWarnings("unchecked")
    void apiKey_为_null_时不写入请求体() {
        aiClient.analyzePaper(42L, "/abs/p.pdf", null);

        Map<String, String> body = captureBody();
        assertThat(body)
                .containsEntry("file_path", "/abs/p.pdf")
                .doesNotContainKey("api_key");
    }

    @Test
    @SuppressWarnings("unchecked")
    void apiKey_为空白字符串_时不写入请求体() {
        aiClient.analyzePaper(42L, "/abs/p.pdf", "   ");

        Map<String, String> body = captureBody();
        assertThat(body).doesNotContainKey("api_key");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 回调地址带上_paperId_作为路径段() {
        aiClient.analyzePaper(99L, "/abs/p.pdf", "sk-real-key");

        Map<String, String> body = captureBody();
        assertThat(body).containsEntry("callback_url", CALLBACK_URL_BASE + "/99");
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> captureBody() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(bodySpec).body(captor.capture());
        Object value = captor.getValue();
        assertThat(value).isInstanceOf(Map.class);
        return (Map<String, String>) value;
    }
}
