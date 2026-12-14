import { defineStore } from 'pinia'
import {
  buildNotificationStreamUrl,
  clearReadNotifications,
  deleteNotification,
  getUnreadNotificationCount,
  listNotifications,
  markAllNotificationsAsRead,
  markNotificationAsRead,
} from '@/api/notification'
import type {
  SseDashboardRefreshPayload,
  SseImportJobUpdatePayload,
  SseNotificationPayload,
  UserNotification,
} from '@/types/notification'

type NotificationActionHandler = (notification: UserNotification) => void

interface BroadcastMessage {
  type: 'unread_sync' | 'mark_read' | 'mark_all_read' | 'delete' | 'clear_read'
  unreadCount?: number
  id?: string
}

const CHANNEL_NAME = 'quest-forge-notifications'
const INITIAL_RECONNECT_DELAY_MS = 2000
const MAX_RECONNECT_DELAY_MS = 30000

let eventSource: EventSource | null = null
let reconnectTimer: number | null = null
let reconnectDelayMs = INITIAL_RECONNECT_DELAY_MS
let broadcastChannel: BroadcastChannel | null = null
let visibilityListenerBound = false
let actionHandler: NotificationActionHandler | null = null

export const useNotificationStore = defineStore('notification', () => {
  const connected = ref(false)
  const unreadCount = ref(0)
  const items = ref<UserNotification[]>([])
  const total = ref(0)
  const page = ref(0)
  const hasMore = ref(false)
  const loading = ref(false)
  const unreadOnly = ref(false)

  // 导入任务实时事件流（供首页工作台与导入抽屉响应式订阅）
  const latestImportJobEvent = ref<SseImportJobUpdatePayload | null>(null)
  const importJobEventSeq = ref(0)

  // 工作台数据刷新信号（导出/建卷/录题等动态产生时递增）
  const latestDashboardRefresh = ref<SseDashboardRefreshPayload | null>(null)
  const dashboardRefreshSeq = ref(0)

  // 全局屏幕阅读器播报回退文本（供未支持 ariaNotify() 的浏览器使用持久化 aria-live 容器）
  const politeAnnouncement = ref('')
  const assertiveAnnouncement = ref('')

  const announceForScreenReader = (text: string, priority: 'normal' | 'high' = 'normal') => {
    if (typeof document === 'undefined' || !text) return
    // 优先使用现代 ariaNotify()，无支持时回退到首屏挂载的持久 aria-live 区域
    const docWithAriaNotify = document as Document & {
      ariaNotify?: (message: string, options?: { priority?: 'normal' | 'high' }) => void
    }
    if (typeof docWithAriaNotify.ariaNotify === 'function') {
      docWithAriaNotify.ariaNotify(text, { priority })
      return
    }
    if (priority === 'high') {
      assertiveAnnouncement.value = ''
      window.setTimeout(() => {
        assertiveAnnouncement.value = text
      }, 30)
    } else {
      politeAnnouncement.value = ''
      window.setTimeout(() => {
        politeAnnouncement.value = text
      }, 30)
    }
  }

  const registerActionHandler = (handler: NotificationActionHandler | null) => {
    actionHandler = handler
  }

  const clearReconnectTimer = () => {
    if (reconnectTimer !== null) {
      window.clearTimeout(reconnectTimer)
      reconnectTimer = null
    }
  }

  const postBroadcast = (msg: BroadcastMessage) => {
    try {
      broadcastChannel?.postMessage(msg)
    } catch {
      // 忽略浏览器不支持或已关闭通道异常
    }
  }

  const initBroadcastChannel = () => {
    if (typeof window === 'undefined' || typeof BroadcastChannel === 'undefined' || broadcastChannel) {
      return
    }
    broadcastChannel = new BroadcastChannel(CHANNEL_NAME)
    broadcastChannel.onmessage = (event: MessageEvent<BroadcastMessage>) => {
      const msg = event.data
      if (!msg) return
      switch (msg.type) {
        case 'unread_sync':
          if (typeof msg.unreadCount === 'number') {
            unreadCount.value = msg.unreadCount
          }
          break
        case 'mark_read':
          if (msg.id) {
            const target = items.value.find((item) => item.id === msg.id)
            if (target && !target.isRead) {
              target.isRead = true
              unreadCount.value = Math.max(0, unreadCount.value - 1)
            }
          }
          break
        case 'mark_all_read':
          items.value.forEach((item) => {
            item.isRead = true
          })
          unreadCount.value = 0
          break
        case 'delete':
          if (msg.id) {
            const idx = items.value.findIndex((item) => item.id === msg.id)
            if (idx !== -1) {
              const [removed] = items.value.splice(idx, 1)
              total.value = Math.max(0, total.value - 1)
              if (removed && !removed.isRead) {
                unreadCount.value = Math.max(0, unreadCount.value - 1)
              }
            }
          }
          break
        case 'clear_read':
          items.value = items.value.filter((item) => !item.isRead)
          total.value = items.value.length
          break
      }
    }
  }

  const fetchUnreadCount = async () => {
    try {
      const res = await getUnreadNotificationCount()
      unreadCount.value = res.unreadCount ?? 0
    } catch {
      // 静默忽略未读探测失败
    }
  }

  const fetchNotifications = async (reset = true) => {
    if (loading.value) return
    loading.value = true
    try {
      const targetPage = reset ? 0 : page.value + 1
      const res = await listNotifications({
        page: targetPage,
        size: 15,
        sort: 'createTime,desc',
        unreadOnly: unreadOnly.value ? true : undefined,
      })
      const content = res.content ?? []
      if (reset) {
        items.value = content
      } else {
        const existingIds = new Set(items.value.map((item) => item.id))
        items.value.push(...content.filter((item) => !existingIds.has(item.id)))
      }
      page.value = targetPage
      total.value = res.totalElements ?? items.value.length
      hasMore.value = Boolean(res.hasNext)
    } finally {
      loading.value = false
    }
  }

  const setUnreadOnly = async (value: boolean) => {
    unreadOnly.value = value
    await fetchNotifications(true)
  }

  const markAsRead = async (id: string) => {
    const target = items.value.find((item) => item.id === id)
    if (target?.isRead) return
    const updated = await markNotificationAsRead(id)
    if (target) {
      target.isRead = updated.isRead
      target.readTime = updated.readTime
    }
    unreadCount.value = Math.max(0, unreadCount.value - 1)
    if (unreadOnly.value) {
      items.value = items.value.filter((item) => item.id !== id)
      total.value = Math.max(0, total.value - 1)
    }
    postBroadcast({ type: 'mark_read', id })
  }

  const markAllAsRead = async () => {
    if (unreadCount.value === 0) return
    await markAllNotificationsAsRead()
    unreadCount.value = 0
    if (unreadOnly.value) {
      items.value = []
      total.value = 0
      hasMore.value = false
    } else {
      items.value.forEach((item) => {
        item.isRead = true
      })
    }
    postBroadcast({ type: 'mark_all_read' })
  }

  const removeNotification = async (id: string) => {
    const target = items.value.find((item) => item.id === id)
    await deleteNotification(id)
    items.value = items.value.filter((item) => item.id !== id)
    total.value = Math.max(0, total.value - 1)
    if (target && !target.isRead) {
      unreadCount.value = Math.max(0, unreadCount.value - 1)
    }
    postBroadcast({ type: 'delete', id })
  }

  const clearRead = async () => {
    await clearReadNotifications()
    items.value = items.value.filter((item) => !item.isRead)
    total.value = items.value.length
    postBroadcast({ type: 'clear_read' })
  }

  const showToastForNotification = (notification: UserNotification) => {
    const typeMap: Record<UserNotification['level'], 'info' | 'success' | 'warning' | 'error'> = {
      INFO: 'info',
      SUCCESS: 'success',
      WARNING: 'warning',
      ERROR: 'error',
    }
    const announcementText = `${notification.title}。${notification.content}。可前往消息通知查看。`
    announceForScreenReader(announcementText, notification.level === 'ERROR' ? 'high' : 'normal')

    const toast = ElNotification({
      title: notification.title,
      message: notification.content,
      type: typeMap[notification.level] ?? 'info',
      duration: notification.level === 'ERROR' ? 7000 : 5000,
      position: 'bottom-right',
      customClass: 'cursor-pointer',
      onClick: () => {
        toast.close()
        void markAsRead(notification.id)
        actionHandler?.(notification)
      },
    })
  }

  const handleIncomingNotification = (payload: SseNotificationPayload) => {
    if (typeof payload.unreadCount === 'number') {
      unreadCount.value = payload.unreadCount
      postBroadcast({ type: 'unread_sync', unreadCount: payload.unreadCount })
    }
    const incoming = payload.notification
    if (!incoming) return

    const existingIdx = items.value.findIndex((item) => item.id === incoming.id)
    if (existingIdx !== -1) {
      items.value.splice(existingIdx, 1, incoming)
    } else {
      items.value.unshift(incoming)
      total.value += 1
    }
    showToastForNotification(incoming)
  }

  const handleVisibilityChange = () => {
    if (document.visibilityState !== 'visible') return
    void fetchUnreadCount()
    if (!eventSource || eventSource.readyState === EventSource.CLOSED) {
      connect()
    }
  }

  const scheduleReconnect = () => {
    clearReconnectTimer()
    const delay = reconnectDelayMs
    reconnectDelayMs = Math.min(reconnectDelayMs * 2, MAX_RECONNECT_DELAY_MS)
    reconnectTimer = window.setTimeout(() => {
      reconnectTimer = null
      connect()
    }, delay)
  }

  const connect = () => {
    if (typeof window === 'undefined' || typeof EventSource === 'undefined') {
      return
    }
    if (eventSource && eventSource.readyState !== EventSource.CLOSED) {
      return
    }
    initBroadcastChannel()
    clearReconnectTimer()

    if (!visibilityListenerBound) {
      document.addEventListener('visibilitychange', handleVisibilityChange)
      visibilityListenerBound = true
    }

    const source = new EventSource(buildNotificationStreamUrl(), { withCredentials: true })
    eventSource = source

    source.addEventListener('connected', (event: MessageEvent<string>) => {
      connected.value = true
      reconnectDelayMs = INITIAL_RECONNECT_DELAY_MS
      try {
        const data = JSON.parse(event.data) as { unreadCount?: number }
        if (typeof data.unreadCount === 'number') {
          unreadCount.value = data.unreadCount
        }
      } catch {
        // 忽略非法载荷
      }
    })

    source.addEventListener('notification', (event: MessageEvent<string>) => {
      try {
        const payload = JSON.parse(event.data) as SseNotificationPayload
        handleIncomingNotification(payload)
      } catch {
        // 忽略非法载荷
      }
    })

    source.addEventListener('unread_count', (event: MessageEvent<string>) => {
      try {
        const payload = JSON.parse(event.data) as { unreadCount?: number }
        if (typeof payload.unreadCount === 'number') {
          unreadCount.value = payload.unreadCount
          postBroadcast({ type: 'unread_sync', unreadCount: payload.unreadCount })
        }
      } catch {
        // 忽略非法载荷
      }
    })

    source.addEventListener('import_job_update', (event: MessageEvent<string>) => {
      try {
        const payload = JSON.parse(event.data) as SseImportJobUpdatePayload
        latestImportJobEvent.value = payload
        importJobEventSeq.value += 1
      } catch {
        // 忽略非法载荷
      }
    })

    source.addEventListener('dashboard_refresh', (event: MessageEvent<string>) => {
      try {
        const payload = JSON.parse(event.data) as SseDashboardRefreshPayload
        latestDashboardRefresh.value = payload
        dashboardRefreshSeq.value += 1
      } catch {
        // 忽略非法载荷
      }
    })

    source.onerror = () => {
      connected.value = false
      if (eventSource === source) {
        source.close()
        eventSource = null
        scheduleReconnect()
      }
    }

    void fetchUnreadCount()
  }

  const disconnect = () => {
    clearReconnectTimer()
    reconnectDelayMs = INITIAL_RECONNECT_DELAY_MS
    connected.value = false
    if (eventSource) {
      eventSource.close()
      eventSource = null
    }
    if (visibilityListenerBound) {
      document.removeEventListener('visibilitychange', handleVisibilityChange)
      visibilityListenerBound = false
    }
    if (broadcastChannel) {
      broadcastChannel.close()
      broadcastChannel = null
    }
    unreadCount.value = 0
    items.value = []
    total.value = 0
    page.value = 0
    hasMore.value = false
  }

  return {
    connected,
    unreadCount,
    items,
    total,
    hasMore,
    loading,
    unreadOnly,
    latestImportJobEvent,
    importJobEventSeq,
    latestDashboardRefresh,
    dashboardRefreshSeq,
    politeAnnouncement,
    assertiveAnnouncement,
    registerActionHandler,
    connect,
    disconnect,
    fetchUnreadCount,
    fetchNotifications,
    setUnreadOnly,
    markAsRead,
    markAllAsRead,
    removeNotification,
    clearRead,
  }
})
