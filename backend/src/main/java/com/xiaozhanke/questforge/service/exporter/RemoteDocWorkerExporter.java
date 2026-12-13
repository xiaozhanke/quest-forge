package com.xiaozhanke.questforge.service.exporter;

import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.config.properties.DocWorkerProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/**
 * 基于无状态 Python Doc Worker 的规范 Word 文档导出实现
 * <p>携带 X-Internal-Token 调用 {@code POST /api/v1/export/paper} 获取上海 A4 规范 Word 字节流。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class RemoteDocWorkerExporter implements DocumentExporter {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final String EXPORT_ENDPOINT = "/api/v1/export/paper";

    private final RestClient restClient;
    private final DocWorkerProperties properties;

    @Autowired
    public RemoteDocWorkerExporter(RestClient.Builder builder, DocWorkerProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(10).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(120).toMillis());
        this.restClient = builder.requestFactory(factory).build();
        this.properties = properties;
    }

    /**
     * 供单元测试注入定制化 RestClient（如绑定 MockRestServiceServer）的构造器
     */
    RemoteDocWorkerExporter(RestClient restClient, DocWorkerProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    @Override
    public byte[] exportPaper(PaperExportPayload payload) {
        if (payload == null) {
            throw new BusinessException("导出请求载荷不能为空");
        }
        String targetUrl = buildUrl(EXPORT_ENDPOINT);
        try {
            byte[] bytes = restClient.post()
                    .uri(targetUrl)
                    .header(INTERNAL_TOKEN_HEADER, properties.getInternalToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(byte[].class);

            if (bytes == null || bytes.length == 0) {
                throw new BusinessException("Doc Worker 未返回有效的导出文档内容");
            }
            log.info("Doc Worker 导出文档成功: [mode={}, format={}, title={}, bytes={}]",
                    payload.getMode(), payload.getOutputFormat(), payload.getTitle(), bytes.length);
            return bytes;
        } catch (RestClientException ex) {
            log.error("调用 Doc Worker 导出文档失败: [url={}, mode={}, format={}, error={}]",
                    targetUrl, payload.getMode(), payload.getOutputFormat(), ex.getMessage(), ex);
            throw new BusinessException("调用文档导出服务失败：" + ex.getMessage(), ex);
        }
    }

    private String buildUrl(String path) {
        String baseUrl = properties.getUrl();
        if (baseUrl.endsWith("/")) {
            return baseUrl.substring(0, baseUrl.length() - 1) + path;
        }
        return baseUrl + path;
    }

}
