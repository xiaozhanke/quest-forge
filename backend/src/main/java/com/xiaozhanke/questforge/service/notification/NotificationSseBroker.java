package com.xiaozhanke.questforge.service.notification;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 用户级 SSE 实时推送中枢
 * <p>维护在线用户的 SSE 长连接映射，提供定向用户推送、团队视图（管理员/教研员）联动广播、
 * 单用户连接数上限保护、定时心跳保活与登出/踢人即时断连能力。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class NotificationSseBroker {

    private static final long SSE_TIMEOUT_MS = 30 * 60 * 1000L;
    private static final int MAX_CONNECTIONS_PER_USER = 4;
    private static final long HEARTBEAT_INTERVAL_SECONDS = 25L;

    private final Map<String, CopyOnWriteArrayList<ClientConnection>> userConnections = new ConcurrentHashMap<>();
    private final ScheduledExecutorService heartbeatScheduler;

    public NotificationSseBroker() {
        this.heartbeatScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "notification-sse-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        this.heartbeatScheduler.scheduleWithFixedDelay(
                this::sendHeartbeats,
                HEARTBEAT_INTERVAL_SECONDS,
                HEARTBEAT_INTERVAL_SECONDS,
                TimeUnit.SECONDS
        );
    }

    /**
     * 为指定用户建立新的 SSE 实时推送通道
     *
     * @param username           用户名
     * @param teamOverviewViewer 是否具备管理员/教研员全员视图权限
     * @param initialUnreadCount 建连时下发的当前未读消息数
     * @return SSE 发射器
     */
    public SseEmitter subscribe(String username, boolean teamOverviewViewer, long initialUnreadCount) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        ClientConnection connection = new ClientConnection(username, emitter, teamOverviewViewer);

        CopyOnWriteArrayList<ClientConnection> connections = userConnections.computeIfAbsent(
                username, key -> new CopyOnWriteArrayList<>()
        );
        while (connections.size() >= MAX_CONNECTIONS_PER_USER) {
            ClientConnection oldest = connections.remove(0);
            completeQuietly(oldest.emitter());
        }
        connections.add(connection);

        emitter.onCompletion(() -> removeConnection(connection));
        emitter.onTimeout(() -> {
            removeConnection(connection);
            completeQuietly(emitter);
        });
        emitter.onError(ex -> removeConnection(connection));

        boolean delivered = sendEvent(connection, "connected", Map.of(
                "unreadCount", initialUnreadCount,
                "teamOverviewViewer", teamOverviewViewer
        ));
        if (!delivered) {
            removeConnection(connection);
        }
        return emitter;
    }

    /**
     * 仅向指定用户的活跃连接推送事件（用于个人站内消息与未读计数同步）
     *
     * @param username  目标用户名
     * @param eventName SSE 事件名
     * @param payload   事件负载
     */
    public void sendToUser(String username, String eventName, Object payload) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        CopyOnWriteArrayList<ClientConnection> connections = userConnections.get(username);
        if (connections == null || connections.isEmpty()) {
            return;
        }
        for (ClientConnection connection : connections) {
            if (!sendEvent(connection, eventName, payload)) {
                removeConnection(connection);
            }
        }
    }

    /**
     * 向目标用户以及所有在线的管理员/教研员推送事件（用于导入进度与全员工作台实时刷新）
     *
     * @param ownerUsername 业务归属用户名
     * @param eventName     SSE 事件名
     * @param payload       事件负载
     */
    public void sendToUserAndTeamViewers(String ownerUsername, String eventName, Object payload) {
        Set<String> targetUsers = new LinkedHashSet<>();
        if (StringUtils.hasText(ownerUsername)) {
            targetUsers.add(ownerUsername);
        }
        for (Map.Entry<String, CopyOnWriteArrayList<ClientConnection>> entry : userConnections.entrySet()) {
            boolean hasTeamViewer = entry.getValue().stream().anyMatch(ClientConnection::teamOverviewViewer);
            if (hasTeamViewer) {
                targetUsers.add(entry.getKey());
            }
        }
        for (String targetUser : targetUsers) {
            sendToUser(targetUser, eventName, payload);
        }
    }

    /**
     * 主动关闭指定用户的全部 SSE 连接（用于登出或管理员强制踢出会话）
     *
     * @param username 用户名
     */
    public void closeUserConnections(String username) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        CopyOnWriteArrayList<ClientConnection> removed = userConnections.remove(username);
        if (removed == null || removed.isEmpty()) {
            return;
        }
        for (ClientConnection connection : removed) {
            completeQuietly(connection.emitter());
        }
        log.debug("已关闭用户全部 SSE 推送连接: [username={}, count={}]", username, removed.size());
    }

    /**
     * 查询当前指定用户的活跃连接数（便于测试与运维观测）
     *
     * @param username 用户名
     * @return 活跃连接数
     */
    public int getActiveConnectionCount(String username) {
        CopyOnWriteArrayList<ClientConnection> connections = userConnections.get(username);
        return connections == null ? 0 : connections.size();
    }

    @PreDestroy
    public void shutdown() {
        heartbeatScheduler.shutdownNow();
        for (CopyOnWriteArrayList<ClientConnection> connections : userConnections.values()) {
            for (ClientConnection connection : connections) {
                completeQuietly(connection.emitter());
            }
        }
        userConnections.clear();
    }

    private void sendHeartbeats() {
        for (CopyOnWriteArrayList<ClientConnection> connections : userConnections.values()) {
            for (ClientConnection connection : connections) {
                try {
                    connection.emitter().send(SseEmitter.event().comment("heartbeat"));
                } catch (IOException | IllegalStateException ex) {
                    log.debug("SSE 心跳发送失败，移除失效连接: [username={}, error={}]",
                            connection.username(), ex.getMessage());
                    removeConnection(connection);
                }
            }
        }
    }

    private boolean sendEvent(ClientConnection connection, String eventName, Object payload) {
        try {
            connection.emitter().send(SseEmitter.event()
                    .name(eventName)
                    .data(payload));
            return true;
        } catch (IOException | IllegalStateException ex) {
            log.debug("SSE 事件推送失败，移除失效连接: [username={}, event={}, error={}]",
                    connection.username(), eventName, ex.getMessage());
            return false;
        }
    }

    private void removeConnection(ClientConnection connection) {
        CopyOnWriteArrayList<ClientConnection> connections = userConnections.get(connection.username());
        if (connections != null) {
            connections.remove(connection);
            if (connections.isEmpty()) {
                userConnections.remove(connection.username(), connections);
            }
        }
    }

    private void completeQuietly(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (RuntimeException ex) {
            log.trace("关闭 SSE 发射器时忽略已断开状态: {}", ex.getMessage());
        }
    }

    private record ClientConnection(String username, SseEmitter emitter, boolean teamOverviewViewer) {
    }

}
