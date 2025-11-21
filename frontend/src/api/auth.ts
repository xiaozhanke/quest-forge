import request from './request'
import type { LoginRequest, UpdatePasswordRequest, UserProfile } from '@/types/auth'

/**
 * 用户登录
 * @param username 用户名
 * @param password 密码
 */
export const authLogin = (params: LoginRequest): Promise<void> => {
  return request.post('/auth/login', params, { noAuth: true })
}

/**
 * 用户登出
 */
export const authLogout = (): Promise<void> => {
  return request.post('/auth/logout')
}

/**
 * 获取当前用户
 */
export const authUserCurrent = (): Promise<UserProfile> => {
  return request.get('/auth/me')
}

/**
 * 更新当前用户信息
 * @param user 用户信息
 */
export const userProfileUpdate = (user: UserProfile) => {
  return request.put('/users/me/profiles', user)
}

/**
 * 更新当前用户密码
 * @param params 密码参数
 */
export const userPasswordUpdate = (params: UpdatePasswordRequest) => {
  return request.put('/users/me/password', params)
}
