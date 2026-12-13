/**
 * 试题选项结构
 */
export interface QuestionOption {
  key?: string
  content: string
}

/**
 * 分步采分点结构（评分标准）
 */
export interface ScoringPoint {
  point: string
  score: number
  criteria?: string
}

/**
 * 旧版试题接口（保留兼容）
 */
export interface Question {
  id: string
  subject: string
  grade: string
  questionType: string
  difficultyValue?: string | number
  difficultyLevel?: string
  cognitiveLevel?: string
  thinkingLevel?: string
  status: string
  stem: string
  options?: string
  answer?: string
  scoringRubric?: string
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

/**
 * 新版题库母题视图（对应后端 QuestionBankItemVO）
 */
export interface QuestionBankItem {
  id: string
  /** 在当前试卷题组中替换的原槽位子题 ID（仅按卷单题替换时存在） */
  originalSubQuestionId?: string | null
  /** 所属情境题组 ID */
  groupId?: string | null
  /** 所属情境题组标题 */
  groupTitle?: string | null
  /** 所属情境题组共享材料 */
  sharedMaterial?: string | null
  /** 题组内子问序号 */
  subOrder?: number | null
  /** 局部补充材料 */
  localMaterial?: string | null
  subject: string
  grade?: string
  questionType: string
  stem: string
  /** 选项 JSON 字符串 */
  options?: string | null
  answer?: string | null
  /** 分步采分点评分标准 JSON 字符串 */
  scoringRubric?: string | null
  analysis?: string | null
  /** 预估难度系数 P 值（0~1） */
  difficultyValue?: number | string | null
  difficultyLevel?: string | null
  cognitiveLevel?: string | null
  thinkingLevel?: string | null
  contextType?: string | null
  /** 学科核心素养标签 JSON 字符串 */
  coreCompetencies?: string | null
  /** 建议分值 */
  recommendedScore?: number | null
  sourceYear?: string | null
  sourceRegion?: string | null
  sourcePaperType?: string | null
  status: string
  aiAnnotated?: boolean
  reviewedBy?: string | null
  reviewedTime?: string | null
  knowledgePointIds?: Array<string | number>
  knowledgePointNames?: string[]
  createTime?: string
  updateTime?: string
}

/**
 * 情境题组视图（对应后端 QuestionGroupVO）
 */
export interface QuestionGroup {
  id: string
  subject: string
  grade?: string | null
  /** 情境主题名称 */
  title: string
  /** 共享背景材料 */
  sharedMaterial: string
  contextType?: string | null
  sourceYear?: string | null
  sourceRegion?: string | null
  sourcePaperType?: string | null
  status: string
  reviewedBy?: string | null
  reviewedTime?: string | null
  /** 递进子题列表 */
  subQuestions: QuestionBankItem[]
  createTime?: string
  updateTime?: string
}

/**
 * 知识点树节点（对应后端 KnowledgePointTreeVO）
 */
export interface KnowledgePointNode {
  id: string
  name: string
  parentId?: string | null
  subject: string
  cognitiveLevel?: string | null
  description?: string | null
  level?: number
  sortOrder?: number
  moduleType?: string | null
  curriculumStandard?: string | null
  children?: KnowledgePointNode[]
}

/**
 * 学科核心素养字典项（对应后端 CoreCompetencyVO）
 */
export interface CoreCompetency {
  id: string
  subject: string
  code: string
  name: string
  description?: string | null
  sortOrder?: number
}

/**
 * 题库表单（兼容创建/更新）
 */
export interface QuestionForm {
  id?: string
  subject: string
  grade: string
  questionType: string
  difficultyValue?: string | number
  difficultyLevel?: string
  cognitiveLevel?: string
  thinkingLevel?: string
  contextType?: string
  source?: string
  stem: string
  options?: string
  answer?: string
  scoringRubric?: string
  analysis?: string
}

/**
 * 题库多维查询参数（对齐后端 QuestionQueryDTO）
 */
export interface QuestionQuery {
  subject?: string
  grade?: string
  questionType?: string
  difficultyLevel?: string
  cognitiveLevel?: string
  thinkingLevel?: string
  contextType?: string
  status?: string
  sourceYear?: string
  sourceRegion?: string
  knowledgePointId?: string
  standaloneOnly?: boolean
  paperYear?: string
  paperRegion?: string
  paperType?: string
  /** 新版通用关键词查询参数（匹配题干、解析与题组共享材料） */
  keyword?: string
  /** 兼容旧版后端题干模糊检索参数 */
  stem?: string
}

/**
 * 三审三校状态更新请求载荷
 */
export interface ReviewStatusUpdatePayload {
  status: string
}

/**
 * 新版题库母题创建/更新请求载荷（对齐后端 QuestionSaveDTO）
 */
export interface QuestionSavePayload {
  groupId?: string | number | null
  subOrder?: number | null
  localMaterial?: string | null
  subject?: string | null
  grade?: string | null
  questionType: string
  stem: string
  options?: string | null
  answer?: string | null
  scoringRubric?: string | null
  analysis?: string | null
  difficultyValue?: number | null
  difficultyLevel?: string | null
  cognitiveLevel?: string | null
  thinkingLevel?: string | null
  contextType?: string | null
  coreCompetencies?: string | null
  recommendedScore?: number | null
  sourceYear?: string | null
  sourceRegion?: string | null
  sourcePaperType?: string | null
  status?: string | null
  knowledgePointIds?: Array<string | number>
}

/**
 * 情境大题保存请求载荷（对齐后端 QuestionGroupSaveDTO；不传 subQuestions 时仅更新大题本身）
 */
export interface QuestionGroupSavePayload {
  subject: string
  grade?: string | null
  title: string
  sharedMaterial: string
  contextType?: string | null
  sourceYear?: string | null
  sourceRegion?: string | null
  sourcePaperType?: string | null
  status?: string | null
  subQuestions?: QuestionSavePayload[]
}

/**
 * 试题或大题跨试卷引用统计（对应后端 QuestionUsageVO）
 */
export interface QuestionUsage {
  otherPaperCount: number
  referencedByUploadPaper: boolean
}

/**
 * 情境大题写时复制克隆保存请求（对应后端 QuestionGroupCloneDTO）
 */
export interface QuestionGroupClonePayload {
  title?: string
  sharedMaterial?: string
  editedQuestionId?: string
  editedQuestion?: QuestionSavePayload
}

/**
 * 情境大题克隆结果（对应后端 QuestionGroupCloneVO）
 */
export interface QuestionGroupCloneResult {
  group: QuestionGroup
  subQuestionIdMap: Record<string, string>
}

/**
 * 试题在线编辑保存成功后回传的更新载荷（支持原地更新与另存为新题/新大题替换）
 */
export interface QuestionEditSaveResult {
  question: QuestionBankItem
  /** 保存策略：in-place（原地勘误） | clone（另存为新题/新大题并替换本卷） */
  strategy?: 'in-place' | 'clone'
  /** 若策略为 clone，记录被替换的原单题 ID */
  replacedQuestionId?: string
  /** 若策略为 clone 且涉及情境大题，返回原大题 ID 与克隆结果（含子问 ID 映射） */
  clonedGroup?: {
    sourceGroupId: string
    group: QuestionGroup
    subQuestionIdMap: Record<string, string>
  } | null
  /** 若策略为 clone 且用户同时解锁修改了大题标题/开篇材料，仅在本卷覆写，不复制整组其余小题 */
  localGroupPatch?: {
    groupId: string
    groupTitle?: string
    sharedMaterial?: string
  } | null
  groupPatch?: {
    groupId: string
    groupTitle: string
    sharedMaterial: string
  } | null
}
