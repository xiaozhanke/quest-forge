import request from '@/utils/request'
import type { PageParams, PageResult } from '@/types/api'
import type {
  CoreCompetency,
  KnowledgePointNode,
  QuestionBankItem,
  QuestionGroup,
  QuestionGroupClonePayload,
  QuestionGroupCloneResult,
  QuestionGroupSavePayload,
  QuestionQuery,
  QuestionSavePayload,
  QuestionUsage,
  ReviewStatusUpdatePayload,
} from '@/types/question'

// ================= 新版题库、知识点与核心素养 API =================

/**
 * 分页多维检索题库母题（支持独立题与题组子题）
 * @param params 分页及多维筛选条件
 */
export function queryQuestionsV2(params: Partial<PageParams> & QuestionQuery) {
  return request.get<PageResult<QuestionBankItem>>('/v2/questions', { params })
}

/**
 * 获取单个母题详情
 * @param id 母题 ID
 */
export function getQuestionV2(id: string) {
  return request.get<QuestionBankItem>(`/v2/questions/${id}`)
}

/**
 * 查询母题（及其所属大题）被其他活跃试卷引用的情况
 * @param id 母题 ID
 * @param excludePaperId 排除的当前试卷 ID（可选）
 */
export function getQuestionUsage(id: string, excludePaperId?: string) {
  return request.get<QuestionUsage>(`/v2/questions/${id}/usage`, {
    params: excludePaperId ? { excludePaperId } : undefined,
  })
}

/**
 * 手动创建独立母题并入库
 * @param payload 试题录入载荷
 */
export function createQuestionV2(payload: QuestionSavePayload) {
  return request.post<QuestionBankItem>('/v2/questions', payload)
}

/**
 * 在线更新母题内容及多维属性（全量覆盖，归属大题时须回传 groupId）
 * @param id 母题 ID
 * @param payload 试题更新载荷
 */
export function updateQuestionV2(id: string, payload: QuestionSavePayload) {
  return request.put<QuestionBankItem>(`/v2/questions/${id}`, payload)
}

/**
 * 母题三审三校状态流转
 * @param id 母题 ID
 * @param status 目标审核状态
 */
export function updateQuestionStatusV2(id: string, status: string) {
  const payload: ReviewStatusUpdatePayload = { status }
  return request.patch<QuestionBankItem>(`/v2/questions/${id}/status`, payload)
}

/**
 * 软删除母题
 * @param id 母题 ID
 */
export function deleteQuestionV2(id: string) {
  return request.delete<void>(`/v2/questions/${id}`)
}

/**
 * 分页查询情境题组列表
 * @param params 分页及多维筛选条件
 */
export function queryQuestionGroups(params: Partial<PageParams> & QuestionQuery) {
  return request.get<PageResult<QuestionGroup>>('/v2/questions/groups', { params })
}

/**
 * 获取情境题组详情（含递进子题列表）
 * @param groupId 题组 ID
 */
export function getQuestionGroup(groupId: string) {
  return request.get<QuestionGroup>(`/v2/questions/groups/${groupId}`)
}

/**
 * 更新情境大题信息（不传 subQuestions 时保留原有子题不覆盖）
 * @param groupId 题组 ID
 * @param payload 大题更新载荷
 */
export function updateQuestionGroup(groupId: string, payload: QuestionGroupSavePayload) {
  return request.put<QuestionGroup>(`/v2/questions/groups/${groupId}`, payload)
}

/**
 * 查询情境大题被其他活跃试卷引用的情况
 * @param groupId 题组 ID
 * @param excludePaperId 排除的当前试卷 ID（可选）
 */
export function getQuestionGroupUsage(groupId: string, excludePaperId?: string) {
  return request.get<QuestionUsage>(`/v2/questions/groups/${groupId}/usage`, {
    params: excludePaperId ? { excludePaperId } : undefined,
  })
}

/**
 * 写时复制克隆情境大题另存为新大题（支持同步应用标题/材料或单道子问修改）
 * @param groupId 原题组 ID
 * @param payload 克隆覆盖载荷
 */
export function cloneQuestionGroup(groupId: string, payload?: QuestionGroupClonePayload) {
  return request.post<QuestionGroupCloneResult>(`/v2/questions/groups/${groupId}/clone`, payload ?? {})
}

/**
 * 情境题组三审三校状态流转
 * @param groupId 题组 ID
 * @param status 目标审核状态
 */
export function updateQuestionGroupStatus(groupId: string, status: string) {
  const payload: ReviewStatusUpdatePayload = { status }
  return request.patch<QuestionGroup>(`/v2/questions/groups/${groupId}/status`, payload)
}

/**
 * 软删除情境题组及其子题
 * @param groupId 题组 ID
 */
export function deleteQuestionGroup(groupId: string) {
  return request.delete<void>(`/v2/questions/groups/${groupId}`)
}

/**
 * 获取学科知识点树形结构
 * @param subject 学科编码（可选）
 * @param moduleType 课程模块类型（可选）
 */
export function getKnowledgePointTree(subject?: string, moduleType?: string) {
  return request.get<KnowledgePointNode[]>('/knowledge-points/tree', {
    params: { subject, moduleType },
  })
}

/**
 * 获取学科核心素养字典列表
 * @param subject 学科编码（可选）
 */
export function getCoreCompetencies(subject?: string) {
  return request.get<CoreCompetency[]>('/competencies', {
    params: { subject },
  })
}
