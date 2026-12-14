import request from '@/utils/request'
import type { PageResult } from '@/types/api'
import type {
  NotificationQueryParams,
  NotificationUnreadCount,
  UserNotification,
} from '@/types/notification'

// ================= 站内消息通知 API =================

/**
 * 构建全局 SSE 实时推送流 URL
 */
export function buildNotificationStreamUrl(): string {
  const apiRoot = (import.meta.env.VITE_API_ROOT || '/api').replace(/\/$/, '')
  return `${apiRoot}/notifications/stream`
}

/**
 * 分页查询当前用户的站内消息
 */
export function listNotifications(params?: NotificationQueryParams) {
  return request.get<PageResult<UserNotification>>('/notifications', { params })
}

/**
 * 获取当前用户未读消息数量
 */
export function getUnreadNotificationCount() {
  return request.get<NotificationUnreadCount>('/notifications/unread-count', {
    silent: true,
  })
}

/**
 * 标记单条消息为已读
 */
export function markNotificationAsRead(id: string) {
  return request.patch<UserNotification>(`/notifications/${id}/read`)
}

/**
 * 全部未读消息一键已读
 */
export function markAllNotificationsAsRead() {
  return request.post<NotificationUnreadCount>('/notifications/read-all')
}

/**
 * 删除单条消息
 */
export function deleteNotification(id: string) {
  return request.delete<void>(`/notifications/${id}`)
}

/**
 * 清空全部已读消息
 */
export function clearReadNotifications() {
  return request.delete<void>('/notifications/read')
}
