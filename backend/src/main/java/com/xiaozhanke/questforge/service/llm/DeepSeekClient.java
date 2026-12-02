package com.xiaozhanke.questforge.service.llm;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.model.vo.DeepSeekBalanceVO;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * DeepSeek API 客户端
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
public class DeepSeekClient {

    private final RestClient restClient;

    @Value("${deepseek.base-url:https://api.deepseek.com}")
    private String baseUrl;

    public DeepSeekClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(10).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(30).toMillis());
        this.restClient = builder.requestFactory(factory).build();
    }

    /**
     * 查询账户余额
     *
     * @param apiKey API Key
     * @return 余额信息
     * @throws BusinessException 当 API Key 无效或余额不足时抛出异常
     */
    public Optional<DeepSeekBalanceVO> getBalance(String apiKey) {
        try {
            BalanceResponse response = restClient.get()
                    .uri(baseUrl + "/user/balance")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                    .retrieve()
                    .body(BalanceResponse.class);

            if (response == null || response.getBalanceInfos() == null || response.getBalanceInfos().isEmpty()) {
                log.warn("DeepSeek 余额查询返回空数据");
                return Optional.empty();
            }

            // 优先返回 CNY，否则返回第一个
            BalanceInfo info = response.getBalanceInfos().stream()
                    .filter(b -> "CNY".equals(b.getCurrency()))
                    .findFirst()
                    .orElse(response.getBalanceInfos().getFirst());

            DeepSeekBalanceVO vo = new DeepSeekBalanceVO(
                    response.getIsAvailable(),
                    info.getCurrency(),
                    info.getTotalBalance(),
                    info.getGrantedBalance(),
                    info.getToppedUpBalance()
            );

            log.info("DeepSeek 余额查询成功: [currency={}, totalBalance={}]",
                    info.getCurrency(), info.getTotalBalance());
            return Optional.of(vo);

        } catch (HttpClientErrorException e) {
            int statusCode = e.getStatusCode().value();
            String errorMessage = buildErrorMessage(statusCode);
            log.warn("DeepSeek API 请求失败: [statusCode={}, message={}]", statusCode, e.getMessage());
            throw new BusinessException(statusCode, errorMessage);
        } catch (Exception e) {
            log.error("DeepSeek 余额查询失败: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    /**
     * 根据状态码构建错误信息
     */
    private String buildErrorMessage(int statusCode) {
        return switch (statusCode) {
            case 401 -> "API Key 错误，认证失败。请检查您的 API Key 是否正确。";
            case 402 -> "账号余额不足。请前往 DeepSeek 充值页面进行充值。";
            case 429 -> "请求频率超限。请稍后重试。";
            case 500 -> "DeepSeek 服务器错误。请稍后重试。";
            case 503 -> "DeepSeek 服务器繁忙。请稍后重试。";
            default -> "DeepSeek API 请求失败，错误码: " + statusCode;
        };
    }

    /**
     * DeepSeek 余额响应
     */
    @Data
    private static class BalanceResponse {
        @JsonProperty("is_available")
        private Boolean isAvailable;

        @JsonProperty("balance_infos")
        private List<BalanceInfo> balanceInfos;
    }

    /**
     * 余额详情
     */
    @Data
    private static class BalanceInfo {
        private String currency;

        @JsonProperty("total_balance")
        private String totalBalance;

        @JsonProperty("granted_balance")
        private String grantedBalance;

        @JsonProperty("topped_up_balance")
        private String toppedUpBalance;
    }

}
