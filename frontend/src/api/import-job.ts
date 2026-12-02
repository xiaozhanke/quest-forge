import request from '@/utils/request'
import type { PageResult } from '@/types/api'
import type {
  ImportJob,
  ImportJobPageQuery,
  SaveImportJobMarkdownPayload,
} from '@/types/import-job'

// ================= 试卷导入任务 API =================

/**
 * 上传原文件并创建试卷导入任务
 * @param file 试卷原文件（支持 .pdf / .docx）
 */
export function createImportJob(file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return request.post<ImportJob>('/import-jobs', formData, {
    headers: {
      'Content-Type': 'multipart/form-data',
    },
  })
}

/**
 * 分页查询导入任务列表
 * @param params 分页及筛选参数
 */
export function listImportJobs(params?: ImportJobPageQuery) {
  return request.get<PageResult<ImportJob>>('/import-jobs', { params })
}

/**
 * 获取单个导入任务详情
 * @param id 导入任务 ID
 */
export function getImportJob(id: string) {
  return request.get<ImportJob>(`/import-jobs/${id}`)
}

/**
 * 保存试卷工坊校对后的 Markdown 文稿
 * @param id 导入任务 ID
 * @param editedMarkdown 校对后的 Markdown 文本
 */
export function saveImportJobMarkdown(id: string, editedMarkdown: string) {
  const payload: SaveImportJobMarkdownPayload = { editedMarkdown }
  return request.put<ImportJob>(`/import-jobs/${id}/markdown`, payload)
}

/**
 * 触发基于校对稿的 AI 结构化拆题并入库
 * @param id 导入任务 ID
 */
export function triggerImportStructuring(id: string) {
  return request.post<ImportJob>(`/import-jobs/${id}/structure`)
}

/**
 * 重试失败的导入任务
 * @param id 导入任务 ID
 */
export function retryImportJob(id: string) {
  return request.post<ImportJob>(`/import-jobs/${id}/retry`)
}

/**
 * 手动取消进行中的导入任务
 * @param id 导入任务 ID
 */
export function cancelImportJob(id: string) {
  return request.post<ImportJob>(`/import-jobs/${id}/cancel`)
}

/**
 * 删除导入任务记录（不删除已生成的试卷）
 * @param id 导入任务 ID
 */
export function deleteImportJob(id: string) {
  return request.delete<void>(`/import-jobs/${id}`)
}
