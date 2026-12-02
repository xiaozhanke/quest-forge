package com.xiaozhanke.questforge.service.parser;

import com.xiaozhanke.questforge.enums.FileBizType;
import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import com.xiaozhanke.questforge.config.properties.DocWorkerProperties;

/**
 * {@link RemoteDocWorkerParser} HTTP 流水线、ZIP 解压与图片链接重写单元测试
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class RemoteDocWorkerParserTest {

    @Mock
    private FileStorageService fileStorageService;

    private MockRestServiceServer server;
    private RemoteDocWorkerParser parser;

    @BeforeEach
    void setUp() {
        DocWorkerProperties props = new DocWorkerProperties();
        props.setUrl("http://worker.local");
        props.setInternalToken("secret-token");
        props.setPollIntervalMs(0L);
        props.setTimeoutMs(5000L);

        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        parser = new RemoteDocWorkerParser(builder.build(), fileStorageService, props);
    }

    @Test
    void 提交任务轮询拉取ZIP并入库图片重写Markdown后清理Worker目录() throws Exception {
        server.expect(requestTo("http://worker.local/api/v1/tasks/parse"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", "secret-token"))
                .andRespond(withStatus(HttpStatus.ACCEPTED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskId\":\"task-001\"}"));

        server.expect(requestTo("http://worker.local/api/v1/tasks/task-001"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Token", "secret-token"))
                .andRespond(withSuccess("{\"taskId\":\"task-001\",\"status\":\"PROCESSING\",\"progress\":55}",
                        MediaType.APPLICATION_JSON));

        server.expect(requestTo("http://worker.local/api/v1/tasks/task-001"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Token", "secret-token"))
                .andRespond(withSuccess("{\"taskId\":\"task-001\",\"status\":\"COMPLETED\",\"progress\":100}",
                        MediaType.APPLICATION_JSON));

        byte[] zipBytes = buildZip(Map.of(
                "content.md", ("题目图1：\n![实验图](images/fig1.png)\n图2：<img src=\"./images/fig1_detail.jpg\" />")
                        .getBytes(StandardCharsets.UTF_8),
                "images/fig1.png", "png-data".getBytes(StandardCharsets.UTF_8),
                "images/fig1_detail.jpg", "jpg-data".getBytes(StandardCharsets.UTF_8),
                "../evil.txt", "ignored".getBytes(StandardCharsets.UTF_8)
        ));

        server.expect(requestTo("http://worker.local/api/v1/tasks/task-001/result"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Token", "secret-token"))
                .andRespond(withSuccess(zipBytes, MediaType.parseMediaType("application/zip")));

        server.expect(requestTo("http://worker.local/api/v1/tasks/task-001"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header("X-Internal-Token", "secret-token"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        when(fileStorageService.storeBytes(any(), eq("fig1.png"), eq(MediaType.IMAGE_PNG_VALUE),
                eq(FileBizType.QUESTION_IMAGE))).thenReturn(101L);
        when(fileStorageService.storeBytes(any(), eq("fig1_detail.jpg"), eq(MediaType.IMAGE_JPEG_VALUE),
                eq(FileBizType.QUESTION_IMAGE))).thenReturn(102L);

        List<Integer> progressUpdates = new ArrayList<>();
        ParsedDocument result = parser.parse(
                new ByteArrayResource("pdf-content".getBytes(StandardCharsets.UTF_8)),
                "2026生物等级考.pdf",
                ImportFileType.PDF,
                (taskId, progress) -> progressUpdates.add(progress)
        );

        server.verify();
        assertThat(result.workerTaskId()).isEqualTo("task-001");
        assertThat(result.markdown()).contains("![实验图](/api/files/101)");
        assertThat(result.markdown()).contains("<img src=\"/api/files/102\" />");
        assertThat(result.imageFileIds()).containsEntry("fig1.png", 101L).containsEntry("fig1_detail.jpg", 102L);
        assertThat(progressUpdates).contains(5, 55, 95);
        verify(fileStorageService).storeBytes(any(), eq("fig1.png"), eq(MediaType.IMAGE_PNG_VALUE),
                eq(FileBizType.QUESTION_IMAGE));
    }

    @Test
    void worker返回FAILED状态时抛出异常并依然触发清理任务目录() {
        server.expect(requestTo("http://worker.local/api/v1/tasks/parse"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.ACCEPTED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"taskId\":\"task-err\"}"));

        server.expect(requestTo("http://worker.local/api/v1/tasks/task-err"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"taskId\":\"task-err\",\"status\":\"FAILED\",\"progress\":20,\"error\":\"PDF损坏\"}",
                        MediaType.APPLICATION_JSON));

        server.expect(requestTo("http://worker.local/api/v1/tasks/task-err"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> parser.parse(
                        new ByteArrayResource("broken".getBytes(StandardCharsets.UTF_8)),
                        "broken.pdf",
                        ImportFileType.PDF,
                        null
                ))
                .withMessageContaining("PDF损坏");

        server.verify();
    }

    private byte[] buildZip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }

}
