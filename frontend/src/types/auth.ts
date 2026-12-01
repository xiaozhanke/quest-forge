import type { UserRole } from './user'

/** 登录表单参数 */
export interface LoginForm {
  username: string
  password: string
}

/** CSRF 令牌响应 */
export interface CsrfTokenResponse {
  headerName: string
  parameterName: string
  token: string
}

/** 当前登录用户信息 */
export interface UserProfile {
  id: string
  username: string
  nickname: string
  phone: string | null
  email: string | null
  avatar?: string
  description?: string
  roles: UserRole[]
}

/** 会话状态探测响应 */
export interface AuthSessionResponse {
  authenticated: boolean
  user: UserProfile | null
}
