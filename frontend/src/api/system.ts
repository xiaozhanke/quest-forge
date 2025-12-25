import request from '@/utils/request'
import type { Permission } from '@/types/system'
import type { UserRole } from '@/types/user'
import type { RegionOption } from '@/types/region'

// ================= 系统权限配置 API =================

/**
 * 获取所有权限列表
 */
export function getPermissionList() {
  return request.get<Array<Permission>>('/system/permissions')
}

/**
 * 获取所有角色列表
 */
export function getRoleList() {
  return request.get<Array<UserRole>>('/system/roles')
}

/**
 * 获取角色权限矩阵
 */
export function getPermissionMatrix() {
  return request.get<Record<string, string[]>>('/system/matrix')
}

/**
 * 更新角色权限
 */
export function updateRolePermissions(roleCode: string, permissionCodes: string[]) {
  return request.put<void>(`/system/roles/${roleCode}/permissions`, permissionCodes)
}

// ================= 地区数据 API =================

/**
 * 获取地区树形结构
 * 用于级联选择器
 */
export function getRegionTree() {
  return request.get<Array<RegionOption>>('/system/regions')
}
