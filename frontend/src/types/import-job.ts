import type { PageParams } from '@/types/api'

/**
 * 试卷导入任务状态
 * 与后端 PaperImportJob 状态机保持一致
 */
export type ImportJobStatus =
  | 'PENDING'
  | 'PARSING_MD'
  | 'MD_REVIEW'
  | 'AI_STRUCTURING'
  | 'COMPLETED'
  | 'FAILED'

/**
 * 支持导入的原文件类型
 */
export type ImportFileType = 'PDF' | 'DOCX'

/**
 * 试卷导入任务实体
 */
export interface ImportJob {
  /** 任务 ID */
  id: string
  /** 原文件记录 ID */
  sourceFileId: string
  /** 原文件名（可选展示字段） */
  fileName?: string
  /** 原文件类型 */
  fileType: ImportFileType
  /** Doc Worker 异步任务 ID */
  workerTaskId?: string | null
  /** 当前任务状态 */
  status: ImportJobStatus
  /** 任务进度（0 ~ 100） */
  progress: number
  /** 失败错误信息 */
  errorMessage?: string | null
  /** Doc Worker 转换且重写图片链接后的原始 Markdown */
  rawMarkdown?: string | null
  /** 教师在试卷工坊校对保存后的 Markdown 定稿 */
  editedMarkdown?: string | null
  /** AI 结构化拆题入库后生成的试卷 ID */
  generatedPaperId?: string | null
  /** 创建人 */
  creator?: string
  /** 创建时间 */
  createTime?: string
  /** 更新时间 */
  updateTime?: string
}

/**
 * 导入任务分页查询参数
 */
export interface ImportJobPageQuery extends Partial<PageParams> {
  /** 任务状态筛选 */
  status?: ImportJobStatus | ''
  /** 原文件类型筛选 */
  fileType?: ImportFileType | ''
  /** 关键词筛选 */
  keyword?: string
}

/**
 * 保存校对稿请求载荷
 */
export interface SaveImportJobMarkdownPayload {
  /** 校对后的 Markdown 内容 */
  editedMarkdown: string
}
