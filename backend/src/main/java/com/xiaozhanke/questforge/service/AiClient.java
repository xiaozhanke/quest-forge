package com.xiaozhanke.questforge.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

/**
 * AI 服务客户端
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
public class AiClient {

    private final RestClient restClient;

    @Value("${ai-service.url}")
    private String aiServiceUrl;

    @Value("${ai-service.callback-url}")
    private String callbackUrlBase;

    public AiClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(5).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(10).toMillis());
        this.restClient = builder.requestFactory(factory).build();
    }

    /**
     * 触发试卷分析
     *
     * @param paperId  试卷ID (用于回调时透传)
     * @param filePath 文件的绝对路径
     */
    public void analyzePaper(Long paperId, String filePath) {
        URI targetUri = UriComponentsBuilder.fromUriString(aiServiceUrl)
                .path("/api/analyze/paper")
                .build()
                .toUri();
        String finalCallbackUrl = UriComponentsBuilder.fromUriString(callbackUrlBase)
                .pathSegment(String.valueOf(paperId))
                .build()
                .toUriString();
        Map<String, String> requestBody = Map.of(
                "file_path", filePath,
                "callback_url", finalCallbackUrl
        );
        log.info("准备调用AI分析服务: [paperId={}, targetUri={}]", paperId, targetUri);

        try {
            restClient.post()
                    .uri(targetUri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .toBodilessEntity();
            log.info("AI分析任务提交成功: [paperId={}, filePath={}]", paperId, filePath);
        } catch (Exception e) {
            log.error("调用AI分析服务失败: [paperId={}, url={}, error={}]",
                    paperId, targetUri, e.getMessage(), e);
        }
    }
}
