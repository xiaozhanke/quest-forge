import request from '@/utils/request'
import type { PageParams, PageResult } from '@/types/api'
import type { Question, QuestionForm, QuestionQuery } from '@/types/question'

// ================= 试题管理 API =================

/**
 * 分页查询试题
 */
export const getQuestionPage = (params: PageParams & QuestionQuery) => {
  return request.get<PageResult<Question>>('/questions/page', { params })
}

/**
 * 创建试题
 */
export function createQuestion(data: QuestionForm) {
  return request.post<Question>('/questions', data)
}

/**
 * 获取试题详情
 */
export function getQuestion(id: string) {
  return request.get<Question>(`/questions/${id}`)
}

/**
 * 更新试题
 */
export function updateQuestion(id: string, data: QuestionForm) {
  return request.put<Question>(`/questions/${id}`, data)
}

/**
 * 删除试题
 */
export function deleteQuestion(id: string) {
  return request.delete<void>(`/questions/${id}`)
}

/**
 * 批量删除试题
 */
export function deleteQuestions(ids: string[]) {
  return request.delete<void>('/questions', { data: ids })
}
