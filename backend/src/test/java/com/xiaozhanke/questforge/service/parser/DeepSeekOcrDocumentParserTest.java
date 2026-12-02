package com.xiaozhanke.questforge.service.parser;

import com.xiaozhanke.questforge.config.properties.DeepSeekProperties;
import com.xiaozhanke.questforge.enums.FileBizType;
import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.service.FileStorageService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import com.xiaozhanke.questforge.config.properties.DocWorkerProperties;

/**
 * {@link DeepSeekOcrDocumentParser} 单元测试：覆盖 PDF 直连 OCR 裁图、DOCX 先转 PDF 再 OCR、
 * HTTP 200 内嵌 error 处理、401/429 状态码映射及空 API Key 校验。
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class DeepSeekOcrDocumentParserTest {

    @Mock
    private FileStorageService fileStorageService;

    private MockRestServiceServer mockServer;
    private DeepSeekOcrDocumentParser parser;

    @BeforeEach
    void setUp() {
        DocWorkerProperties workerProps = new DocWorkerProperties();
        workerProps.setUrl("http://worker.local");
        workerProps.setInternalToken("secret-token");

        DeepSeekProperties dsProps = new DeepSeekProperties();
        dsProps.setBaseUrl("https://api.deepseek.com/v1");
        dsProps.setRenderDpi(100);

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        parser = new DeepSeekOcrDocumentParser(
                builder.build(),
                fileStorageService,
                workerProps,
                dsProps,
                new PdfRegionCropper(),
                new DeepSeekOcrMarkupProcessor(),
                JsonMapper.builder().build()
        );
    }

    @Test
    void pdf_直连_DeepSeek_OCR_并按坐标精准裁图落盘() throws Exception {
        byte[] pdfBytes = createSamplePdfWithDrawnRect();
        String ocrResponse = """
                \n\n
                {
                  "id": "ocr-pdf-001",
                  "object": "ocr.result",
                  "page_count": 1,
                  "pages": [
                    {
                      "index": 0,
                      "text": "<｜ref｜>text<｜/ref｜><｜box｜>[[50, 50, 950, 120]]<｜/box｜>\\n1. 下图是实验装置：\\n<｜ref｜>image<｜/ref｜><｜box｜>[[100, 150, 800, 600]]<｜/box｜>",
                      "finish_reason": "stop"
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo("https://api.deepseek.com/v1/tools/ocr"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sk-user-001"))
                .andRespond(withSuccess(ocrResponse, MediaType.APPLICATION_JSON));

        when(fileStorageService.storeBytes(any(), eq("page_1_img_1.png"),
                eq(MediaType.IMAGE_PNG_VALUE), eq(FileBizType.QUESTION_IMAGE))).thenReturn(701L);

        List<Integer> progressList = new ArrayList<>();
        ParsedDocument parsed = parser.parse(
                new ByteArrayResource(pdfBytes),
                "bio_2025.pdf",
                ImportFileType.PDF,
                "sk-user-001",
                (id, p) -> progressList.add(p)
        );

        mockServer.verify();
        assertThat(parser.requiresApiKey()).isTrue();
        assertThat(parsed.workerTaskId()).isEqualTo("ocr-pdf-001");
        assertThat(parsed.imageFileIds()).containsEntry("page_1_img_1.png", 701L);
        assertThat(parsed.markdown())
                .contains("1. 下图是实验装置：")
                .contains("![](/api/files/701)")
                .doesNotContain("<｜ref｜>");
        assertThat(progressList).containsExactly(5, 15, 70, 95);
        verify(fileStorageService).storeBytes(any(), eq("page_1_img_1.png"),
                eq(MediaType.IMAGE_PNG_VALUE), eq(FileBizType.QUESTION_IMAGE));
    }

    @Test
    void docx_先经_Worker_转_PDF_再调用_DeepSeek_OCR() throws Exception {
        byte[] convertedPdf = createSamplePdfWithDrawnRect();

        mockServer.expect(requestTo("http://worker.local/api/v1/convert/docx-to-pdf"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", "secret-token"))
                .andRespond(withSuccess(convertedPdf, MediaType.APPLICATION_PDF));

        String ocrResponse = """
                {
                  "id": "ocr-docx-002",
                  "object": "ocr.result",
                  "page_count": 1,
                  "pages": [
                    {
                      "index": 0,
                      "text": "2. 请写出呼吸作用总反应式。",
                      "finish_reason": "stop"
                    }
                  ]
                }
                """;
        mockServer.expect(requestTo("https://api.deepseek.com/v1/tools/ocr"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sk-user-002"))
                .andRespond(withSuccess(ocrResponse, MediaType.APPLICATION_JSON));

        ParsedDocument parsed = parser.parse(
                new ByteArrayResource("PK\u0003\u0004mock-docx".getBytes(StandardCharsets.UTF_8)),
                "exam.docx",
                ImportFileType.DOCX,
                "sk-user-002",
                null
        );

        mockServer.verify();
        assertThat(parsed.workerTaskId()).isEqualTo("ocr-docx-002");
        assertThat(parsed.markdown()).isEqualTo("2. 请写出呼吸作用总反应式。");
        assertThat(parsed.imageFileIds()).isEmpty();
    }

    @Test
    void http_200_内嵌_error_与_401_429_异常映射正确() throws Exception {
        byte[] pdfBytes = createSamplePdfWithDrawnRect();

        String embeddedError = """
                \n{"error":{"message":"The file is password-protected and cannot be processed.","type":"invalid_request_error","code":"password_protected"}}
                """;
        mockServer.expect(requestTo("https://api.deepseek.com/v1/tools/ocr"))
                .andRespond(withSuccess(embeddedError, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> parser.parse(
                new ByteArrayResource(pdfBytes), "locked.pdf", ImportFileType.PDF, "sk-ok", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("密码保护");

        mockServer.reset();
        mockServer.expect(times(1), requestTo("https://api.deepseek.com/v1/tools/ocr"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> parser.parse(
                new ByteArrayResource(pdfBytes), "a.pdf", ImportFileType.PDF, "bad-key", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("401");

        mockServer.reset();
        mockServer.expect(times(1), requestTo("https://api.deepseek.com/v1/tools/ocr"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        mockServer.expect(times(1), requestTo("https://api.deepseek.com/v1/tools/ocr"))
                .andRespond(withSuccess("{\"id\":\"ocr-retry-ok\",\"pages\":[{\"index\":0,\"text\":\"OK\",\"finish_reason\":\"stop\"}]}",
                        MediaType.APPLICATION_JSON));

        ParsedDocument retried = parser.parse(
                new ByteArrayResource(pdfBytes), "retry.pdf", ImportFileType.PDF, "sk-ok", null);
        assertThat(retried.markdown()).isEqualTo("OK");
        mockServer.verify();
    }

    @Test
    void 缺少_apiKey_时直接拦截() {
        assertThatThrownBy(() -> parser.parse(
                new ByteArrayResource(new byte[]{1}), "a.pdf", ImportFileType.PDF, " ", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("API Key");
    }

    private byte[] createSamplePdfWithDrawnRect() throws IOException {
        try (PDDocument doc = new PDDocument();
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.setNonStrokingColor(Color.DARK_GRAY);
                cs.addRect(60, 350, 300, 200);
                cs.fill();
            }
            doc.save(baos);
            return baos.toByteArray();
        }
    }
}
