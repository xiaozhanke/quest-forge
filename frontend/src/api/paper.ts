import request from '@/utils/request'
import type { AxiosResponse } from 'axios'
import type { PageParams, PageResult } from '@/types/api'
import type {
  Paper,
  PaperComposition,
  PaperExportType,
  PaperForm,
  PaperItemPayload,
} from '@/types/paper'

// ================= 试卷管理与组卷编排 API =================

/**
 * 分页查询试卷
 */
export const getPaperPage = (params: PageParams & Partial<PaperForm>) => {
  return request.get<PageResult<Paper>>('/papers/page', { params })
}

/**
 * 创建试卷
 */
export function createPaper(data: PaperForm) {
  return request.post<Paper>('/papers', data)
}

/**
 * 上传试卷文件（兼容旧版，新版试卷导入请使用 createImportJob）
 */
export function uploadPaper(file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return request.post<Paper>('/papers', formData, {
    headers: {
      'Content-Type': 'multipart/form-data',
    },
  })
}

/**
 * 获取试卷详情
 */
export function getPaper(id: string) {
  return request.get<Paper>(`/papers/${id}`)
}

/**
 * 更新试卷
 */
export function updatePaper(id: string, data: PaperForm) {
  return request.put<Paper>(`/papers/${id}`, data)
}

/**
 * 删除试卷
 */
export function deletePaper(id: string) {
  return request.delete<void>(`/papers/${id}`)
}

/**
 * 批量删除试卷
 */
export function deletePapers(ids: string[]) {
  return request.delete<void>('/papers', { data: ids })
}

/**
 * 获取试卷大题栏目与编排项列表
 * @param id 试卷 ID
 */
export function getPaperItems(id: string) {
  return request.get<PaperComposition>(`/papers/${id}/items`)
}

/**
 * 保存试卷大题栏目与组卷编排（支持独立题与情境题组）
 * @param id 试卷 ID
 * @param data 编排载荷
 */
export function savePaperItems(id: string, data: PaperItemPayload) {
  return request.put<PaperComposition>(`/papers/${id}/items`, data)
}

/**
 * 试卷审核状态流转（DRAFT -> PENDING_REVIEW -> APPROVED -> PUBLISHED）
 * @param id 试卷 ID
 * @param status 目标审核状态
 */
export function updatePaperStatus(id: string, status: string) {
  return request.patch<Paper>(`/papers/${id}/status`, { status })
}

/**
 * 导出试卷标准化“三件套”文档（Blob 二进制流）
 * @param id 试卷 ID
 * @param type 导出类型：paper（规范试卷.docx）、answer（答案与评分标准.docx）、spec-table（多维细目表.xlsx）
 */
export function exportPaperDocument(id: string, type: PaperExportType) {
  return request.get<AxiosResponse<Blob>>(`/papers/${id}/export`, {
    params: { type },
    responseType: 'blob',
    showLoading: true,
  })
}
