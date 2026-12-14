import type { ImportFileType, ImportJobStatus } from './import-job'

export type NotificationCategory = 'IMPORT' | 'SYSTEM'

export type NotificationLevel = 'INFO' | 'SUCCESS' | 'WARNING' | 'ERROR'

export type NotificationEventType =
  | 'IMPORT_MD_READY'
  | 'IMPORT_COMPLETED'
  | 'IMPORT_FAILED'
  | 'SYSTEM_NOTICE'

export type WorkspaceBizType = 'IMPORT_JOB' | 'PAPER' | 'QUESTION' | 'QUESTION_GROUP'

export interface UserNotification {
  id: string
  category: NotificationCategory
  eventType: NotificationEventType
  level: NotificationLevel
  title: string
  content: string
  bizType?: WorkspaceBizType | null
  bizId?: string | null
  metadata?: Record<string, unknown>
  isRead: boolean
  readTime?: string | null
  createTime: string
  updateTime?: string
}

export interface NotificationQueryParams {
  page?: number
  size?: number
  sort?: string
  unreadOnly?: boolean
  category?: NotificationCategory | ''
}

export interface NotificationUnreadCount {
  unreadCount: number
}

export interface SseNotificationPayload {
  notification: UserNotification
  unreadCount: number
}

export interface SseImportJobUpdatePayload {
  id: string
  fileName: string
  fileType: ImportFileType | ''
  status: ImportJobStatus
  progress: number
  errorMessage: string
  generatedPaperId: string
  createUser: string
  createTime: string
  updateTime: string
}

export interface SseDashboardRefreshPayload {
  reason: string
  bizType?: string
  bizId?: string
}
