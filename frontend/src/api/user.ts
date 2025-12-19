import request from '@/utils/request'
import type { PageParams, PageResult } from '@/types/api'
import type { User, UserForm, UpdatePasswordForm } from '@/types/user'
import type { UserProfile } from '@/types/auth'

// ================= 用户管理 API =================

/**
 * 分页查询用户
 */
export const getUserPage = (params: PageParams & { searchKey?: string }) => {
  return request.get<PageResult<User>>('/users/page', { params })
}

/**
 * 创建用户
 */
export function createUser(data: UserForm) {
  return request.post<User>('/users', data)
}

/**
 * 更新用户
 */
export function updateUser(id: string, data: UserForm) {
  return request.put<User>(`/users/${id}`, data)
}

/**
 * 删除用户
 */
export function deleteUser(id: string) {
  return request.delete<void>(`/users/${id}`)
}

/**
 * 重置用户密码 (管理员)
 * @param userId 用户 Id
 * @param password 新密码
 */
export function resetUserPassword(userId: string, password: string) {
  return request.put<void>(`/users/${userId}/password/reset`, { password })
}

/**
 * 更新当前用户信息
 * @param user 用户信息
 */
export const updateCurrentUserProfile = (user: UserProfile) => {
  return request.put<User>('/users/me/profiles', user)
}

/**
 * 更新当前用户密码
 * @param params 密码参数
 */
export const updateCurrentUserPassword = (params: UpdatePasswordForm) => {
  return request.put<User>('/users/me/password', params)
}
