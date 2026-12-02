package com.xiaozhanke.questforge.service.exporter;

import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.service.exporter.PaperExportPayload.ExportSection;
import com.xiaozhanke.questforge.config.properties.DocWorkerProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * {@link RemoteDocWorkerExporter} Doc Worker Word 导出客户端单元测试
 *
 * @author xiaozhanke
 */
class RemoteDocWorkerExporterTest {

    private MockRestServiceServer mockServer;
    private RemoteDocWorkerExporter exporter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();

        DocWorkerProperties props = new DocWorkerProperties();
        props.setUrl("http://localhost:6061");
        props.setInternalToken("test-internal-token");
        exporter = new RemoteDocWorkerExporter(builder.build(), props);
    }

    @Test
    void 携带内部令牌向DocWorker请求导出规范Word流() {
        byte[] fakeDocx = "PK-FAKE-DOCX-BYTES".getBytes(StandardCharsets.UTF_8);

        mockServer.expect(requestTo("http://localhost:6061/api/v1/export/paper"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", "test-internal-token"))
                .andExpect(jsonPath("$.mode").value("paper"))
                .andExpect(jsonPath("$.title").value("上海生物模拟卷"))
                .andExpect(jsonPath("$.images['/api/files/1001']").value("data:image/png;base64,AAAA"))
                .andRespond(withSuccess(fakeDocx,
                        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document")));

        PaperExportPayload payload = PaperExportPayload.builder()
                .mode("paper")
                .title("上海生物模拟卷")
                .subtitle("考试时间：60 分钟    满分：100 分")
                .sections(List.of(ExportSection.builder().name("一、选择题").build()))
                .images(Map.of("/api/files/1001", "data:image/png;base64,AAAA"))
                .build();

        byte[] result = exporter.exportPaper(payload);

        mockServer.verify();
        assertThat(result).isEqualTo(fakeDocx);
    }

    @Test
    void DocWorker返回服务端错误时包装抛出业务异常() {
        mockServer.expect(requestTo("http://localhost:6061/api/v1/export/paper"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        PaperExportPayload payload = PaperExportPayload.builder()
                .mode("answer")
                .title("异常测试")
                .build();

        assertThatThrownBy(() -> exporter.exportPaper(payload))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("调用文档导出服务失败");
    }

}
