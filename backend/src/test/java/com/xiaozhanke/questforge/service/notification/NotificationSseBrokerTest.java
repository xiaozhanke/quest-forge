package com.xiaozhanke.questforge.service.notification;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link NotificationSseBroker} 单元测试：验证连接数上限保护、连接管理与登出断连清理
 *
 * @author xiaozhanke
 */
class NotificationSseBrokerTest {

    private NotificationSseBroker broker;

    @BeforeEach
    void setUp() {
        broker = new NotificationSseBroker();
    }

    @AfterEach
    void tearDown() {
        broker.shutdown();
    }

    @Test
    void 同一用户连接数超过上限时应自动淘汰最早连接() {
        for (int i = 0; i < 6; i++) {
            SseEmitter emitter = broker.subscribe("teacher1", false, i);
            assertThat(emitter).isNotNull();
        }
        assertThat(broker.getActiveConnectionCount("teacher1")).isEqualTo(4);
    }

    @Test
    void 关闭用户连接后应彻底清空该用户的活跃订阅() {
        broker.subscribe("teacher1", false, 2);
        broker.subscribe("teacher1", false, 2);
        broker.subscribe("admin", true, 0);

        assertThat(broker.getActiveConnectionCount("teacher1")).isEqualTo(2);
        assertThat(broker.getActiveConnectionCount("admin")).isEqualTo(1);

        broker.closeUserConnections("teacher1");

        assertThat(broker.getActiveConnectionCount("teacher1")).isZero();
        assertThat(broker.getActiveConnectionCount("admin")).isEqualTo(1);
    }

}
