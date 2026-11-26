import { createEnum } from '@/enums'

export { ReviewStatus, type ReviewStatusValue } from './common'

/**
 * 试卷来源类型
 */
export const PaperSourceType = createEnum([
  { key: 'UPLOAD', value: 'UPLOAD', label: '上传原卷' },
  { key: 'GENERATED', value: 'GENERATED', label: '智能组卷' },
  { key: 'COMPOSED', value: 'COMPOSED', label: '细目表组卷' },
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

/**
 * 考试规格（对标上海普通高中学业水平考试标准）
 */
export const ExamSpec = createEnum([
  { key: 'QUALIFYING_EXAM', value: 'QUALIFYING_EXAM', label: '合格性考试', color: 'success' },
  { key: 'GRADING_EXAM', value: 'GRADING_EXAM', label: '等级性考试', color: 'primary' },
  { key: 'CUSTOM', value: 'CUSTOM', label: '自定义考试', color: 'info' },
] as const)
export type ExamSpecValue = (typeof ExamSpec.Enum)[keyof typeof ExamSpec.Enum]

/**
 * 试卷编排项类型
 */
export const PaperItemType = createEnum([
  { key: 'STANDALONE', value: 'STANDALONE', label: '独立题' },
  { key: 'GROUP', value: 'GROUP', label: '情境题组' },
] as const)
export type PaperItemTypeValue = (typeof PaperItemType.Enum)[keyof typeof PaperItemType.Enum]

/**
 * 试卷导入任务状态
 */
export const ImportJobStatus = createEnum([
  { key: 'PENDING', value: 'PENDING', label: '排队中', color: 'info' },
  { key: 'PARSING_MD', value: 'PARSING_MD', label: '文档转换中', color: 'warning' },
  { key: 'MD_REVIEW', value: 'MD_REVIEW', label: '待工坊校对', color: 'primary' },
  { key: 'AI_STRUCTURING', value: 'AI_STRUCTURING', label: 'AI结构化标注中', color: 'warning' },
  { key: 'COMPLETED', value: 'COMPLETED', label: '已完成', color: 'success' },
  { key: 'FAILED', value: 'FAILED', label: '失败', color: 'danger' },
] as const)
export type ImportJobStatusValue = (typeof ImportJobStatus.Enum)[keyof typeof ImportJobStatus.Enum]
