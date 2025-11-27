/**
 * 分页响应结构
 */
export interface PageResult<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
  first: boolean
  last: boolean
  hasPrevious: boolean
  hasNext: boolean
}

/**
 * 分页请求参数
 */
export interface PageParams {
  page: number
  size: number
  sort?: string
}

/**
 * 字段校验错误详情
 * 当发生参数校验失败 (INVALID_ARGUMENT) 时，会返回此列表
 */
export interface FieldViolation {
  /**
   * 校验失败的字段名
   * @example "username", "password"
   */
  field: string

  /**
   * 该字段错误的具体描述
   * @example "用户名不能为空", "密码长度不能少于6位"
   */
  description: string
}

/**
 * 核心错误体，包含了所有关于错误的描述信息
 */
export interface RestErrorBody {
  /**
   * HTTP 状态码
   * @example 400, 401, 403, 404, 500
   */
  code: number

  /**
   * 规范化的、可编程的业务错误状态码
   * @example "INVALID_ARGUMENT", "UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND", "INTERNAL_ERROR"
   */
  status: string

  /**
   * 面向开发者的可读错误消息
   * @example "请求参数无效"
   */
  message: string

  /**
   * (可选) 字段校验详情列表
   * 通常仅在 status 为 "INVALID_ARGUMENT" (HTTP 400) 时存在
   */
  details?: FieldViolation[]
}

/**
 * REST 接口统一错误响应结构
 */
export interface RestErrorResponse {
  /**
   * 错误详情容器
   */
  error: RestErrorBody
}
