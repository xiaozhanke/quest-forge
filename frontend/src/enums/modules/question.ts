import { createEnum } from '@/enums'

export { ReviewStatus, type ReviewStatusValue } from './common'

/**
 * 认知水平（与后端 CognitiveLevel 枚举名对齐，同时提供 A/B/C/D 水平中文标识）
 */
export const CognitiveLevel = createEnum([
  { key: 'REMEMBER', value: 'REMEMBER', label: 'A 水平 · 知道/识记' },
  { key: 'UNDERSTAND', value: 'UNDERSTAND', label: 'B 水平 · 理解' },
  { key: 'APPLY', value: 'APPLY', label: 'C 水平 · 掌握/应用' },
  { key: 'ANALYZE', value: 'ANALYZE', label: 'D 水平 · 综合运用' },
] as const)
export type CognitiveLevelValue = (typeof CognitiveLevel.Enum)[keyof typeof CognitiveLevel.Enum]

/**
 * 认知水平兼容映射（兼顾旧数据中的 A/B/C/D 编码）
 */
export const COGNITIVE_LEVEL_LABEL_MAP: Record<string, string> = {
  REMEMBER: 'A 水平 · 知道/识记',
  UNDERSTAND: 'B 水平 · 理解',
  APPLY: 'C 水平 · 掌握/应用',
  ANALYZE: 'D 水平 · 综合运用',
  A: 'A 水平 · 知道/识记',
  B: 'B 水平 · 理解',
  C: 'C 水平 · 掌握/应用',
  D: 'D 水平 · 综合运用',
}

/**
 * 难度等级
 */
export const DifficultyLevel = createEnum([
  { key: 'EASY', value: 'EASY', label: '容易题', color: 'success' },
  { key: 'MEDIUM', value: 'MEDIUM', label: '中等题', color: 'warning' },
  { key: 'HARD', value: 'HARD', label: '较难题', color: 'danger' },
] as const)
export type DifficultyLevelValue = (typeof DifficultyLevel.Enum)[keyof typeof DifficultyLevel.Enum]

/**
 * 旧版试题状态（保留兼容）
 */
export const QuestionStatus = createEnum([
  { key: 'PROCESSING', value: 'PROCESSING', label: '处理中' },
  { key: 'PENDING_REVIEW', value: 'PENDING_REVIEW', label: '待校对' },
  { key: 'PUBLISHED', value: 'PUBLISHED', label: '已入库' },
] as const)
export type QuestionStatusValue = (typeof QuestionStatus.Enum)[keyof typeof QuestionStatus.Enum]

/**
 * 试题类型
 */
export const QuestionType = createEnum([
  { key: 'SINGLE_CHOICE', value: 'SINGLE_CHOICE', label: '单选题' },
  { key: 'MULTIPLE_CHOICE', value: 'MULTIPLE_CHOICE', label: '多选题' },
  { key: 'TRUE_FALSE', value: 'TRUE_FALSE', label: '判断题' },
  { key: 'FILL_IN_THE_BLANK', value: 'FILL_IN_THE_BLANK', label: '填空题' },
  { key: 'NUMBER_SELECTION', value: 'NUMBER_SELECTION', label: '编号选填' },
  { key: 'ESSAY', value: 'ESSAY', label: '问答题' },
  { key: 'COMPOSITE', value: 'COMPOSITE', label: '复合题' },
] as const)
export type QuestionTypeValue = (typeof QuestionType.Enum)[keyof typeof QuestionType.Enum]

/**
 * 思维层级
 */
export const ThinkingLevel = createEnum([
  { key: 'LEVEL_1', value: 'LEVEL_1', label: '低阶 · 形象与操作思维' },
  { key: 'LEVEL_2', value: 'LEVEL_2', label: '中阶 · 逻辑与批判思维' },
  { key: 'LEVEL_3', value: 'LEVEL_3', label: '高阶 · 创造与系统思维' },
] as const)
export type ThinkingLevelValue = (typeof ThinkingLevel.Enum)[keyof typeof ThinkingLevel.Enum]

/**
 * 试题背景情境类型
 */
export const ContextType = createEnum([
  { key: 'PURE_DISCIPLINE', value: 'PURE_DISCIPLINE', label: '纯学科情境', color: 'info' },
  { key: 'PERSONAL_LIFE', value: 'PERSONAL_LIFE', label: '个人生活情境', color: 'success' },
  { key: 'SOCIAL_PRODUCTION', value: 'SOCIAL_PRODUCTION', label: '社会生产情境', color: 'warning' },
  { key: 'ACADEMIC_FRONTIER', value: 'ACADEMIC_FRONTIER', label: '学术科研前沿情境', color: 'primary' },
] as const)
export type ContextTypeValue = (typeof ContextType.Enum)[keyof typeof ContextType.Enum]
