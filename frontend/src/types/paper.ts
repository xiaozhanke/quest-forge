import type { GradeValue, ReviewStatusValue, SemesterValue, SubjectValue } from '@/enums/modules/common'
import type { PaperSourceTypeValue, PaperTypeValue } from '@/enums/modules/paper'
import type { Question, QuestionBankItem, QuestionGroup } from '@/types/question'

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
  blueprintConfig?: string
  examNotice?: string
  status?: ReviewStatusValue
  fileId?: string
  sourceType: PaperSourceTypeValue
  questionCount?: number
  creator?: string
  createTime: string
  updateTime: string
  sections?: PaperSection[]
  questions?: Question[]
  items?: PaperItemView[]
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
  blueprintConfig?: string
  examNotice?: string
  status?: string
  sourceType?: string
  excludeSourceType?: string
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
  description?: string
  material?: string
  sortOrder: number
}

/**
 * 情境题组子问微调配置（对应 SubItemOverrideDTO）
 */
export interface SubItemOverride {
  score?: number
  hidden?: boolean
  /** 本卷写时复制替换后的新子题 ID（仅替换该槽位，不复制未修改的其他子问） */
  replacementQuestionId?: string
}

/**
 * 试卷编排视图项（对应 PaperItemVO）
 */
export interface PaperItemView {
  id?: string
  paperId?: string
  sectionId?: string | null
  sectionName?: string | null
  itemType: string
  questionId?: string | null
  groupId?: string | null
  displayNo?: string | null
  score?: number | null
  sortOrder?: number | null
  subItemOverrides?: Record<string, SubItemOverride | number> | string | null
  overrideTitle?: string | null
  overrideSharedMaterial?: string | null
  question?: QuestionBankItem | null
  group?: QuestionGroup | null
}

/**
 * 试卷编排总览（对应 GET/PUT /api/papers/{id}/items 返回 PaperCompositionVO）
 */
export interface PaperComposition {
  paperId: string
  title: string
  subject?: SubjectValue
  grade?: GradeValue
  paperType?: PaperTypeValue
  sourceType?: PaperSourceTypeValue
  status?: ReviewStatusValue
  region?: string
  examNotice?: string
  fullScore?: number
  duration?: number
  sections: PaperSection[]
  items: PaperItemView[]
}

/**
 * 试卷大题栏目与编排保存请求载荷（对应 PaperItemsSaveDTO）
 */
export interface PaperSectionSaveEntry {
  id?: string
  name: string
  material?: string
  sortOrder: number
}

export interface PaperItemEntryPayload {
  sectionId?: string
  sectionIndex?: number
  itemType: 'STANDALONE' | 'GROUP'
  questionId?: string
  groupId?: string
  displayNo?: string
  score?: number
  sortOrder: number
  subItemOverrides?: Record<string, SubItemOverride>
  overrideTitle?: string
  overrideSharedMaterial?: string
}

export interface PaperItemPayload {
  title?: string
  region?: string
  examNotice?: string
  fullScore?: number
  duration?: number
  sections?: PaperSectionSaveEntry[]
  items?: PaperItemEntryPayload[]
}

/**
 * 蓝图难度梯度目标比例（对应 BlueprintConfigDTO.DifficultyRatioTarget）
 */
export interface BlueprintDifficultyRatio {
  easy: number
  medium: number
  hard: number
}

/**
 * 试卷蓝图配置（对应 BlueprintConfigDTO）
 */
export interface BlueprintConfig {
  templateName?: string
  paperType?: string
  targetFullScore?: number
  targetDuration?: number
  targetDifficultyRatio?: BlueprintDifficultyRatio
  targetPValueMin?: number
  targetPValueMax?: number
  targetCognitiveRatio?: Record<string, number>
  requiredCompetencies?: string[]
  moduleRatioTargets?: Record<string, number>
}

/**
 * 多维细目表逐题行（对应 SpecificationRowVO）
 */
export interface SpecificationRow {
  itemId?: string
  sectionName?: string
  displayNo?: string
  itemType?: string
  groupTitle?: string | null
  questionId?: string
  questionType?: string
  questionTypeLabel?: string
  score?: number
  difficultyValue?: number | null
  difficultyLevel?: string | null
  difficultyLevelLabel?: string | null
  cognitiveLevel?: string | null
  cognitiveLevelLabel?: string | null
  thinkingLevel?: string | null
  thinkingLevelLabel?: string | null
  contextType?: string | null
  contextTypeLabel?: string | null
  coreCompetencies?: string[]
  knowledgePoints?: string[]
  moduleTypes?: string[]
  stemPreview?: string
}

/**
 * 多维细目表合规告警（对应 SpecificationAlertVO）
 */
export interface SpecificationAlert {
  level?: string
  code?: string
  title?: string
  message: string
}

/**
 * 维度分布统计条目（对应 SpecificationTableVO.DimensionStatVO）
 */
export interface DimensionStatItem {
  code: string
  label: string
  questionCount: number
  score: number
  actualRatio?: number | null
  targetRatio?: number | null
}

/**
 * 大题栏目汇总
 */
export interface SectionSummaryItem {
  sectionId?: string | null
  sectionName: string
  questionCount: number
  totalScore: number
}

/**
 * 多维细目表实时校验结果（对应 GET /api/papers/{id}/specification）
 */
export interface SpecificationTable {
  paperId?: string
  paperTitle?: string
  subject?: SubjectValue
  paperType?: PaperTypeValue
  blueprintConfig?: BlueprintConfig | null
  targetFullScore?: number
  actualTotalScore?: number
  scoreClosedLoop?: boolean
  duration?: number
  totalItemCount?: number
  totalQuestionCount?: number
  estimatedDifficultyP?: number | null
  sectionSummaries?: SectionSummaryItem[]
  difficultyStats?: DimensionStatItem[]
  cognitiveStats?: DimensionStatItem[]
  thinkingStats?: DimensionStatItem[]
  contextStats?: DimensionStatItem[]
  competencyStats?: DimensionStatItem[]
  knowledgePointStats?: DimensionStatItem[]
  rows?: SpecificationRow[]
  alerts?: SpecificationAlert[]
}

/**
 * 试卷交付文档导出类型（PDF 为主，兼容 Word 与细目表 Excel）
 */
export type PaperExportType = 'paper-pdf' | 'answer-pdf' | 'paper' | 'answer' | 'spec-table'

/**
 * 试卷删除结果统计（对应 PaperDeleteResultVO）
 */
export interface PaperDeleteResult {
  deletedPaperCount: number
  deletedQuestionCount: number
  preservedSharedQuestionCount: number
}
