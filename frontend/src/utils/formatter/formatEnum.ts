import type { EnumType } from '@/enums'

/**
 * 格式化枚举 Label
 * @param map 枚举的 Map 对象
 * @param value 当前值
 */
export const formatEnumLabel = (
  map: Record<string, EnumType>,
  value: string | number | boolean | undefined | null,
): string => {
  if (value === undefined || value === null) return '-'
  const key = String(value)
  return map[key]?.label || String(value)
}
