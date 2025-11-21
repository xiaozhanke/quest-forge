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
}

export interface UpdatePasswordRequest {
  oldPassword: string
  newPassword: string
  confirmPassword: string
}
