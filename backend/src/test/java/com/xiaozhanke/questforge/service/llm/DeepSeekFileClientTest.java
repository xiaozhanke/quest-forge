package com.xiaozhanke.questforge.service.llm;

import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.LlmClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * {@link DeepSeekFileClient} 单元测试，校验参考文件格式/大小限制、purpose 推导及 DeepSeek /files 同步解析协议。
 *
 * @author xiaozhanke
 */
class DeepSeekFileClientTest {

    private MockRestServiceServer mockServer;
    private DeepSeekFileClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        client = new DeepSeekFileClient(builder.build(), JsonMapper.builder().build());
    }

    @Test
    void 上传PDF自动使用rich_layout_recognition并正确剥离v1端点() {
        String apiResponse = """
                {
                  "id": "file-api-abc123",
                  "object": "file",
                  "bytes": 1024,
                  "filename": "2026上海高二物理真题.pdf",
                  "purpose": "rich_layout_recognition",
                  "status": "processed"
                }
                """;

        mockServer.expect(requestTo("https://api.deepseek.com/files"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sk-file-key"))
                .andExpect(content().string(containsString("name=\"purpose\"")))
                .andExpect(content().string(containsString("rich_layout_recognition")))
                .andExpect(content().string(containsString("name=\"file\"")))
                .andRespond(withSuccess(apiResponse, MediaType.APPLICATION_JSON));

        byte[] pdfBytes = "%PDF-1.7 mock content".getBytes(StandardCharsets.UTF_8);
        DeepSeekFileClient.UploadedFileResult result = client.uploadAndParse(
                pdfBytes,
                "2026上海高二物理真题.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                null,
                "sk-file-key",
                "https://api.deepseek.com/v1/"
        );

        assertThat(result.fileId()).isEqualTo("file-api-abc123");
        assertThat(result.filename()).isEqualTo("2026上海高二物理真题.pdf");
        assertThat(result.purpose()).isEqualTo(DeepSeekFileClient.PURPOSE_RICH_LAYOUT);
        assertThat(result.status()).isEqualTo("processed");
        mockServer.verify();
    }

    @Test
    void 上传纯文本与图片自动推导user_data且支持PDF显式覆盖purpose() {
        assertThat(client.resolvePurpose("教学大纲.md", null))
                .isEqualTo(DeepSeekFileClient.PURPOSE_USER_DATA);
        assertThat(client.resolvePurpose("参考材料.txt", "text_recognition"))
                .isEqualTo(DeepSeekFileClient.PURPOSE_USER_DATA);
        assertThat(client.resolvePurpose("知识点清单.xlsx", null))
                .isEqualTo(DeepSeekFileClient.PURPOSE_USER_DATA);
        assertThat(client.resolvePurpose("实验装置图.PNG", null))
                .isEqualTo(DeepSeekFileClient.PURPOSE_USER_DATA);
        assertThat(client.resolvePurpose("实验装置图.PNG", "rich_layout_recognition"))
                .isEqualTo(DeepSeekFileClient.PURPOSE_RICH_LAYOUT);
        assertThat(client.resolvePurpose("真题卷.pdf", "text_recognition"))
                .isEqualTo(DeepSeekFileClient.PURPOSE_TEXT);

        assertThatThrownBy(() -> client.resolvePurpose("教学大纲.md", "invalid_purpose"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不支持的文件解析用途");
    }

    @Test
    void 非法格式与超限体积直接拦截抛出业务异常() {
        assertThatThrownBy(() -> client.validateFile("malware.exe", 1024))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不支持的参考文件格式");

        assertThatThrownBy(() -> client.validateFile("empty.pdf", 0))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能为空");

        assertThatThrownBy(() -> client.validateFile("huge.png", DeepSeekFileClient.MAX_IMAGE_BYTES + 1))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("20 MiB");

        assertThatThrownBy(() -> client.validateFile("huge.pdf", DeepSeekFileClient.MAX_DOCUMENT_BYTES + 1))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("50 MiB");
    }

    @Test
    void apiKey为空与上游401和402错误正确映射为LlmClientException() {
        byte[] txtBytes = "hello".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> client.uploadAndParse(txtBytes, "notes.txt", "text/plain", null, " ", null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> assertThat(((LlmClientException) ex).getStatusCode()).isEqualTo(401));

        mockServer.expect(requestTo("https://api.deepseek.com/files"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> client.uploadAndParse(txtBytes, "notes.txt", "text/plain", null, "bad-key", null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(401);
                    assertThat(llmEx.getFriendlyMessage()).contains("认证失败");
                });
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo("https://api.deepseek.com/files"))
                .andRespond(withStatus(HttpStatus.PAYMENT_REQUIRED));
        assertThatThrownBy(() -> client.uploadAndParse(txtBytes, "notes.txt", "text/plain", null, "no-money", null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(402);
                    assertThat(llmEx.getFriendlyMessage()).contains("余额不足");
                });
        mockServer.verify();
    }

    @Test
    void 上游返回HTTP200内嵌错误或缺少file_id时抛出502异常() {
        byte[] txtBytes = "content".getBytes(StandardCharsets.UTF_8);

        mockServer.expect(requestTo("https://api.deepseek.com/files"))
                .andRespond(withSuccess("{\"error\":{\"message\":\"encrypted pdf not supported\"}}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.uploadAndParse(txtBytes, "locked.pdf", "application/pdf", null, "sk-ok", null))
                .isInstanceOf(LlmClientException.class)
                .satisfies(ex -> {
                    LlmClientException llmEx = (LlmClientException) ex;
                    assertThat(llmEx.getStatusCode()).isEqualTo(502);
                    assertThat(llmEx.getFriendlyMessage()).contains("encrypted pdf not supported");
                });
        mockServer.verify();
    }

}
