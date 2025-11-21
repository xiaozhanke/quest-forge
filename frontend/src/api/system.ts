import request from './request'
import type { PageParams, PageResult } from '@/types/api'
import type { RoleVO, RoleDTO, UserVO, UserDTO } from '@/types/system'

// ================= 角色管理 API =================

/**
 * 分页查询角色
 */
export function roleQueryPage(queryParams: Partial<RoleDTO>, pageParams: PageParams): Promise<PageResult<RoleVO>> {
  return request.get('/roles/page', { params: { ...queryParams, ...pageParams } })
}

/**
 * 查询角色列表
 */
export function roleQueryList(queryParams: Partial<RoleDTO>): Promise<Array<RoleVO>> {
  return request.get('/roles/list', { params: { ...queryParams } })
}

/**
 * 新增角色
 */
export function roleAdd(data: RoleDTO) {
  return request.post<RoleVO>('/roles', data)
}

/**
 * 修改角色
 */
export function roleUpdate(id: number, data: RoleDTO) {
  return request.put<unknown, RoleVO>(`/roles/${id}`, data)
}

/**
 * 删除角色
 */
export function roleDelete(id: number) {
  return request.delete(`/roles/${id}`)
}

// ================= 用户管理 API =================

/**
 * 分页查询用户
 */
export function userQueryPage(queryParams: Partial<UserDTO>, pageParams: PageParams): Promise<PageResult<UserVO>> {
  return request.get('/users/page', {
    params: { ...queryParams, ...pageParams },
  })
}

/**
 * 新增用户
 */
export function userAdd(data: UserDTO) {
  return request.post<UserDTO>('/users', data)
}

/**
 * 修改用户
 */
export function userUpdate(id: number, data: UserDTO) {
  return request.put<UserDTO>(`/users/${id}`, data)
}

/**
 * 删除用户
 */
export function userDelete(id: number) {
  return request.delete(`/users/${id}`)
}

/**
 * 分配角色
 * @param userId 用户 Id
 * @param roleCodeList 角色编码列表
 */
export function userAssignRoles(userId: number, roleCodeList: string[]) {
  return request.put(`/users/${userId}/roles`, roleCodeList)
}
