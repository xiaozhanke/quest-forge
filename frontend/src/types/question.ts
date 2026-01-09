export interface Question {
  id: string
  subject: string
  grade: string
  questionType: string
  difficultyValue?: string
  difficultyLevel?: string
  cognitiveLevel?: string
  thinkingLevel?: string
  status: string
  stem: string
  options?: string
  answer?: string
  analysis?: string
  ocrRawText?: string
  questionNo?: string
  score?: number
  sectionId?: string
  paperId?: string
  paperTitle?: string
  paperYear?: string
  paperRegion?: string
  paperType?: string
  createTime?: string
  updateTime?: string
}

export interface QuestionForm {
  id?: string
  subject: string
  grade: string
  questionType: string
  difficultyValue?: string
  difficultyLevel?: string
  cognitiveLevel?: string
  thinkingLevel?: string
  source?: string
  stem: string
  options?: string
  answer?: string
  analysis?: string
}

export interface QuestionQuery {
  subject?: string
  grade?: string
  questionType?: string
  difficultyLevel?: string
  cognitiveLevel?: string
  thinkingLevel?: string
  paperYear?: string
  paperRegion?: string
  paperType?: string
  keyword?: string
}
