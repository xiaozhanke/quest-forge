/**
 * 用户角色
 */
export interface UserRole {
  code: string
  name: string
}

/**
 * 用户状态
 */
export type UserStatus = 'ENABLED' | 'DISABLED' | 'LOCKED'

/**
 * 用户
 */
export interface User {
  id: string
  username: string
  nickname: string
  email?: string
  phone?: string
  avatar?: string
  roles?: UserRole[]
  createUser?: string
  createTime?: string
  updateUser?: string
  updateTime?: string
  lastLoginTime?: string
  status: UserStatus
  description?: string
}

/**
 * 用户表单
 */
export interface UserForm {
  id?: string
  username: string
  nickname: string
  password?: string
  email?: string
  phone?: string
  avatar?: string
  status?: UserStatus
  description?: string
  roles?: string[]
}

/**
 * 修改密码表单
 */
export interface UpdatePasswordForm {
  oldPassword?: string
  newPassword: string
  confirmPassword: string
}
