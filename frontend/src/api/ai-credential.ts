import request from '@/utils/request'
import type { AiCredential, AiCredentialForm, DeepSeekBalance } from '@/types/ai-credential'

/**
 * 保存 AI 凭证
 */
export const saveAiCredential = (data: AiCredentialForm) => {
  return request.put<AiCredential>('/users/me/ai-credentials', data)
}

/**
 * 获取 AI 凭证
 */
export const getAiCredential = () => {
  return request.get<AiCredential>('/users/me/ai-credentials')
}

/**
 * 删除 AI 凭证
 */
export const deleteAiCredential = () => {
  return request.delete<void>('/users/me/ai-credentials')
}

/**
 * 获取 DeepSeek 余额
 */
export const getDeepSeekBalance = () => {
  return request.get<DeepSeekBalance>('/users/me/ai-credentials/balance')
}
