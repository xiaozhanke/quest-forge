/**
 * 角色数据对象 (VO)
 */
export interface RoleVO {
  id: number
  name: string
  code: string
  description?: string
  createUser: string
  createTime: string
  updateUser: string
  updateTime: string
}

/**
 * 角色表单对象 (DTO)
 */
export interface RoleDTO {
  id?: number
  name: string
  code: string
  description?: string
}

/**
 * 角色简要信息
 */
export interface RoleInfo {
  name: string
  code: string
}

/**
 * 用户数据对象 (VO)
 */
export interface UserVO {
  id: number
  username: string
  nickname: string
  email?: string
  phone?: string
  avatar?: string
  roles?: RoleInfo[]
  createUser: string
  createTime: string
  updateUser: string
  updateTime: string
}

/**
 * 用户表单对象 (DTO)
 */
export interface UserDTO {
  id?: number
  username: string
  nickname: string
  password?: string
  email?: string
  phone?: string
  avatar?: string
}
