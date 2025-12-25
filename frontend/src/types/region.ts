/**
 * 地区树形结构
 * 用于 el-cascader 级联选择器
 */
export interface RegionOption {
  /** 地区 ID */
  value: number
  /** 地区名称 */
  label: string
  /** 地区代码 */
  code: string
  /** 子地区列表 */
  children?: RegionOption[]
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  [key: string]: any
}
