/**
 * 分页响应结构
 */
export interface PageResult<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

/**
 * 分页请求参数
 */
export interface PageParams {
  page: number
  size: number
  sort?: string
}
