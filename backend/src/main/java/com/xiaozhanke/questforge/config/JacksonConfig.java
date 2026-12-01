package com.xiaozhanke.questforge.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.ext.javatime.deser.LocalDateDeserializer;
import tools.jackson.databind.ext.javatime.deser.LocalDateTimeDeserializer;
import tools.jackson.databind.ext.javatime.deser.LocalTimeDeserializer;
import tools.jackson.databind.ext.javatime.ser.LocalDateSerializer;
import tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer;
import tools.jackson.databind.ext.javatime.ser.LocalTimeSerializer;
import tools.jackson.databind.module.SimpleModule;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.TimeZone;

/**
 * Jackson 配置
 *
 * @author xiaozhanke
 */
@Configuration
public class JacksonConfig {

    // 默认日期时间格式
    private static final String DEFAULT_DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    // 默认日期格式
    private static final String DEFAULT_DATE_PATTERN = "yyyy-MM-dd";
    // 默认时间格式
    private static final String DEFAULT_TIME_PATTERN = "HH:mm:ss";

    /**
     * Jackson 3 自动配置定制器
     * <p>
     * Spring Boot 会自动发现这个 Bean，并用它来配置默认的 JsonMapper
     *
     * @return JsonMapperBuilderCustomizer 实例
     */
    @Bean
    public JsonMapperBuilderCustomizer jsonMapperBuilderCustomizer() {
        return builder -> {
            // 设置时区
            builder.defaultTimeZone(TimeZone.getDefault());

            // 注册日期时间格式化模块，保持与原接口一致的格式契约
            SimpleModule javaTimeModule = new SimpleModule("QuestForgeJavaTimeModule");
            javaTimeModule.addSerializer(
                    LocalDateTime.class,
                    new LocalDateTimeSerializer(DateTimeFormatter.ofPattern(DEFAULT_DATE_TIME_PATTERN))
            );
            javaTimeModule.addDeserializer(
                    LocalDateTime.class,
                    new LocalDateTimeDeserializer(DateTimeFormatter.ofPattern(DEFAULT_DATE_TIME_PATTERN))
            );
            javaTimeModule.addSerializer(
                    LocalDate.class,
                    new LocalDateSerializer(DateTimeFormatter.ofPattern(DEFAULT_DATE_PATTERN))
            );
            javaTimeModule.addDeserializer(
                    LocalDate.class,
                    new LocalDateDeserializer(DateTimeFormatter.ofPattern(DEFAULT_DATE_PATTERN))
            );
            javaTimeModule.addSerializer(
                    LocalTime.class,
                    new LocalTimeSerializer(DateTimeFormatter.ofPattern(DEFAULT_TIME_PATTERN))
            );
            javaTimeModule.addDeserializer(
                    LocalTime.class,
                    new LocalTimeDeserializer(DateTimeFormatter.ofPattern(DEFAULT_TIME_PATTERN))
            );
            builder.addModule(javaTimeModule);

            // 兼容 java.util.Date 的格式化
            builder.defaultDateFormat(new SimpleDateFormat(DEFAULT_DATE_TIME_PATTERN));

            // 配置 JsonMapper 特性：不使用时间戳格式，遇到未知字段不报错
            builder.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
            builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        };
    }

}
