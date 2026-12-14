import type { ImportFileType, ImportJobStatus } from './import-job'
import type { WorkspaceBizType } from './notification'

export type DashboardScope = 'PERSONAL' | 'ALL'

export type ActivityFilterCategory = 'ALL' | 'IMPORT' | 'COMPOSED'

export type WorkspaceActivityType =
  | 'IMPORT_IN_PROGRESS'
  | 'IMPORT_MD_READY'
  | 'IMPORT_COMPLETED'
  | 'IMPORT_FAILED'
  | 'PAPER_CREATED'

export interface DashboardStats {
  questionTotal: number
  questionGroupTotal: number
  recentQuestionCount: number
  paperTotal: number
  uploadedPaperTotal: number
  composedPaperTotal: number
  recentPaperCount: number
  importJobTotal: number
  importInProgressCount: number
  importPendingReviewCount: number
  importFailedCount: number
}

export interface WorkspaceActivity {
  id: string
  actorUsername: string
  actorNickname: string
  activityType: WorkspaceActivityType
  title: string
  description: string
  bizType?: WorkspaceBizType | null
  bizId?: string | null
  eventTime?: string | null
  importStatus?: ImportJobStatus | null
  importProgress?: number | null
  fileType?: ImportFileType | null
  generatedPaperId?: string | null
  errorMessage?: string | null
  metadata?: Record<string, unknown>
  createTime: string
}

export interface DashboardOverview {
  scope: DashboardScope
  stats: DashboardStats
  recentActivities: WorkspaceActivity[]
}
