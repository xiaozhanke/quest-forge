/**
 * 后端实体主键兼容类型（统一在前端归一化为 string 进行比较与状态索引）
 */
export type EntityId = string | number

/**
 * 参考文件解析模式（对齐 DeepSeek POST /files purpose 参数）
 */
export type PaperChatParsePurpose = 'user_data' | 'rich_layout_recognition' | 'text_recognition'

/**
 * AI 提案变更类型枚举
 */
export type PaperChatProposalType =
  | 'UPDATE_QUESTION'
  | 'UPDATE_GROUP_MATERIAL'
  | 'CREATE_QUESTION'
  | 'REPLACE_FROM_BANK'

/**
 * AI 提案处理状态枚举
 */
export type PaperChatProposalStatus = 'PENDING' | 'APPLIED' | 'DISMISSED'

/**
 * 组卷对话会话视图（对应后端 PaperChatSessionVO）
 */
export interface PaperChatSession {
  id: string
  paperId: string
  title: string
  model: string
  thinkingEnabled: boolean
  webSearchEnabled: boolean
  createTime?: string
  updateTime?: string
}

/**
 * 创建会话请求载荷（对应后端 CreatePaperChatSessionDTO）
 */
export interface CreatePaperChatSessionPayload {
  title?: string
  thinkingEnabled?: boolean
  webSearchEnabled?: boolean
}

/**
 * 教师当前聚焦的题位上下文（对应后端 PaperChatFocusContextDTO）
 */
export interface PaperChatFocusContext {
  paperItemId?: string
  subQuestionId?: string
  groupId?: string
  questionId?: string
  sectionId?: string
  displayNo?: string
  label?: string
  /** 仅前端展示辅助字段（发送请求时自动剥离，不透传给后端 DTO） */
  sectionName?: string
  itemType?: 'STANDALONE' | 'GROUP'
  title?: string
}

/**
 * 参考文件附件元数据（对应后端 PaperChatAttachmentVO）
 */
export interface PaperChatAttachment {
  id: string
  paperId?: string
  originalFilename: string
  contentType: string
  fileSize: number
  parsePurpose: string
  deepseekFileId?: string
  createTime?: string
}

/**
 * 联网检索引用来源（对应后端 PaperChatCitationVO）
 */
export interface PaperChatCitation {
  title?: string
  url: string
  snippet?: string
  source?: string
}

/**
 * 工具调用执行步骤（对应后端 PaperChatToolStepVO / SSE tool_status 事件）
 */
export interface PaperChatToolStep {
  callId?: string
  tool: string
  label: string
  status: string
  summary?: string
}

/**
 * Token 与前缀缓存命中统计（对应后端 PaperChatUsageVO / SSE usage 事件）
 */
export interface PaperChatUsage {
  promptTokens?: number
  cacheHitTokens?: number
  cacheMissTokens?: number
  completionTokens?: number
  reasoningTokens?: number
  totalTokens?: number
}

/**
 * 选项结构兼容类型（AI 提案可能返回 JSON 字符串、对象数组或键值映射）
 */
export type ProposalOptionsValue =
  | string
  | Array<{ key?: string; content: string } | string>
  | Record<string, string>

/**
 * 采分点结构兼容类型
 */
export type ProposalRubricValue =
  | string
  | Array<{ point: string; score?: number; criteria?: string } | string>

/**
 * 提案载荷：精修本题（UPDATE_QUESTION）
 */
export interface UpdateQuestionProposalPayload {
  targetPaperItemId?: EntityId
  targetSubQuestionId?: EntityId
  displayNo?: string | null
  questionType?: string | null
  summary?: string
  stem?: string
  options?: ProposalOptionsValue | null
  optionsJson?: string | null
  answer?: string | null
  analysis?: string | null
  scoringRubric?: ProposalRubricValue | null
  localMaterial?: string | null
  difficultyLevel?: string | null
  difficultyValue?: number | null
  cognitiveLevel?: string | null
  thinkingLevel?: string | null
  contextType?: string | null
  knowledgePointIds?: EntityId[] | null
  knowledgePointNames?: string[] | null
  coreCompetencies?: string[] | string | null
  recommendedScore?: number | null
  originalSnapshot?: {
    stem?: string | null
    options?: string | null
    answer?: string | null
    analysis?: string | null
    scoringRubric?: string | null
  } | null
}

/**
 * 提案载荷：改写题组情境材料（UPDATE_GROUP_MATERIAL）
 */
export interface UpdateGroupMaterialProposalPayload {
  targetPaperItemId?: EntityId
  summary?: string
  overrideTitle?: string | null
  overrideSharedMaterial?: string | null
  originalTitle?: string | null
  originalSharedMaterial?: string | null
}

/**
 * 提案载荷：新增试题（CREATE_QUESTION）
 */
export interface CreateQuestionProposalPayload {
  targetSectionId?: EntityId
  insertAfterDisplayNo?: string | null
  score?: number | null
  summary?: string
  questionType?: string
  stem?: string
  options?: ProposalOptionsValue | null
  answer?: string | null
  analysis?: string | null
  scoringRubric?: ProposalRubricValue | null
  localMaterial?: string | null
  difficultyLevel?: string | null
  difficultyValue?: number | null
  cognitiveLevel?: string | null
  thinkingLevel?: string | null
  contextType?: string | null
  knowledgePointIds?: EntityId[] | null
  knowledgePointNames?: string[] | null
  coreCompetencies?: string[] | string | null
}

/**
 * 题库换题候选预览结构（与后端 #6 对齐）
 */
export interface ReplaceBankCandidatePreview {
  title?: string | null
  stemPreview?: string | null
  sharedMaterialPreview?: string | null
  questionType?: string | null
  difficultyLevel?: string | null
  cognitiveLevel?: string | null
  contextType?: string | null
  knowledgePointNames?: string[] | null
  subQuestionCount?: number | null
}

/**
 * 提案载荷：从题库换题（REPLACE_FROM_BANK）
 */
export interface ReplaceFromBankProposalPayload {
  targetPaperItemId?: EntityId
  targetSubQuestionId?: EntityId
  candidateQuestionId?: EntityId
  candidateGroupId?: EntityId
  reason?: string
  candidateTitle?: string
  candidatePreview?: string | ReplaceBankCandidatePreview | null
}

/**
 * AI 变更提案卡片数据（对应后端 PaperChatProposalVO / SSE proposal 事件）
 */
export interface PaperChatProposal {
  proposalId: string
  type: PaperChatProposalType
  status: PaperChatProposalStatus
  summary: string
  baseHash?: string | null
  appliedQuestionId?: string | null
  appliedPaperItemId?: string | null
  payload: Record<string, unknown>
}

/**
 * 更新提案状态请求载荷（对应后端 UpdateProposalStatusDTO）
 */
export interface UpdateProposalStatusPayload {
  status: 'APPLIED' | 'DISMISSED'
  appliedQuestionId?: string
  appliedPaperItemId?: string
}

/**
 * 单条对话消息视图（对应后端 PaperChatMessageVO）
 */
export interface PaperChatMessage {
  id: string
  sessionId?: string
  seqNo?: number
  role: 'user' | 'assistant' | 'tool'
  content: string
  reasoningContent?: string
  toolSteps?: PaperChatToolStep[]
  citations?: PaperChatCitation[]
  proposals?: PaperChatProposal[]
  attachments?: PaperChatAttachment[]
  attachmentIds?: string[]
  focusContext?: PaperChatFocusContext | null
  usage?: PaperChatUsage | null
  createTime?: string
  /** 仅前端流式渲染态标记 */
  streaming?: boolean
  /** 仅前端异常展示标记 */
  errorMessage?: string
}

/**
 * 发送消息请求载荷（对应后端 PaperChatSendDTO）
 */
export interface PaperChatSendPayload {
  content: string
  thinkingEnabled?: boolean
  webSearchEnabled?: boolean
  attachmentIds?: string[]
  focusContext?: PaperChatFocusContext | null
}

/**
 * 前端用于 Diff 预览的当前目标题/题组快照信息
 */
export interface ProposalTargetSnapshot {
  displayLabel: string
  itemType: 'STANDALONE' | 'GROUP'
  stem?: string
  options?: string | null
  answer?: string | null
  analysis?: string | null
  scoringRubric?: string | null
  localMaterial?: string | null
  difficultyLevel?: string | null
  cognitiveLevel?: string | null
  knowledgePointNames?: string[]
  coreCompetencies?: string[]
  groupTitle?: string
  sharedMaterial?: string
  sectionName?: string
  /** 当前目标的本地内容摘要指纹（用于防脏写二次比对） */
  contentHash?: string
}

/**
 * 前端点击「应用到本卷」时抛出的事件载荷
 */
export interface ApplyProposalEventPayload {
  sessionId: string
  messageId: string
  proposal: PaperChatProposal
}

// ================= SSE 事件联合类型 =================

export interface SseMessageStartData {
  userMessageId?: EntityId
  assistantMessageId?: EntityId
}

export interface SseDeltaData {
  delta: string
}

export interface SseToolStatusData {
  callId?: string
  tool: string
  label?: string
  status: string
  summary?: string
}

export interface SseCitationsData {
  items: PaperChatCitation[]
}

export interface SseTitleUpdatedData {
  title: string
}

export interface SseErrorData {
  code?: number | string
  message: string
}

export interface SseDoneData {
  assistantMessageId?: EntityId
}

export type PaperChatSseEvent =
  | { event: 'message_start'; data: SseMessageStartData }
  | { event: 'thinking_delta'; data: SseDeltaData }
  | { event: 'tool_status'; data: SseToolStatusData }
  | { event: 'content_delta'; data: SseDeltaData }
  | { event: 'citations'; data: SseCitationsData }
  | { event: 'proposal'; data: PaperChatProposal }
  | { event: 'title_updated'; data: SseTitleUpdatedData }
  | { event: 'usage'; data: PaperChatUsage }
  | { event: 'error'; data: SseErrorData }
  | { event: 'done'; data: SseDoneData }
