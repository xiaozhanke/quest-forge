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
  questionIds?: string[]
  creator?: string
  createTime: string
  updateTime: string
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
  questionIds?: string[]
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

/**
 * 试卷结构 (完整详情)
 */
export interface PaperStructure {
  paper: Paper
  sections: PaperSection[]
  questions: Question[]
}
