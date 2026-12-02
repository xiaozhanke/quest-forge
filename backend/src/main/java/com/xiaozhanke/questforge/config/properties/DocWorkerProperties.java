package com.xiaozhanke.questforge.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Doc Worker 客户端配置属性
 *
 * @author xiaozhanke
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.doc-worker")
public class DocWorkerProperties {

    /**
     * Doc Worker 服务基础地址
     */
    private String url = "http://localhost:6061";

    /**
     * 跨服务内部鉴权令牌（X-Internal-Token）
     */
    private String internalToken = "quest-forge-internal-dev-token";

    /**
     * 任务状态轮询间隔（毫秒）
     */
    private long pollIntervalMs = 1000L;

    /**
     * 单次转换超时时间（毫秒）
     */
    private long timeoutMs = 300000L;

}
