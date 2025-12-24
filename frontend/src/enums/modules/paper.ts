import { createEnum } from '@/enums'

/**
 * 试卷来源类型
 */
export const PaperSourceType = createEnum([
  { key: 'UPLOAD', value: 'UPLOAD', label: '上传原卷' },
  { key: 'GENERATED', value: 'GENERATED', label: '智能组卷' },
] as const)
export type PaperSourceTypeValue = (typeof PaperSourceType.Enum)[keyof typeof PaperSourceType.Enum]

/**
 * 试卷类型
 */
export const PaperType = createEnum([
  { key: 'REAL', value: 'REAL', label: '真题' },
  { key: 'MOCK', value: 'MOCK', label: '模拟考试' },
  { key: 'MOCK_1', value: 'MOCK_1', label: '一模考试' },
  { key: 'MOCK_2', value: 'MOCK_2', label: '二模考试' },
  { key: 'MOCK_3', value: 'MOCK_3', label: '三模考试' },
  { key: 'JOINT', value: 'JOINT', label: '联考' },
  { key: 'FINAL', value: 'FINAL', label: '期末' },
  { key: 'MIDTERM', value: 'MIDTERM', label: '期中' },
  { key: 'MONTHLY', value: 'MONTHLY', label: '月考' },
  { key: 'UNIT', value: 'UNIT', label: '单元测试' },
  { key: 'SYNC', value: 'SYNC', label: '同步' },
  { key: 'ACADEMIC', value: 'ACADEMIC', label: '学业考试' },
  { key: 'START', value: 'START', label: '开学考' },
] as const)
export type PaperTypeValue = (typeof PaperType.Enum)[keyof typeof PaperType.Enum]
