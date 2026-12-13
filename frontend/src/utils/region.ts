import type { RegionOption } from '@/types/region'

const compactRegionLabel = (text: string) => text.replace(/[\s·•・/\\\-_—,，]+/g, '')

const findPathByNodeLabel = (options: RegionOption[], targetLabel: string): number[] => {
  const target = compactRegionLabel(targetLabel)
  if (!target) return []
  for (const opt of options) {
    if (compactRegionLabel(opt.label) === target) {
      return [opt.value]
    }
    if (opt.children?.length) {
      const childPath = findPathByNodeLabel(opt.children, targetLabel)
      if (childPath.length > 0) {
        return [opt.value, ...childPath]
      }
    }
  }
  return []
}

/**
 * 将地区文本解析为 el-cascader 路径 ID 数组：
 * - 优先按“上海市·徐汇区”逐段匹配；
 * - 兼容无间隔号写法（“上海市徐汇区”）及历史存量单区名（“徐汇区”→自动定位至“上海市·徐汇区”）
 */
export const resolveRegionPath = (options: RegionOption[], regionLabel?: string | null): number[] => {
  const raw = regionLabel?.trim()
  if (!raw || options.length === 0) return []

  const segments = raw
    .split(/[·•・/\s-]+/)
    .map((s) => s.trim())
    .filter(Boolean)

  if (segments.length > 0) {
    const exactPath: number[] = []
    let cursor = options
    let allMatched = true
    for (const seg of segments) {
      const matched = cursor.find((opt) => opt.label === seg)
      if (!matched) {
        allMatched = false
        break
      }
      exactPath.push(matched.value)
      cursor = matched.children ?? []
    }
    if (allMatched && exactPath.length > 0) {
      return exactPath
    }
  }

  // 兜底 1：尝试把整个无分隔字符串按全路径拼接匹配（如 “上海市徐汇区”）
  const compactTarget = compactRegionLabel(raw)
  const findByFullPath = (nodes: RegionOption[], prefixLabels: string[], prefixIds: number[]): number[] => {
    for (const opt of nodes) {
      const nextLabels = [...prefixLabels, opt.label]
      const nextIds = [...prefixIds, opt.value]
      if (compactRegionLabel(nextLabels.join('')) === compactTarget) {
        return nextIds
      }
      if (opt.children?.length) {
        const found = findByFullPath(opt.children, nextLabels, nextIds)
        if (found.length > 0) return found
      }
    }
    return []
  }
  const fullPathMatch = findByFullPath(options, [], [])
  if (fullPathMatch.length > 0) {
    return fullPathMatch
  }

  // 兜底 2：历史单区名（如 “徐汇区”）递归匹配对应树节点并自动补全父级路径
  return findPathByNodeLabel(options, raw)
}
