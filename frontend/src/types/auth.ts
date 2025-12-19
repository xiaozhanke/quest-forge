import type { UserRole } from './user'

export interface LoginForm {
  username: string
  password: string
}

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
