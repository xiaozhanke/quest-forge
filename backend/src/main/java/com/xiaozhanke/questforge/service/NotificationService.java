package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.NotificationCategory;
import com.xiaozhanke.questforge.enums.NotificationEventType;
import com.xiaozhanke.questforge.enums.NotificationLevel;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.NotificationQueryDTO;
import com.xiaozhanke.questforge.model.entity.UserNotification;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.NotificationUnreadCountVO;
import com.xiaozhanke.questforge.model.vo.UserNotificationVO;
import com.xiaozhanke.questforge.repository.UserNotificationRepository;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import com.xiaozhanke.questforge.service.notification.NotificationSseBroker;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 站内消息通知服务
 * <p>负责当前登录用户站内消息的持久化写入、分页检索、已读管理、软删除与 SSE 实时下发。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final UserNotificationRepository notificationRepository;
    private final AuthenticationHelper authenticationHelper;
    private final NotificationSseBroker sseBroker;
    private final ObjectMapper objectMapper;

    /**
     * 为当前登录用户建立全局消息与进度 SSE 订阅流
     *
     * @return SSE 发射器
     */
    @Transactional(readOnly = true)
    public SseEmitter subscribeCurrentUserStream() {
        String username = requireCurrentUsername();
        boolean teamOverviewViewer = authenticationHelper.isTeamOverviewViewer();
        long unreadCount = notificationRepository.countByRecipientUsernameAndIsReadFalse(username);
        return sseBroker.subscribe(username, teamOverviewViewer, unreadCount);
    }

    /**
     * 分页查询当前登录用户的站内消息
     *
     * @param query    筛选条件
     * @param pageable 分页参数
     * @return 分页消息结果
     */
    @Transactional(readOnly = true)
    public PageResult<UserNotificationVO> queryMyNotifications(NotificationQueryDTO query, Pageable pageable) {
        String username = requireCurrentUsername();
        NotificationQueryDTO safeQuery = query != null ? query : new NotificationQueryDTO();
        Specification<UserNotification> spec = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("recipientUsername"), username));
            if (Boolean.TRUE.equals(safeQuery.getUnreadOnly())) {
                predicates.add(cb.isFalse(root.get("isRead")));
            }
            if (safeQuery.getCategory() != null) {
                predicates.add(cb.equal(root.get("category"), safeQuery.getCategory()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<UserNotification> page = notificationRepository.findAll(spec, pageable);
        List<UserNotificationVO> items = page.getContent().stream()
                .map(this::toVo)
                .toList();
        return new PageResult<>(items, pageable, page.getTotalElements());
    }

    /**
     * 查询当前登录用户未读消息总数
     *
     * @return 未读计数视图
     */
    @Transactional(readOnly = true)
    public NotificationUnreadCountVO getMyUnreadCount() {
        String username = requireCurrentUsername();
        return new NotificationUnreadCountVO(
                notificationRepository.countByRecipientUsernameAndIsReadFalse(username)
        );
    }

    /**
     * 将当前用户的指定消息标记为已读
     *
     * @param id 消息 ID
     * @return 更新后的消息视图
     */
    @Transactional(rollbackFor = Exception.class)
    public UserNotificationVO markAsRead(Long id) {
        String username = requireCurrentUsername();
        UserNotification notification = notificationRepository.findByIdAndRecipientUsername(id, username)
                .orElseThrow(() -> new ResourceNotFoundException("消息通知不存在或无权访问"));
        if (!Boolean.TRUE.equals(notification.getIsRead())) {
            notification.setIsRead(Boolean.TRUE);
            notification.setReadTime(LocalDateTime.now());
            notification = notificationRepository.save(notification);
            pushUnreadSync(username);
        }
        return toVo(notification);
    }

    /**
     * 将当前用户的全部未读消息一键标记为已读
     *
     * @return 标记已读后的未读计数（0）
     */
    @Transactional(rollbackFor = Exception.class)
    public NotificationUnreadCountVO markAllAsRead() {
        String username = requireCurrentUsername();
        int updated = notificationRepository.markAllAsRead(username, LocalDateTime.now());
        if (updated > 0) {
            pushUnreadSync(username);
        }
        return new NotificationUnreadCountVO(0L);
    }

    /**
     * 软删除当前用户的单条消息
     *
     * @param id 消息 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteMyNotification(Long id) {
        String username = requireCurrentUsername();
        UserNotification notification = notificationRepository.findByIdAndRecipientUsername(id, username)
                .orElseThrow(() -> new ResourceNotFoundException("消息通知不存在或无权访问"));
        boolean wasUnread = !Boolean.TRUE.equals(notification.getIsRead());
        notificationRepository.delete(notification);
        if (wasUnread) {
            pushUnreadSync(username);
        }
    }

    /**
     * 清空当前用户全部已读消息
     */
    @Transactional(rollbackFor = Exception.class)
    public void clearMyReadNotifications() {
        String username = requireCurrentUsername();
        notificationRepository.softDeleteAllRead(username, LocalDateTime.now());
    }

    /**
     * 创建站内消息并实时推送至目标用户（独立事务，确保不影响上游主流程）
     *
     * @param recipientUsername 接收人用户名
     * @param category          消息分类
     * @param eventType         事件类型
     * @param level             重要级别
     * @param title             标题
     * @param content           内容
     * @param bizType           关联业务类型
     * @param bizId             关联业务 ID
     * @param metadata          扩展元数据
     * @return 已落库的消息视图
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public UserNotificationVO createAndPush(String recipientUsername,
                                            NotificationCategory category,
                                            NotificationEventType eventType,
                                            NotificationLevel level,
                                            String title,
                                            String content,
                                            WorkspaceBizType bizType,
                                            Long bizId,
                                            Map<String, Object> metadata) {
        if (!StringUtils.hasText(recipientUsername)) {
            return null;
        }
        UserNotification entity = new UserNotification();
        entity.setRecipientUsername(recipientUsername);
        entity.setCategory(category != null ? category : NotificationCategory.IMPORT);
        entity.setEventType(eventType != null ? eventType : NotificationEventType.SYSTEM_NOTICE);
        entity.setLevel(level != null ? level : NotificationLevel.INFO);
        entity.setTitle(title);
        entity.setContent(content);
        entity.setBizType(bizType);
        entity.setBizId(bizId);
        entity.setMetadataJson(serializeMetadata(metadata));
        entity.setIsRead(Boolean.FALSE);

        UserNotification saved = notificationRepository.save(entity);
        UserNotificationVO vo = toVo(saved);
        long unreadCount = notificationRepository.countByRecipientUsernameAndIsReadFalse(recipientUsername);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("notification", vo);
        payload.put("unreadCount", unreadCount);
        sseBroker.sendToUser(recipientUsername, "notification", payload);
        return vo;
    }

    private void pushUnreadSync(String username) {
        long unreadCount = notificationRepository.countByRecipientUsernameAndIsReadFalse(username);
        sseBroker.sendToUser(username, "unread_count", Map.of("unreadCount", unreadCount));
    }

    private String requireCurrentUsername() {
        return authenticationHelper.getCurrentUserName()
                .orElseThrow(() -> new IllegalStateException("用户未认证"));
    }

    private UserNotificationVO toVo(UserNotification entity) {
        UserNotificationVO vo = new UserNotificationVO();
        vo.setId(entity.getId());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        vo.setCreateUser(entity.getCreateUser());
        vo.setUpdateUser(entity.getUpdateUser());
        vo.setCategory(entity.getCategory());
        vo.setEventType(entity.getEventType());
        vo.setLevel(entity.getLevel());
        vo.setTitle(entity.getTitle());
        vo.setContent(entity.getContent());
        vo.setBizType(entity.getBizType());
        vo.setBizId(entity.getBizId());
        vo.setMetadata(parseMetadata(entity.getMetadataJson()));
        vo.setIsRead(entity.getIsRead());
        vo.setReadTime(entity.getReadTime());
        return vo;
    }

    private String serializeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JacksonException ex) {
            log.warn("序列化通知元数据失败，降级为空对象: {}", ex.getMessage());
            return "{}";
        }
    }

    private Map<String, Object> parseMetadata(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(rawJson, new TypeReference<Map<String, Object>>() {
            });
        } catch (JacksonException ex) {
            log.debug("反序列化通知元数据失败: {}", ex.getMessage());
            return Collections.emptyMap();
        }
    }

}
