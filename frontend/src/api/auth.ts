import type { AxiosRequestConfig } from 'axios'
import request from '@/utils/request'
import type { AuthSessionResponse, CsrfTokenResponse, LoginForm, UserProfile } from '@/types/auth'

/** 探测当前登录态并同步 CSRF Cookie（未登录正常返回 authenticated=false） */
export const getAuthSession = () => {
  return request.get<AuthSessionResponse>('/auth/session', { noAuth: true, silent: true })
}

/** 获取并同步 CSRF Cookie（XSRF-TOKEN） */
export const fetchCsrfToken = () => {
  return request.get<CsrfTokenResponse>('/auth/csrf', { noAuth: true, silent: true })
}

/** 用户名密码登录（创建有状态 Session 并下发 HttpOnly Cookie） */
export const login = (params: LoginForm) => {
  return request.post<UserProfile>('/auth/login', params, { noAuth: true })
}

/** 退出登录并销毁服务端 Session */
export const logout = () => {
  return request.post<void>('/auth/logout', undefined, { noAuth: true, silent: true })
}

/** 获取当前登录用户信息 */
export const getCurrentUser = (config?: AxiosRequestConfig) => {
  return request.get<UserProfile>('/auth/me', config)
}
