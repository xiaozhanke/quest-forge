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
import java.util.LinkedHashMap;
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
     * @param apiKey   DeepSeek API Key (可选)
     */
    public void analyzePaper(Long paperId, String filePath, String apiKey) {
        URI targetUri = UriComponentsBuilder.fromUriString(aiServiceUrl)
                .path("/api/analyze/paper")
                .build()
                .toUri();
        String finalCallbackUrl = UriComponentsBuilder.fromUriString(callbackUrlBase)
                .pathSegment(String.valueOf(paperId))
                .build()
                .toUriString();
        
        // 构建请求体；apiKey 为空时不携带，保留 ai-service 端的"无 Key 走 mock"分支
        Map<String, String> requestBody = new LinkedHashMap<>();
        requestBody.put("file_path", filePath);
        requestBody.put("callback_url", finalCallbackUrl);
        if (apiKey != null && !apiKey.isBlank()) {
            requestBody.put("api_key", apiKey);
        }

        log.info("准备调用AI分析服务: [paperId={}, targetUri={}]", paperId, targetUri);

        restClient.post()
                .uri(targetUri)
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .toBodilessEntity();
        log.info("AI分析任务提交成功: [paperId={}, filePath={}]", paperId, filePath);
    }
}
