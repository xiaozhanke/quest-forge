import type { SubjectValue, GradeValue, SemesterValue } from '@/enums/modules/common'
import type { PaperSourceTypeValue, PaperTypeValue } from '@/enums/modules/paper'
import type { Question } from '@/types/question'

/**
 * 试卷
 */
export interface Paper {
  id: string
  title: string
  description?: string
  subject?: SubjectValue
  grade?: GradeValue
  year?: string
  semester?: SemesterValue
  region?: string
  fullScore?: number
  duration?: number
  paperType?: PaperTypeValue
  fileId?: string
  sourceType: PaperSourceTypeValue
  questionCount?: number
  creator?: string
  createTime: string
  updateTime: string
  sections?: PaperSection[]
  questions?: Question[]
}

/**
 * 试卷表单
 */
export interface PaperForm {
  id?: string
  title: string
  description?: string
  subject?: string
  grade?: string
  year?: string
  semester?: string
  region?: string
  fullScore?: number
  duration?: number
  paperType?: string
  sourceType?: string
  questionCount?: number
}

/**
 * 试卷章节/大题
 */
export interface PaperSection {
  id: string
  paperId: string
  parentId?: string
  name?: string
  material?: string
  sortOrder: number
}
