import request from '@/utils/request'
import type { LoginRequest, UserProfile } from '@/types/auth'

// ================= 用户认证 API =================

/**
 * 用户登录
 */
export const login = (params: LoginRequest) => {
  return request.post<void>('/auth/login', params, { noAuth: true })
}

/**
 * 用户登出
 */
export const logout = () => {
  return request.post<void>('/auth/logout')
}

/**
 * 获取当前用户
 */
export const getCurrentUser = () => {
  return request.get<UserProfile>('/auth/me')
}
