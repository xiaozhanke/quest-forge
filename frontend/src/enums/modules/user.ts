import { createEnum } from '@/enums'

/**
 * 用户状态
 */
export const UserStatus = createEnum([
  { key: 'ENABLED', value: 'ENABLED', label: '正常' },
  { key: 'DISABLED', value: 'DISABLED', label: '停用' },
  { key: 'LOCKED', value: 'LOCKED', label: '锁定' },
] as const)
export type UserStatusValue = (typeof UserStatus.Enum)[keyof typeof UserStatus.Enum]
