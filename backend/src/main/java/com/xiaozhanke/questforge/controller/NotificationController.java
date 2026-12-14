package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.model.dto.NotificationQueryDTO;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.NotificationUnreadCountVO;
import com.xiaozhanke.questforge.model.vo.UserNotificationVO;
import com.xiaozhanke.questforge.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 站内消息通知与实时推送控制器
 *
 * @author xiaozhanke
 */
@Tag(name = "消息通知中心")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /**
     * 建立当前登录用户的全局 SSE 实时推送流
     *
     * @param response HTTP 响应（关闭反向代理缓冲）
     * @return SSE 发射器
     */
    @Operation(summary = "订阅全局实时通知流", description = "推送站内新消息、未读数同步、导入进度与工作台刷新事件")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribeStream(HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        return notificationService.subscribeCurrentUserStream();
    }

    /**
     * 分页查询当前登录用户的站内消息
     *
     * @param query    筛选条件（unreadOnly / category）
     * @param pageable 分页参数
     * @return 消息分页列表
     */
    @Operation(summary = "分页查询我的站内消息")
    @GetMapping
    public PageResult<UserNotificationVO> listNotifications(
            NotificationQueryDTO query,
            @PageableDefault(size = 20, sort = "createTime", direction = Sort.Direction.DESC) Pageable pageable) {
        return notificationService.queryMyNotifications(query, pageable);
    }

    /**
     * 查询当前登录用户的未读消息总数
     *
     * @return 未读计数
     */
    @Operation(summary = "获取未读消息数量")
    @GetMapping("/unread-count")
    public NotificationUnreadCountVO getUnreadCount() {
        return notificationService.getMyUnreadCount();
    }

    /**
     * 将单条站内消息标记为已读
     *
     * @param id 消息 ID
     * @return 更新后的消息
     */
    @Operation(summary = "标记单条消息已读")
    @PatchMapping("/{id}/read")
    public UserNotificationVO markAsRead(@PathVariable Long id) {
        return notificationService.markAsRead(id);
    }

    /**
     * 一键将当前用户全部未读消息标记为已读
     *
     * @return 更新后的未读计数（0）
     */
    @Operation(summary = "全部标记已读")
    @PostMapping("/read-all")
    public NotificationUnreadCountVO markAllAsRead() {
        return notificationService.markAllAsRead();
    }

    /**
     * 删除当前用户的单条消息
     *
     * @param id 消息 ID
     */
    @Operation(summary = "删除单条消息")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteNotification(@PathVariable Long id) {
        notificationService.deleteMyNotification(id);
    }

    /**
     * 清空当前用户全部已读消息
     */
    @Operation(summary = "清空已读消息")
    @DeleteMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearReadNotifications() {
        notificationService.clearMyReadNotifications();
    }

}
