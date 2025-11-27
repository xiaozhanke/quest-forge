import type { UserRole } from './user'

export interface LoginRequest {
  username: string
  password: string
}

export interface UserProfile {
  id: string
  username: string
  nickname: string
  phone?: string
  email?: string
  avatar?: string
  roles: UserRole[]
}
