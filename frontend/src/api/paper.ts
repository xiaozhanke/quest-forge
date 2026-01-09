import request from '@/utils/request'
import type { PageParams, PageResult } from '@/types/api'
import type { Paper, PaperForm, PaperStructure } from '@/types/paper'

// ================= 试卷管理 API =================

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
 * 上传试卷文件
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
 * 获取试卷结构详情
 */
export function getPaperStructure(id: string) {
  return request.get<PaperStructure>(`/papers/${id}/structure`)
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
