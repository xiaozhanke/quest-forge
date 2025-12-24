import { createEnum } from '@/enums'

/**
 * 认知水平
 */
export const CognitiveLevel = createEnum([
  { key: 'REMEMBER', value: 'A', label: '知道/识记' },
  { key: 'UNDERSTAND', value: 'B', label: '理解' },
  { key: 'APPLY', value: 'C', label: '掌握/应用' },
  { key: 'ANALYZE', value: 'D', label: '综合运用/分析评价' },
] as const)
export type CognitiveLevelValue = (typeof CognitiveLevel.Enum)[keyof typeof CognitiveLevel.Enum]

/**
 * 难度等级
 */
export const DifficultyLevel = createEnum([
  { key: 'EASY', value: 'EASY', label: '容易题' },
  { key: 'MEDIUM', value: 'MEDIUM', label: '中等题' },
  { key: 'HARD', value: 'HARD', label: '较难题' },
] as const)
export type DifficultyLevelValue = (typeof DifficultyLevel.Enum)[keyof typeof DifficultyLevel.Enum]

/**
 * 试题状态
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
] as const)
export type QuestionTypeValue = (typeof QuestionType.Enum)[keyof typeof QuestionType.Enum]

/**
 * 思维层级
 */
export const ThinkingLevel = createEnum([
  { key: 'LEVEL_1', value: 'LEVEL_1', label: '形象思维与操作思维' },
  { key: 'LEVEL_2', value: 'LEVEL_2', label: '逻辑思维与批判性思维' },
  { key: 'LEVEL_3', value: 'LEVEL_3', label: '创造性思维与系统思维' },
] as const)
export type ThinkingLevelValue = (typeof ThinkingLevel.Enum)[keyof typeof ThinkingLevel.Enum]
