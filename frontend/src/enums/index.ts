/**
 * 基础枚举项接口
 */
export interface EnumType {
  value: string | number | boolean
  label: string
  uid: string | number
  color?: string // 配合 el-tag 的 type (success/warning/danger/info/primary) 或 hex 颜色
  disabled?: boolean // 可选：是否在下拉框中禁用
}

/**
 * 定义时的配置项结构
 * TValue: 值类型
 * TKey: 键名类型 (用于代码逻辑引用)
 */
interface EnumDef<TValue extends string | number | boolean, TKey extends string>
  extends Omit<EnumType, 'value' | 'uid'> {
  key: TKey
  value: TValue
}

/**
 * 创建枚举管理器的工厂函数
 * @param definitions 枚举定义数组 (必须使用 as const 以获得字面量类型)
 */
export const createEnum = <TValue extends string | number | boolean, TKey extends string>(
  definitions: readonly EnumDef<TValue, TKey>[],
) => {
  // 生成 Enum 对象 (用于逻辑判断: UserStatus.Enum.Active === 1)
  const Enum = {} as Record<TKey, TValue>

  // 生成 Map 对象 (用于格式化: UserStatus.Map[1].label)
  const Map = {} as Record<string, EnumType>

  // 生成 Options 数组 (用于下拉框: v-for="item in UserStatus.Options")
  const Options: EnumType[] = []

  definitions.forEach((def) => {
    // 填充 Enum
    Enum[def.key] = def.value

    // 构造标准 EnumType 对象
    const enumTypeItem: EnumType = {
      value: def.value,
      label: def.label,
      uid: typeof def.value === 'boolean' ? String(def.value) : def.value,
      color: def.color,
      disabled: def.disabled,
    }

    // 填充 Map
    Map[String(def.value)] = enumTypeItem

    // 填充 Options
    Options.push(enumTypeItem)
  })

  return {
    Enum,
    Map,
    Options,
    // 辅助方法：判断值是否有效
    has: (value: unknown): value is TValue => Object.values(Enum).includes(value as TValue),
  }
}
