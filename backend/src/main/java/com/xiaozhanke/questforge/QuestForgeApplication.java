package com.xiaozhanke.questforge;

import com.xiaozhanke.questforge.service.SystemService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * 主应用类
 *
 * @author xiaozhanke
 */
@SpringBootApplication
public class QuestForgeApplication {

    public static void main(String[] args) {
        SpringApplication.run(QuestForgeApplication.class, args);
    }

    @Bean
    public CommandLineRunner initData(SystemService systemService) {
        return args -> {
            systemService.initBasicPermissions();
        };
    }
}

