import request from '@/utils/request'
import type { PageParams, PageResult } from '@/types/api'
import type { ActivityFilterCategory, DashboardOverview, WorkspaceActivity } from '@/types/dashboard'

// ================= 首页工作台 API =================

/**
 * 获取首页工作台聚合总览（管理员/教研员默认全员范围，其余角色个人范围）
 */
export function getDashboardOverview() {
  return request.get<DashboardOverview>('/dashboard/overview')
}

/**
 * 分页查询工作台历史业务动态（支持按全部/试卷导入/自组试卷筛选）
 */
export function listDashboardActivities(params?: PageParams & { category?: ActivityFilterCategory }) {
  return request.get<PageResult<WorkspaceActivity>>('/dashboard/activities', { params })
}
