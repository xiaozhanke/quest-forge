package com.xiaozhanke.questforge.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

/**
 * 测试环境数据库重置策略：确保每次测试执行前清空并重新迁移独立的 PostgreSQL 测试库。
 *
 * @author xiaozhanke
 */
@Slf4j
@Configuration
@Profile("test")
public class TestDatabaseResetConfig {

    /**
     * 执行 Flyway clean + migrate 前校验 JDBC URL 必须包含 test 字样，防止误清非测试库。
     *
     * @return Flyway 迁移策略
     */
    @Bean
    public FlywayMigrationStrategy cleanMigrateStrategy() {
        return flyway -> {
            DataSource dataSource = flyway.getConfiguration().getDataSource();
            String jdbcUrl = extractJdbcUrl(dataSource);
            if (!jdbcUrl.toLowerCase(Locale.ROOT).contains("test")) {
                throw new IllegalStateException("拒绝清理非测试数据库: " + jdbcUrl);
            }
            log.info("测试环境重置 PostgreSQL 测试库: [url={}]", jdbcUrl);
            flyway.clean();
            flyway.migrate();
        };
    }

    private String extractJdbcUrl(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL();
            return url == null ? "" : url;
        } catch (SQLException ex) {
            throw new IllegalStateException("读取测试数据源连接 URL 失败", ex);
        }
    }
}
