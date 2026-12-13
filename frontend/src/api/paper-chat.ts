import request from '@/utils/request'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from '@/types/error'
import type { RestErrorResponse } from '@/types/api'
import type {
  CreatePaperChatSessionPayload,
  EntityId,
  PaperChatAttachment,
  PaperChatCitation,
  PaperChatFocusContext,
  PaperChatMessage,
  PaperChatParsePurpose,
  PaperChatProposal,
  PaperChatProposalStatus,
  PaperChatProposalType,
  PaperChatSendPayload,
  PaperChatSession,
  PaperChatSseEvent,
  PaperChatToolStep,
  PaperChatUsage,
  UpdateProposalStatusPayload,
} from '@/types/paper-chat'

/**
 * 统一将后端返回的 string | number 主键转为字符串，避免大整数或混合类型比对失效
 */
export function normalizeEntityId(id?: EntityId | null): string {
  if (id === undefined || id === null) return ''
  return String(id)
}

/**
 * 与后端 PaperContextSnapshotBuilder 严格一致的文本归一化函数
 */
function normalizeHashField(value?: string | null): string {
  return (value ?? '').trim().replace(/\r\n/g, '\n')
}

/**
 * 纯 JS SHA-256 兜底实现（确保非 HTTPS 环境下也能与后端 baseHash 精确对齐）
 */
function sha256FallbackHex(input: string): string {
  const bytes = new TextEncoder().encode(input)
  const k = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
  ]
  const h = [
    0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
  ]

  const bitLen = bytes.length * 8
  const paddedLen = Math.ceil((bytes.length + 9) / 64) * 64
  const padded = new Uint8Array(paddedLen)
  padded.set(bytes)
  padded[bytes.length] = 0x80
  const view = new DataView(padded.buffer)
  view.setUint32(paddedLen - 8, Math.floor(bitLen / 0x100000000), false)
  view.setUint32(paddedLen - 4, bitLen >>> 0, false)

  const w = new Uint32Array(64)
  const rotr = (n: number, x: number) => (x >>> n) | (x << (32 - n))

  for (let offset = 0; offset < paddedLen; offset += 64) {
    for (let i = 0; i < 16; i++) {
      w[i] = view.getUint32(offset + i * 4, false)
    }
    for (let i = 16; i < 64; i++) {
      const s0 = rotr(7, w[i - 15]!) ^ rotr(18, w[i - 15]!) ^ (w[i - 15]! >>> 3)
      const s1 = rotr(17, w[i - 2]!) ^ rotr(19, w[i - 2]!) ^ (w[i - 2]! >>> 10)
      w[i] = (w[i - 16]! + s0 + w[i - 7]! + s1) >>> 0
    }

    let [a, b, c, d, e, f, g, hh] = h as [
      number,
      number,
      number,
      number,
      number,
      number,
      number,
      number,
    ]
    for (let i = 0; i < 64; i++) {
      const S1 = rotr(6, e) ^ rotr(11, e) ^ rotr(25, e)
      const ch = (e & f) ^ (~e & g)
      const temp1 = (hh + S1 + ch + k[i]! + w[i]!) >>> 0
      const S0 = rotr(2, a) ^ rotr(13, a) ^ rotr(22, a)
      const maj = (a & b) ^ (a & c) ^ (b & c)
      const temp2 = (S0 + maj) >>> 0

      hh = g
      g = f
      f = e
      e = (d + temp1) >>> 0
      d = c
      c = b
      b = a
      a = (temp1 + temp2) >>> 0
    }
    h[0] = (h[0]! + a) >>> 0
    h[1] = (h[1]! + b) >>> 0
    h[2] = (h[2]! + c) >>> 0
    h[3] = (h[3]! + d) >>> 0
    h[4] = (h[4]! + e) >>> 0
    h[5] = (h[5]! + f) >>> 0
    h[6] = (h[6]! + g) >>> 0
    h[7] = (h[7]! + hh) >>> 0
  }

  return h.map((v) => v.toString(16).padStart(8, '0')).join('')
}

/**
 * 计算 SHA-256 十六进制小写前 16 位（优先 WebCrypto，不可用时自动降级纯 JS）
 */
async function sha256ShortHex(raw: string): Promise<string> {
  if (typeof crypto !== 'undefined' && crypto.subtle) {
    try {
      const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(raw))
      const bytes = Array.from(new Uint8Array(digest))
      return bytes
        .map((b) => b.toString(16).padStart(2, '0'))
        .join('')
        .slice(0, 16)
    } catch {
      // 降级纯 JS 计算
    }
  }
  return sha256FallbackHex(raw).slice(0, 16)
}

/**
 * 计算单题内容防脏写哈希（与后端 baseHash 100% 一致）
 */
export function computeQuestionBaseHash(fields: {
  stem?: string | null
  options?: string | null
  answer?: string | null
  analysis?: string | null
  scoringRubric?: string | null
}): Promise<string> {
  const canonical = [
    normalizeHashField(fields.stem),
    normalizeHashField(fields.options),
    normalizeHashField(fields.answer),
    normalizeHashField(fields.analysis),
    normalizeHashField(fields.scoringRubric),
  ].join('\n|\n')
  return sha256ShortHex(canonical)
}

/**
 * 计算题组开篇材料防脏写哈希（与后端 baseHash 100% 一致）
 */
export function computeGroupMaterialBaseHash(fields: {
  title?: string | null
  sharedMaterial?: string | null
}): Promise<string> {
  const canonical = [normalizeHashField(fields.title), normalizeHashField(fields.sharedMaterial)].join(
    '\n|\n',
  )
  return sha256ShortHex(canonical)
}

/**
 * 从 document.cookie 中读取并解码指定名称的 Cookie 值
 */
function readCookie(name: string): string | null {
  if (typeof document === 'undefined' || !document.cookie) {
    return null
  }
  const prefix = `${name}=`
  for (const rawEntry of document.cookie.split(';')) {
    const entry = rawEntry.trim()
    if (entry.startsWith(prefix)) {
      return decodeURIComponent(entry.slice(prefix.length))
    }
  }
  return null
}

/**
 * 获取 API 基础路径（去除末尾斜杠）
 */
function getApiRoot(): string {
  const configured = (import.meta.env.VITE_API_ROOT as string | undefined) || '/api'
  return configured.replace(/\/$/, '')
}

/**
 * 安全读取对象字段为数字
 */
function toOptionalNumber(val: unknown): number | undefined {
  if (typeof val === 'number' && Number.isFinite(val)) return val
  if (typeof val === 'string' && val.trim() !== '') {
    const parsed = Number(val)
    if (Number.isFinite(parsed)) return parsed
  }
  return undefined
}

/**
 * 归一化后端返回的 Token 统计（兼容 camelCase 与 DeepSeek 原始 snake_case 字段名）
 */
export function normalizeChatUsage(raw: unknown): PaperChatUsage | null {
  if (!raw || typeof raw !== 'object') return null
  const r = raw as Record<string, unknown>
  const promptTokens = toOptionalNumber(r.promptTokens ?? r.prompt_tokens)
  const cacheHitTokens = toOptionalNumber(r.cacheHitTokens ?? r.prompt_cache_hit_tokens)
  const cacheMissTokens = toOptionalNumber(r.cacheMissTokens ?? r.prompt_cache_miss_tokens)
  const completionTokens = toOptionalNumber(r.completionTokens ?? r.completion_tokens)
  const reasoningTokens = toOptionalNumber(r.reasoningTokens ?? r.reasoning_tokens)
  const totalTokens = toOptionalNumber(r.totalTokens ?? r.total_tokens)
  if (
    promptTokens === undefined &&
    cacheHitTokens === undefined &&
    cacheMissTokens === undefined &&
    completionTokens === undefined &&
    reasoningTokens === undefined &&
    totalTokens === undefined
  ) {
    return null
  }
  return {
    promptTokens,
    cacheHitTokens,
    cacheMissTokens,
    completionTokens,
    reasoningTokens,
    totalTokens,
  }
}

/**
 * 安全将未知基础类型转为字符串，避免对象误触发 [object Object]
 */
function toSafeString(val: unknown, fallback = ''): string {
  if (typeof val === 'string') return val
  if (typeof val === 'number' || typeof val === 'boolean') return String(val)
  return fallback
}

/**
 * 归一化单条提案对象
 */
export function normalizeChatProposal(raw: unknown): PaperChatProposal | null {
  if (!raw || typeof raw !== 'object') return null
  const r = raw as Record<string, unknown>
  const proposalId = normalizeEntityId(r.proposalId as EntityId | undefined)
  const type = toSafeString(r.type) as PaperChatProposalType
  if (!proposalId || !type) return null

  const rawStatus = toSafeString(r.status, 'PENDING').toUpperCase()
  const status: PaperChatProposalStatus =
    rawStatus === 'APPLIED' || rawStatus === 'DISMISSED' ? rawStatus : 'PENDING'

  const payload =
    r.payload && typeof r.payload === 'object' ? (r.payload as Record<string, unknown>) : {}

  return {
    proposalId,
    type,
    status,
    summary: typeof r.summary === 'string' ? r.summary : '',
    baseHash: typeof r.baseHash === 'string' ? r.baseHash : null,
    appliedQuestionId:
      r.appliedQuestionId !== undefined && r.appliedQuestionId !== null
        ? normalizeEntityId(r.appliedQuestionId as EntityId)
        : null,
    appliedPaperItemId:
      r.appliedPaperItemId !== undefined && r.appliedPaperItemId !== null
        ? normalizeEntityId(r.appliedPaperItemId as EntityId)
        : null,
    payload,
  }
}

/**
 * 归一化附件对象
 */
export function normalizeChatAttachment(raw: Record<string, unknown>): PaperChatAttachment {
  return {
    id: normalizeEntityId(raw.id as EntityId | undefined),
    paperId: raw.paperId !== undefined && raw.paperId !== null ? normalizeEntityId(raw.paperId as EntityId) : undefined,
    originalFilename: typeof raw.originalFilename === 'string' ? raw.originalFilename : '未命名文件',
    contentType: typeof raw.contentType === 'string' ? raw.contentType : 'application/octet-stream',
    fileSize: toOptionalNumber(raw.fileSize) ?? 0,
    parsePurpose: typeof raw.parsePurpose === 'string' ? raw.parsePurpose : 'rich_layout_recognition',
    deepseekFileId: typeof raw.deepseekFileId === 'string' ? raw.deepseekFileId : undefined,
    createTime: typeof raw.createTime === 'string' ? raw.createTime : undefined,
  }
}

/**
 * 归一化会话对象
 */
function normalizeChatSession(raw: Record<string, unknown>): PaperChatSession {
  return {
    id: normalizeEntityId(raw.id as EntityId | undefined),
    paperId: normalizeEntityId(raw.paperId as EntityId | undefined),
    title: typeof raw.title === 'string' && raw.title.trim() ? raw.title : '新对话',
    model: typeof raw.model === 'string' ? raw.model : 'deepseek-flash',
    thinkingEnabled: raw.thinkingEnabled === undefined ? true : Boolean(raw.thinkingEnabled),
    webSearchEnabled: raw.webSearchEnabled === undefined ? true : Boolean(raw.webSearchEnabled),
    createTime: typeof raw.createTime === 'string' ? raw.createTime : undefined,
    updateTime: typeof raw.updateTime === 'string' ? raw.updateTime : undefined,
  }
}

/**
 * 归一化聚焦上下文对象
 */
function normalizeFocusContext(raw: unknown): PaperChatFocusContext | null {
  if (!raw || typeof raw !== 'object') return null
  const r = raw as Record<string, unknown>
  const out: PaperChatFocusContext = {}
  if (r.paperItemId !== undefined && r.paperItemId !== null) {
    out.paperItemId = normalizeEntityId(r.paperItemId as EntityId)
  }
  if (r.subQuestionId !== undefined && r.subQuestionId !== null) {
    out.subQuestionId = normalizeEntityId(r.subQuestionId as EntityId)
  }
  if (r.groupId !== undefined && r.groupId !== null) {
    out.groupId = normalizeEntityId(r.groupId as EntityId)
  }
  if (r.questionId !== undefined && r.questionId !== null) {
    out.questionId = normalizeEntityId(r.questionId as EntityId)
  }
  if (r.sectionId !== undefined && r.sectionId !== null) {
    out.sectionId = normalizeEntityId(r.sectionId as EntityId)
  }
  if (typeof r.displayNo === 'string') out.displayNo = r.displayNo
  if (typeof r.label === 'string') out.label = r.label
  if (typeof r.sectionName === 'string') out.sectionName = r.sectionName
  if (r.itemType === 'STANDALONE' || r.itemType === 'GROUP') out.itemType = r.itemType
  if (typeof r.title === 'string') out.title = r.title
  return Object.keys(out).length > 0 ? out : null
}

/**
 * 归一化单条历史消息
 */
function normalizeChatMessage(raw: Record<string, unknown>): PaperChatMessage {
  const roleRaw = toSafeString(raw.role, 'assistant').toLowerCase()
  const role: 'user' | 'assistant' | 'tool' =
    roleRaw === 'user' || roleRaw === 'tool' ? roleRaw : 'assistant'

  const rawProposals = Array.isArray(raw.proposals) ? raw.proposals : []
  const proposals = rawProposals
    .map((item) => normalizeChatProposal(item))
    .filter((item): item is PaperChatProposal => item !== null)

  const rawCitations = Array.isArray(raw.citations) ? raw.citations : []
  const citations: PaperChatCitation[] = rawCitations
    .filter((item): item is Record<string, unknown> => Boolean(item && typeof item === 'object'))
    .map((item) => ({
      title: typeof item.title === 'string' ? item.title : undefined,
      url: typeof item.url === 'string' ? item.url : '',
      snippet: typeof item.snippet === 'string' ? item.snippet : undefined,
      source: typeof item.source === 'string' ? item.source : undefined,
    }))
    .filter((item) => Boolean(item.url))

  const rawToolSteps = Array.isArray(raw.toolSteps) ? raw.toolSteps : []
  const toolSteps: PaperChatToolStep[] = rawToolSteps
    .filter((item): item is Record<string, unknown> => Boolean(item && typeof item === 'object'))
    .map((item) => ({
      callId: typeof item.callId === 'string' ? item.callId : undefined,
      tool: typeof item.tool === 'string' ? item.tool : '',
      label: typeof item.label === 'string' ? item.label : typeof item.tool === 'string' ? item.tool : '工具调用',
      status: typeof item.status === 'string' ? item.status : 'completed',
      summary: typeof item.summary === 'string' ? item.summary : undefined,
    }))
    .filter((item) => Boolean(item.tool || item.label))

  const rawAttachments = Array.isArray(raw.attachments) ? raw.attachments : []
  const attachments: PaperChatAttachment[] = rawAttachments
    .filter((item): item is Record<string, unknown> => Boolean(item && typeof item === 'object'))
    .map((item) => normalizeChatAttachment(item))

  const attachmentIds = Array.isArray(raw.attachmentIds)
    ? raw.attachmentIds.map((item) => normalizeEntityId(item as EntityId)).filter(Boolean)
    : attachments.map((item) => item.id).filter(Boolean)

  return {
    id: normalizeEntityId(raw.id as EntityId | undefined),
    sessionId:
      raw.sessionId !== undefined && raw.sessionId !== null
        ? normalizeEntityId(raw.sessionId as EntityId)
        : undefined,
    seqNo: toOptionalNumber(raw.seqNo),
    role,
    content: typeof raw.content === 'string' ? raw.content : '',
    reasoningContent: typeof raw.reasoningContent === 'string' ? raw.reasoningContent : undefined,
    toolSteps: toolSteps.length > 0 ? toolSteps : undefined,
    citations: citations.length > 0 ? citations : undefined,
    proposals: proposals.length > 0 ? proposals : undefined,
    attachments: attachments.length > 0 ? attachments : undefined,
    attachmentIds: attachmentIds.length > 0 ? attachmentIds : undefined,
    focusContext: normalizeFocusContext(raw.focusContext),
    usage: normalizeChatUsage(raw.usage),
    createTime: typeof raw.createTime === 'string' ? raw.createTime : undefined,
  }
}

// ================= REST API 封装（统一走 request.ts） =================

/**
 * 查询当前用户在指定试卷下的 AI 会话列表（按更新时间倒序）
 */
export async function listPaperChatSessions(paperId: string): Promise<PaperChatSession[]> {
  const res = await request.get<Array<Record<string, unknown>>>(
    `/papers/${encodeURIComponent(paperId)}/chat/sessions`,
  )
  return Array.isArray(res) ? res.map((item) => normalizeChatSession(item)) : []
}

/**
 * 创建新的试卷对话会话（默认开启深度思考与智能搜索，冻结当前整卷基线快照）
 */
export async function createPaperChatSession(
  paperId: string,
  payload?: CreatePaperChatSessionPayload,
): Promise<PaperChatSession> {
  const body: CreatePaperChatSessionPayload = {
    thinkingEnabled: true,
    webSearchEnabled: true,
    ...payload,
  }
  const res = await request.post<Record<string, unknown>>(
    `/papers/${encodeURIComponent(paperId)}/chat/sessions`,
    body,
  )
  return normalizeChatSession(res)
}

/**
 * 软删除指定对话会话
 */
export function deletePaperChatSession(paperId: string, sessionId: string): Promise<void> {
  return request.delete<void>(
    `/papers/${encodeURIComponent(paperId)}/chat/sessions/${encodeURIComponent(sessionId)}`,
  )
}

/**
 * 拉取指定会话的完整消息列表（含思考过程、工具步骤、引用来源、附件与提案状态）
 */
export async function listPaperChatMessages(
  paperId: string,
  sessionId: string,
): Promise<PaperChatMessage[]> {
  const res = await request.get<Array<Record<string, unknown>>>(
    `/papers/${encodeURIComponent(paperId)}/chat/sessions/${encodeURIComponent(sessionId)}/messages`,
  )
  return Array.isArray(res) ? res.map((item) => normalizeChatMessage(item)) : []
}

/**
 * 上传参考文件并等待后端经 DeepSeek Files API 同步解析完成
 * 注：DeepSeek 同步解析最长可达 120s，后端读取超时为 150s，此处设置 165s 超时避免前端误判超时
 */
export async function uploadPaperChatAttachment(
  paperId: string,
  file: File,
  parsePurpose?: PaperChatParsePurpose,
): Promise<PaperChatAttachment> {
  const formData = new FormData()
  formData.append('file', file)
  if (parsePurpose) {
    formData.append('parsePurpose', parsePurpose)
  }
  const res = await request.post<Record<string, unknown>>(
    `/papers/${encodeURIComponent(paperId)}/chat/attachments`,
    formData,
    {
      timeout: 165000,
      headers: {
        'Content-Type': 'multipart/form-data',
      },
    },
  )
  return normalizeChatAttachment(res)
}

/**
 * 更新某条提案的状态（APPLIED / DISMISSED）
 */
export async function updatePaperChatProposalStatus(
  paperId: string,
  sessionId: string,
  messageId: string,
  proposalId: string,
  payload: UpdateProposalStatusPayload,
): Promise<PaperChatProposal | null> {
  const res = await request.patch<Record<string, unknown> | null>(
    `/papers/${encodeURIComponent(paperId)}/chat/sessions/${encodeURIComponent(sessionId)}/messages/${encodeURIComponent(messageId)}/proposals/${encodeURIComponent(proposalId)}`,
    payload,
  )
  return res ? normalizeChatProposal(res) : null
}

// ================= SSE 流式对话（fetch + ReadableStream） =================

export interface StreamPaperChatOptions {
  paperId: string
  sessionId: string
  payload: PaperChatSendPayload
  signal?: AbortSignal
  onEvent: (event: PaperChatSseEvent) => void
}

/**
 * 确保 SPA CSRF Cookie 已就绪（首次进入直接触发 fetch POST 时自动向 /api/auth/csrf 预热）
 */
async function ensureCsrfToken(apiRoot: string, signal?: AbortSignal): Promise<string | null> {
  const existing = readCookie('XSRF-TOKEN')
  if (existing) return existing
  try {
    await fetch(`${apiRoot}/auth/csrf`, {
      method: 'GET',
      credentials: 'include',
      signal,
    })
  } catch {
    // 预热失败交由主请求统一处理错误
  }
  return readCookie('XSRF-TOKEN')
}

/**
 * 将单个 SSE 事件块（event + data）解析并派发为强类型事件
 */
function parseAndDispatchSseBlock(
  rawBlock: string,
  onEvent: (event: PaperChatSseEvent) => void,
): void {
  const lines = rawBlock.split(/\r?\n/)
  let eventName = ''
  const dataLines: string[] = []

  for (const line of lines) {
    if (!line || line.startsWith(':')) {
      // 注释行 / 心跳保活行直接跳过
      continue
    }
    const colonIdx = line.indexOf(':')
    const field = colonIdx === -1 ? line : line.slice(0, colonIdx)
    let value = colonIdx === -1 ? '' : line.slice(colonIdx + 1)
    if (value.startsWith(' ')) {
      value = value.slice(1)
    }

    if (field === 'event') {
      eventName = value.trim()
    } else if (field === 'data') {
      dataLines.push(value)
    }
  }

  if (dataLines.length === 0) return
  const rawData = dataLines.join('\n').trim()
  if (!rawData || rawData === '[DONE]') return

  let parsed: Record<string, unknown>
  try {
    const json: unknown = JSON.parse(rawData)
    if (!json || typeof json !== 'object') return
    parsed = json as Record<string, unknown>
  } catch {
    return
  }

  switch (eventName) {
    case 'message_start':
      onEvent({
        event: 'message_start',
        data: {
          userMessageId:
            parsed.userMessageId !== undefined && parsed.userMessageId !== null
              ? normalizeEntityId(parsed.userMessageId as EntityId)
              : undefined,
          assistantMessageId:
            parsed.assistantMessageId !== undefined && parsed.assistantMessageId !== null
              ? normalizeEntityId(parsed.assistantMessageId as EntityId)
              : undefined,
        },
      })
      break
    case 'thinking_delta':
      onEvent({
        event: 'thinking_delta',
        data: { delta: typeof parsed.delta === 'string' ? parsed.delta : '' },
      })
      break
    case 'tool_status':
      onEvent({
        event: 'tool_status',
        data: {
          callId: typeof parsed.callId === 'string' ? parsed.callId : undefined,
          tool: typeof parsed.tool === 'string' ? parsed.tool : '',
          label: typeof parsed.label === 'string' ? parsed.label : undefined,
          status: typeof parsed.status === 'string' ? parsed.status : 'running',
          summary: typeof parsed.summary === 'string' ? parsed.summary : undefined,
        },
      })
      break
    case 'content_delta':
      onEvent({
        event: 'content_delta',
        data: { delta: typeof parsed.delta === 'string' ? parsed.delta : '' },
      })
      break
    case 'citations': {
      const rawItems = Array.isArray(parsed.items) ? parsed.items : []
      const items: PaperChatCitation[] = rawItems
        .filter((item): item is Record<string, unknown> => Boolean(item && typeof item === 'object'))
        .map((item) => ({
          title: typeof item.title === 'string' ? item.title : undefined,
          url: typeof item.url === 'string' ? item.url : '',
          snippet: typeof item.snippet === 'string' ? item.snippet : undefined,
          source: typeof item.source === 'string' ? item.source : undefined,
        }))
        .filter((item) => Boolean(item.url))
      onEvent({
        event: 'citations',
        data: { items },
      })
      break
    }
    case 'proposal': {
      const normalized = normalizeChatProposal(parsed)
      if (normalized) {
        onEvent({ event: 'proposal', data: normalized })
      }
      break
    }
    case 'title_updated':
      if (typeof parsed.title === 'string' && parsed.title.trim()) {
        onEvent({ event: 'title_updated', data: { title: parsed.title.trim() } })
      }
      break
    case 'usage': {
      const usage = normalizeChatUsage(parsed)
      if (usage) {
        onEvent({ event: 'usage', data: usage })
      }
      break
    }
    case 'error':
      onEvent({
        event: 'error',
        data: {
          code:
            typeof parsed.code === 'number' || typeof parsed.code === 'string'
              ? parsed.code
              : undefined,
          message:
            typeof parsed.message === 'string' && parsed.message.trim()
              ? parsed.message
              : 'AI 响应异常，请稍后重试',
        },
      })
      break
    case 'done':
      onEvent({
        event: 'done',
        data: {
          assistantMessageId:
            parsed.assistantMessageId !== undefined && parsed.assistantMessageId !== null
              ? normalizeEntityId(parsed.assistantMessageId as EntityId)
              : undefined,
        },
      })
      break
    default:
      break
  }
}

/**
 * 发送对话消息并消费后端 SSE 事件流（支持 Session Cookie、SPA CSRF 请求头与 AbortController 中断）
 */
export async function streamPaperChatMessage(options: StreamPaperChatOptions): Promise<void> {
  const { paperId, sessionId, payload, signal, onEvent } = options
  const apiRoot = getApiRoot()
  const xsrfToken = await ensureCsrfToken(apiRoot, signal)

  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream',
  }
  if (xsrfToken) {
    headers['X-XSRF-TOKEN'] = xsrfToken
  }

  const sanitizedFocusContext = payload.focusContext
    ? {
        ...(payload.focusContext.paperItemId ? { paperItemId: payload.focusContext.paperItemId } : {}),
        ...(payload.focusContext.subQuestionId ? { subQuestionId: payload.focusContext.subQuestionId } : {}),
        ...(payload.focusContext.groupId ? { groupId: payload.focusContext.groupId } : {}),
        ...(payload.focusContext.questionId ? { questionId: payload.focusContext.questionId } : {}),
        ...(payload.focusContext.sectionId ? { sectionId: payload.focusContext.sectionId } : {}),
        ...(payload.focusContext.displayNo ? { displayNo: payload.focusContext.displayNo } : {}),
        ...(payload.focusContext.label
          ? { label: payload.focusContext.label }
          : payload.focusContext.title
            ? { label: payload.focusContext.title }
            : {}),
      }
    : undefined

  const requestBody = {
    content: payload.content,
    thinkingEnabled: payload.thinkingEnabled,
    webSearchEnabled: payload.webSearchEnabled,
    ...(payload.attachmentIds && payload.attachmentIds.length > 0
      ? { attachmentIds: payload.attachmentIds }
      : {}),
    ...(sanitizedFocusContext && Object.keys(sanitizedFocusContext).length > 0
      ? { focusContext: sanitizedFocusContext }
      : {}),
  }

  const url = `${apiRoot}/papers/${encodeURIComponent(paperId)}/chat/sessions/${encodeURIComponent(sessionId)}/messages:stream`
  const response = await fetch(url, {
    method: 'POST',
    credentials: 'include',
    headers,
    body: JSON.stringify(requestBody),
    signal,
  })

  if (!response.ok) {
    let backendMessage = `请求失败（HTTP ${response.status}）`
    let backendStatus = 'HTTP_ERROR'
    try {
      const text = await response.text()
      if (text) {
        const parsed = JSON.parse(text) as RestErrorResponse & { message?: string }
        if (parsed.error?.message) {
          backendMessage = parsed.error.message
          backendStatus = parsed.error.status || backendStatus
        } else if (typeof parsed.message === 'string' && parsed.message.trim()) {
          backendMessage = parsed.message
        }
      }
    } catch {
      // 响应体非 JSON 时保留默认状态码文案
    }

    if (response.status === 401) {
      await useAuthStore().handleSessionExpired()
    }
    throw new ApiError(response.status, backendStatus, backendMessage)
  }

  if (!response.body) {
    throw new ApiError(500, 'EMPTY_STREAM', '服务端未返回有效的事件流')
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) break

      buffer += decoder.decode(value, { stream: true })
      // 统一将 CRLF 归一化为 LF 以便按空行切分完整 SSE 事件块
      const normalized = buffer.replace(/\r\n/g, '\n')
      const blocks = normalized.split('\n\n')
      buffer = blocks.pop() ?? ''

      for (const block of blocks) {
        if (block.trim()) {
          parseAndDispatchSseBlock(block, onEvent)
        }
      }
    }

    // 处理流关闭前解码器中的残留字符与未尾随双换行的最后一个事件块
    buffer += decoder.decode()
    const remaining = buffer.replace(/\r\n/g, '\n').trim()
    if (remaining) {
      for (const block of remaining.split('\n\n')) {
        if (block.trim()) {
          parseAndDispatchSseBlock(block, onEvent)
        }
      }
    }
  } finally {
    reader.releaseLock()
  }
}
