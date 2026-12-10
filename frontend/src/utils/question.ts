import type { QuestionOption, ScoringPoint } from '@/types/question'
import { COGNITIVE_LEVEL_LABEL_MAP } from '@/enums/modules/question'

/**
 * 将未知字段安全转为字符串（避免对象直接 stringification 产生 [object Object]）
 */
const toSafeString = (val: unknown): string => {
  if (typeof val === 'string') return val
  if (typeof val === 'number' || typeof val === 'boolean') return String(val)
  return ''
}

/**
 * 安全解析试题选项 JSON 字符串（兼容数组与对象字典两种格式）
 */
export function parseQuestionOptions(optionsJson?: string | null): QuestionOption[] {
  if (!optionsJson) return []
  try {
    const parsed: unknown = JSON.parse(optionsJson)
    if (Array.isArray(parsed)) {
      return parsed.map((opt) => {
        if (typeof opt === 'string') {
          return { content: opt }
        }
        if (opt && typeof opt === 'object') {
          const record = opt as Record<string, unknown>
          return {
            key: typeof record.key === 'string' ? record.key : undefined,
            content: toSafeString(record.content),
          }
        }
        return { content: toSafeString(opt) }
      })
    }
    if (parsed && typeof parsed === 'object') {
      return Object.entries(parsed as Record<string, unknown>).map(([key, content]) => ({
        key,
        content: toSafeString(content),
      }))
    }
    return []
  } catch {
    return []
  }
}

/**
 * 安全解析分步采分点 JSON 字符串
 */
export function parseScoringRubric(rubricJson?: string | null): ScoringPoint[] {
  if (!rubricJson) return []
  try {
    const parsed: unknown = JSON.parse(rubricJson)
    if (!Array.isArray(parsed)) return []
    return parsed
      .map((item) => {
        if (typeof item === 'string') {
          return { point: item, score: 1 }
        }
        if (item && typeof item === 'object') {
          const record = item as Record<string, unknown>
          return {
            point: toSafeString(record.point ?? record.description ?? record.content),
            score: Number(record.score ?? 1) || 0,
            criteria: typeof record.criteria === 'string' ? record.criteria : undefined,
          }
        }
        return null
      })
      .filter((item): item is ScoringPoint => item !== null && Boolean(item.point))
  } catch {
    return []
  }
}

/**
 * 安全解析学科核心素养标签数组（支持 JSON 数组字符串、逗号分隔字符串或数组）
 */
export function parseCoreCompetencies(raw?: string | string[] | null): string[] {
  if (!raw) return []
  if (Array.isArray(raw)) {
    return raw.map((item) => String(item).trim()).filter(Boolean)
  }
  const trimmed = raw.trim()
  if (!trimmed) return []
  if (trimmed.startsWith('[')) {
    try {
      const parsed: unknown = JSON.parse(trimmed)
      if (Array.isArray(parsed)) {
        return parsed.map((item) => toSafeString(item).trim()).filter(Boolean)
      }
    } catch {
      // 解析失败时回退逗号拆分
    }
  }
  return trimmed
    .split(/[,，、]/)
    .map((item) => item.trim())
    .filter(Boolean)
}

/**
 * 格式化认知水平（兼容后端 REMEMBER/UNDERSTAND/APPLY/ANALYZE 与旧 A/B/C/D）
 */
export function formatCognitiveLabel(level?: string | null): string {
  if (!level) return '-'
  return COGNITIVE_LEVEL_LABEL_MAP[level] || level
}

/**
 * 将认知水平规范化为后端标准枚举码（兼容旧数据 A/B/C/D）
 */
export function normalizeCognitiveLevel(level?: string | null): string {
  if (!level) return ''
  const legacyMap: Record<string, string> = {
    A: 'REMEMBER',
    B: 'UNDERSTAND',
    C: 'APPLY',
    D: 'ANALYZE',
  }
  return legacyMap[level] || level
}

/**
 * 根据难度系数 P 值（0~1，越小越难）推算标准难度等级
 */
export function inferDifficultyLevelByP(pValue: number): 'EASY' | 'MEDIUM' | 'HARD' {
  if (pValue >= 0.75) return 'EASY'
  if (pValue <= 0.45) return 'HARD'
  return 'MEDIUM'
}

/**
 * 获取题目难度样式类
 */
export function getDifficultyBadgeClass(level?: string | null): string {
  switch (level) {
    case 'EASY':
      return 'bg-emerald-50 text-emerald-700 border-emerald-200/80'
    case 'MEDIUM':
      return 'bg-amber-50 text-amber-700 border-amber-200/80'
    case 'HARD':
      return 'bg-rose-50 text-rose-700 border-rose-200/80'
    default:
      return 'bg-slate-100 text-slate-600 border-slate-200/80'
  }
}

/**
 * 获取认知水平样式类
 */
export function getCognitiveBadgeClass(level?: string | null): string {
  if (level === 'D' || level === 'ANALYZE' || level === 'C' || level === 'APPLY') {
    return 'bg-indigo-50 text-indigo-700 border-indigo-200/80'
  }
  return 'bg-slate-100 text-slate-700 border-slate-200/80'
}
