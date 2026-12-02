package com.xiaozhanke.questforge.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * CORS 跨域白名单配置属性
 *
 * @author xiaozhanke
 */
@Data
@ConfigurationProperties(prefix = "app.security.cors")
public class CorsProperties {

    /**
     * 允许跨域访问的前端 Origin 列表（空列表代表不允许任何跨域请求）
     */
    private List<String> allowedOrigins = new ArrayList<>();

}
