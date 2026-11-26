import { createEnum } from '@/enums'

/**
 * 年级
 */
export const Grade = createEnum([
  { key: 'GRADE_10', value: 'GRADE_10', label: '高一' },
  { key: 'GRADE_11', value: 'GRADE_11', label: '高二' },
  { key: 'GRADE_12', value: 'GRADE_12', label: '高三' },
] as const)
export type GradeValue = (typeof Grade.Enum)[keyof typeof Grade.Enum]

/**
 * 学科
 */
export const Subject = createEnum([
  { key: 'CHINESE', value: 'CHINESE', label: '语文' },
  { key: 'MATH', value: 'MATH', label: '数学' },
  { key: 'ENGLISH', value: 'ENGLISH', label: '英语' },
  { key: 'PHYSICS', value: 'PHYSICS', label: '物理' },
  { key: 'CHEMISTRY', value: 'CHEMISTRY', label: '化学' },
  { key: 'BIOLOGY', value: 'BIOLOGY', label: '生物' },
  { key: 'HISTORY', value: 'HISTORY', label: '历史' },
  { key: 'GEOGRAPHY', value: 'GEOGRAPHY', label: '地理' },
  { key: 'POLITICS', value: 'POLITICS', label: '政治' },
  { key: 'SCIENCE', value: 'SCIENCE', label: '科学' },
  { key: 'IT', value: 'IT', label: '信息技术' },
] as const)
export type SubjectValue = (typeof Subject.Enum)[keyof typeof Subject.Enum]

/**
 * 学期
 */
export const Semester = createEnum([
  { key: 'FIRST', value: 'FIRST', label: '第一学期' },
  { key: 'SECOND', value: 'SECOND', label: '第二学期' },
] as const)
export type SemesterValue = (typeof Semester.Enum)[keyof typeof Semester.Enum]

/**
 * 课程模块类型
 */
export const ModuleType = createEnum([
  { key: 'COMPULSORY', value: 'COMPULSORY', label: '必修课程' },
  { key: 'ELECTIVE_COMPULSORY', value: 'ELECTIVE_COMPULSORY', label: '选择性必修课程' },
] as const)
export type ModuleTypeValue = (typeof ModuleType.Enum)[keyof typeof ModuleType.Enum]

/**
 * 试题与试卷“三审三校”审核状态
 */
export const ReviewStatus = createEnum([
  { key: 'DRAFT', value: 'DRAFT', label: '草稿', color: 'info' },
  { key: 'PENDING_REVIEW', value: 'PENDING_REVIEW', label: '待审核', color: 'warning' },
  { key: 'APPROVED', value: 'APPROVED', label: '已审核', color: 'success' },
  { key: 'PUBLISHED', value: 'PUBLISHED', label: '已发布', color: 'primary' },
] as const)
export type ReviewStatusValue = (typeof ReviewStatus.Enum)[keyof typeof ReviewStatus.Enum]
