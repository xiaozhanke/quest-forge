<script setup lang="ts">
import {
  ArrowDown,
  ChevronDown,
  KeyRound,
  Loader2,
  MessageSquarePlus,
  RefreshCw,
  Trash2,
  X,
} from 'lucide-vue-next'
import { getAiCredential } from '@/api/ai-credential'
import {
  createPaperChatSession,
  deletePaperChatSession,
  listPaperChatMessages,
  listPaperChatSessions,
  normalizeEntityId,
  streamPaperChatMessage,
  updatePaperChatProposalStatus,
} from '@/api/paper-chat'
import DeepSeekIcon from '@/components/common/DeepSeekIcon.vue'
import UserCenter from '@/views/user/index.vue'
import PaperChatComposer from './PaperChatComposer.vue'
import PaperChatMessageItem from './PaperChatMessageItem.vue'
import type {
  ApplyProposalEventPayload,
  PaperChatAttachment,
  PaperChatFocusContext,
  PaperChatMessage,
  PaperChatProposal,
  PaperChatProposalStatus,
  PaperChatSession,
  PaperChatSseEvent,
  ProposalTargetSnapshot,
} from '@/types/paper-chat'

defineOptions({
  name: 'PaperChatDrawer',
})

const props = defineProps<{
  visible: boolean
  paperId: string
  paperTitle?: string
  readonly?: boolean
  focusContext?: PaperChatFocusContext | null
  applyingProposalIds?: Set<string>
  resolveProposalSnapshot?: (proposal: PaperChatProposal) => ProposalTargetSnapshot | null
}>()

const emit = defineEmits<{
  (e: 'update:visible', val: boolean): void
  (e: 'update:focusContext', val: PaperChatFocusContext | null): void
  (e: 'applyProposal', payload: ApplyProposalEventPayload): void
}>()

// --- 抽屉宽度拖拽持久化 ---
const WIDTH_STORAGE_KEY = 'quest-forge:paper-chat-drawer-width'
const MIN_WIDTH = 380
const MAX_WIDTH = 720
const DEFAULT_WIDTH = 460

const loadStoredWidth = (): number => {
  if (typeof window === 'undefined') return DEFAULT_WIDTH
  const raw = Number(window.localStorage.getItem(WIDTH_STORAGE_KEY))
  if (Number.isFinite(raw) && raw >= MIN_WIDTH && raw <= MAX_WIDTH) return raw
  return DEFAULT_WIDTH
}

const drawerWidth = ref(loadStoredWidth())
const isResizing = ref(false)
let resizeStartX = 0
let resizeStartWidth = DEFAULT_WIDTH

const handleResizeMove = (event: MouseEvent) => {
  if (!isResizing.value) return
  const delta = resizeStartX - event.clientX
  const next = Math.min(MAX_WIDTH, Math.max(MIN_WIDTH, resizeStartWidth + delta))
  drawerWidth.value = next
}

const stopResize = () => {
  if (!isResizing.value) return
  isResizing.value = false
  document.body.style.userSelect = ''
  document.body.style.cursor = ''
  window.removeEventListener('mousemove', handleResizeMove)
  window.removeEventListener('mouseup', stopResize)
  try {
    window.localStorage.setItem(WIDTH_STORAGE_KEY, String(drawerWidth.value))
  } catch {
    // 忽略存储配额异常
  }
}

const startResize = (event: MouseEvent) => {
  event.preventDefault()
  isResizing.value = true
  resizeStartX = event.clientX
  resizeStartWidth = drawerWidth.value
  document.body.style.userSelect = 'none'
  document.body.style.cursor = 'col-resize'
  window.addEventListener('mousemove', handleResizeMove)
  window.addEventListener('mouseup', stopResize)
}

// --- API Key 凭证检测 ---
const checkingCredential = ref(false)
const hasApiKey = ref<boolean | null>(null)
const showApiSettingsDialog = ref(false)

const checkApiCredential = async () => {
  checkingCredential.value = true
  try {
    const cred = await getAiCredential()
    hasApiKey.value = Boolean(cred?.apiKey && cred.apiKey.trim().length > 0)
  } catch {
    // 探测失败时不阻断使用，交由后端实际返回精确业务提示
    hasApiKey.value = true
  } finally {
    checkingCredential.value = false
  }
}

watch(showApiSettingsDialog, (open, prevOpen) => {
  if (prevOpen && !open) {
    void checkApiCredential()
  }
})

// --- 会话与消息状态 ---
const sessions = ref<PaperChatSession[]>([])
const activeSessionId = ref<string>('')
const messages = ref<PaperChatMessage[]>([])
const loadingSessions = ref(false)
const loadingMessages = ref(false)
const creatingSession = ref(false)
const streaming = ref(false)
const dismissingProposalIds = ref<Set<string>>(new Set())

// 对话参数（默认开启深度思考与智能搜索，支持命题工具与联网检索协同）
const thinkingEnabled = ref(true)
const webSearchEnabled = ref(true)

let activeAbortController: AbortController | null = null
let localMsgCounter = 1

interface PaperChatComposerExposed {
  focusInput: () => void
}

const composerRef = ref<PaperChatComposerExposed | null>(null)
const messageScrollRef = ref<HTMLElement | null>(null)
const isNearBottom = ref(true)

const activeSession = computed(
  () => sessions.value.find((s) => s.id === activeSessionId.value) ?? null,
)

const visibleMessages = computed(() => messages.value.filter((msg) => msg.role !== 'tool'))

const EMPTY_QUICK_PROMPTS = [
  {
    title: '全面诊断细目表与难度分布',
    desc: '结合当前多维细目表分析分值、P 值、认知层级与合规告警',
    prompt: '请先调用细目表工具全面诊断当前试卷的分值分布、难度梯度、认知层级与蓝图合规告警，并给出具体的优化建议。',
  },
  {
    title: '排查全卷严谨性与知识覆盖',
    desc: '检查题干表述、选项干扰项合理性及核心素养覆盖盲区',
    prompt: '请通读当前整份试卷，排查各题是否存在题干歧义、答案或采分点不严谨之处，并指出知识点与核心素养覆盖的薄弱点。',
  },
  {
    title: '按上海风格补充一道原创题',
    desc: '结合当前学科与试卷结构生成带情境材料与采分点的新题提案',
    prompt: '请结合当前试卷的学科、薄弱知识点和上海高中命题风格，构思并生成一道高质量原创试题的新增提案（含答案、采分点与解析）。',
  },
  {
    title: '从题库检索并替换薄弱题位',
    desc: '针对难度失衡或低质量题位从题库寻找更匹配的候选母题',
    prompt: '请先分析本卷细目表，找出最需要优化的题位，检索题库并给我提供可直接替换的候选题目提案。',
  },
]

// --- 滚动控制 ---
const scrollToBottom = (smooth = false) => {
  void nextTick(() => {
    const el = messageScrollRef.value
    if (!el) return
    el.scrollTo({
      top: el.scrollHeight,
      behavior: smooth ? 'smooth' : 'auto',
    })
    isNearBottom.value = true
  })
}

const handleMessagesScroll = () => {
  const el = messageScrollRef.value
  if (!el) return
  const distanceFromBottom = el.scrollHeight - el.scrollTop - el.clientHeight
  isNearBottom.value = distanceFromBottom <= 64
}

const autoScrollIfPinned = () => {
  if (isNearBottom.value) {
    scrollToBottom(false)
  }
}

// --- 会话加载与切换 ---
const abortActiveStream = () => {
  if (activeAbortController) {
    activeAbortController.abort()
    activeAbortController = null
  }
}

const loadMessages = async (paperId: string, sessionId: string) => {
  if (!paperId || !sessionId) {
    messages.value = []
    return
  }
  loadingMessages.value = true
  try {
    const list = await listPaperChatMessages(paperId, sessionId)
    if (props.paperId === paperId && activeSessionId.value === sessionId) {
      messages.value = list
      scrollToBottom(false)
    }
  } catch {
    if (props.paperId === paperId && activeSessionId.value === sessionId) {
      messages.value = []
    }
  } finally {
    loadingMessages.value = false
  }
}

const loadSessionsForPaper = async (paperId: string) => {
  abortActiveStream()
  streaming.value = false
  sessions.value = []
  activeSessionId.value = ''
  messages.value = []

  if (!paperId) return

  loadingSessions.value = true
  try {
    const list = await listPaperChatSessions(paperId)
    if (props.paperId !== paperId) return
    sessions.value = list
    if (list.length > 0) {
      const first = list[0]!
      activeSessionId.value = first.id
      thinkingEnabled.value = first.thinkingEnabled
      webSearchEnabled.value = first.webSearchEnabled
      await loadMessages(paperId, first.id)
    }
  } catch {
    // request.ts 已做错误提示
  } finally {
    loadingSessions.value = false
  }
}

const handleSelectSession = async (sessionId: string) => {
  if (!sessionId || sessionId === activeSessionId.value) return
  abortActiveStream()
  streaming.value = false
  activeSessionId.value = sessionId
  const target = sessions.value.find((s) => s.id === sessionId)
  if (target) {
    thinkingEnabled.value = target.thinkingEnabled
    webSearchEnabled.value = target.webSearchEnabled
  }
  await loadMessages(props.paperId, sessionId)
}

const handleCreateNewSession = async (): Promise<PaperChatSession | null> => {
  if (!props.paperId || creatingSession.value) return null
  abortActiveStream()
  streaming.value = false
  creatingSession.value = true
  try {
    const created = await createPaperChatSession(props.paperId, {
      thinkingEnabled: thinkingEnabled.value,
      webSearchEnabled: webSearchEnabled.value,
    })
    sessions.value = [created, ...sessions.value.filter((s) => s.id !== created.id)]
    activeSessionId.value = created.id
    messages.value = []
    void nextTick(() => composerRef.value?.focusInput())
    return created
  } catch {
    return null
  } finally {
    creatingSession.value = false
  }
}

const handleDeleteSession = async (session: PaperChatSession) => {
  try {
    await ElMessageBox.confirm(
      `确定删除会话「${session.title}」及其全部对话记录吗？已应用到试卷的题目不受影响。`,
      '删除会话',
      {
        type: 'warning',
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
      },
    )
  } catch {
    return
  }

  try {
    await deletePaperChatSession(props.paperId, session.id)
    sessions.value = sessions.value.filter((s) => s.id !== session.id)
    if (activeSessionId.value === session.id) {
      abortActiveStream()
      streaming.value = false
      const next = sessions.value[0]
      if (next) {
        activeSessionId.value = next.id
        await loadMessages(props.paperId, next.id)
      } else {
        activeSessionId.value = ''
        messages.value = []
      }
    }
    ElMessage.success('会话已删除')
  } catch {
    // request.ts 已提示
  }
}

// --- 流式发送与 SSE 事件归并 ---
const finalizeAssistantMessage = (assistantMsg: PaperChatMessage) => {
  assistantMsg.streaming = false
  if (assistantMsg.toolSteps) {
    for (const step of assistantMsg.toolSteps) {
      if (step.status === 'running') {
        step.status = 'completed'
      }
    }
  }
}

const handleSendMessage = async ({
  content,
  attachments,
  overrideFocus,
}: {
  content: string
  attachments: PaperChatAttachment[]
  overrideFocus?: PaperChatFocusContext | null
}) => {
  if (!props.paperId || streaming.value) return
  if (hasApiKey.value === false) {
    showApiSettingsDialog.value = true
    return
  }

  // 若暂无会话，自动创建并冻结当前整卷基线快照
  let sessionId = activeSessionId.value
  if (!sessionId) {
    const created = await handleCreateNewSession()
    if (!created) return
    sessionId = created.id
  }

  const focusCtx = overrideFocus !== undefined ? overrideFocus : (props.focusContext ?? null)
  const tempUserId = `local_user_${Date.now()}_${localMsgCounter++}`
  const tempAssistantId = `local_asst_${Date.now()}_${localMsgCounter++}`

  const userMsg = reactive<PaperChatMessage>({
    id: tempUserId,
    sessionId,
    role: 'user',
    content,
    attachments: attachments.length > 0 ? attachments : undefined,
    attachmentIds: attachments.length > 0 ? attachments.map((a) => a.id) : undefined,
    focusContext: focusCtx,
  })

  const assistantMsg = reactive<PaperChatMessage>({
    id: tempAssistantId,
    sessionId,
    role: 'assistant',
    content: '',
    reasoningContent: '',
    toolSteps: [],
    citations: [],
    proposals: [],
    streaming: true,
  })

  messages.value.push(userMsg, assistantMsg)
  scrollToBottom(true)

  const controller = new AbortController()
  activeAbortController = controller
  streaming.value = true

  const onEvent = (evt: PaperChatSseEvent) => {
    switch (evt.event) {
      case 'message_start':
        if (evt.data.userMessageId) {
          userMsg.id = normalizeEntityId(evt.data.userMessageId)
        }
        if (evt.data.assistantMessageId) {
          assistantMsg.id = normalizeEntityId(evt.data.assistantMessageId)
        }
        break
      case 'thinking_delta':
        assistantMsg.reasoningContent = (assistantMsg.reasoningContent ?? '') + evt.data.delta
        autoScrollIfPinned()
        break
      case 'tool_status': {
        const steps = assistantMsg.toolSteps ?? (assistantMsg.toolSteps = [])
        const existingRunning = [...steps]
          .reverse()
          .find(
            (s) =>
              s.status === 'running' &&
              ((evt.data.callId && s.callId === evt.data.callId) ||
                (!evt.data.callId && s.tool === evt.data.tool)),
          )
        if (existingRunning && evt.data.status !== 'running') {
          existingRunning.status = evt.data.status
          if (evt.data.label) existingRunning.label = evt.data.label
          if (evt.data.summary) existingRunning.summary = evt.data.summary
        } else if (existingRunning && evt.data.status === 'running') {
          if (evt.data.label) existingRunning.label = evt.data.label
        } else {
          steps.push({
            callId: evt.data.callId,
            tool: evt.data.tool,
            label: evt.data.label || evt.data.tool,
            status: evt.data.status,
            summary: evt.data.summary,
          })
        }
        autoScrollIfPinned()
        break
      }
      case 'content_delta':
        assistantMsg.content += evt.data.delta
        autoScrollIfPinned()
        break
      case 'citations': {
        const current = assistantMsg.citations ?? (assistantMsg.citations = [])
        const seen = new Set(current.map((c) => c.url))
        for (const item of evt.data.items) {
          if (item.url && !seen.has(item.url)) {
            current.push(item)
            seen.add(item.url)
          }
        }
        autoScrollIfPinned()
        break
      }
      case 'proposal': {
        const proposals = assistantMsg.proposals ?? (assistantMsg.proposals = [])
        const idx = proposals.findIndex((p) => p.proposalId === evt.data.proposalId)
        if (idx >= 0) {
          proposals[idx] = evt.data
        } else {
          proposals.push(evt.data)
        }
        autoScrollIfPinned()
        break
      }
      case 'title_updated': {
        const target = sessions.value.find((s) => s.id === sessionId)
        if (target) {
          target.title = evt.data.title
        }
        break
      }
      case 'usage':
        assistantMsg.usage = evt.data
        break
      case 'error':
        assistantMsg.errorMessage = evt.data.message
        finalizeAssistantMessage(assistantMsg)
        autoScrollIfPinned()
        break
      case 'done':
        if (evt.data.assistantMessageId) {
          assistantMsg.id = normalizeEntityId(evt.data.assistantMessageId)
        }
        finalizeAssistantMessage(assistantMsg)
        autoScrollIfPinned()
        break
      default:
        break
    }
  }

  try {
    await streamPaperChatMessage({
      paperId: props.paperId,
      sessionId,
      payload: {
        content,
        thinkingEnabled: thinkingEnabled.value,
        webSearchEnabled: webSearchEnabled.value,
        attachmentIds: attachments.length > 0 ? attachments.map((a) => a.id) : undefined,
        focusContext: focusCtx ?? undefined,
      },
      signal: controller.signal,
      onEvent,
    })
  } catch (error) {
    const isAbort =
      controller.signal.aborted ||
      (error instanceof DOMException && error.name === 'AbortError') ||
      (error instanceof Error && error.name === 'AbortError')
    if (!isAbort) {
      const msg = error instanceof Error ? error.message : '与 AI 助手通信失败，请稍后重试'
      assistantMsg.errorMessage = msg
      if (/api\s*key|未配置|密钥/i.test(msg)) {
        hasApiKey.value = false
      }
    }
  } finally {
    finalizeAssistantMessage(assistantMsg)
    if (activeAbortController === controller) {
      activeAbortController = null
    }
    streaming.value = false
  }
}

const handleStopGeneration = () => {
  abortActiveStream()
  streaming.value = false
  const last = messages.value[messages.value.length - 1]
  if (last && last.role === 'assistant' && last.streaming) {
    finalizeAssistantMessage(last)
  }
}

// --- 提案应用 / 忽略 ---
const handleApplyProposal = ({
  messageId,
  proposal,
}: {
  messageId: string
  proposal: PaperChatProposal
}) => {
  if (!activeSessionId.value) return
  emit('applyProposal', {
    sessionId: activeSessionId.value,
    messageId,
    proposal,
  })
}

const markProposalStatus = (
  messageId: string,
  proposalId: string,
  status: PaperChatProposalStatus,
  appliedQuestionId?: string,
) => {
  const targetMsg = messages.value.find((m) => m.id === messageId)
  const targetProposal = targetMsg?.proposals?.find((p) => p.proposalId === proposalId)
  if (targetProposal) {
    targetProposal.status = status
    if (appliedQuestionId) {
      targetProposal.appliedQuestionId = appliedQuestionId
    }
  }
}

const handleDismissProposal = async ({
  messageId,
  proposal,
}: {
  messageId: string
  proposal: PaperChatProposal
}) => {
  if (!props.paperId || !activeSessionId.value) return
  const nextSet = new Set(dismissingProposalIds.value)
  nextSet.add(proposal.proposalId)
  dismissingProposalIds.value = nextSet

  try {
    await updatePaperChatProposalStatus(
      props.paperId,
      activeSessionId.value,
      messageId,
      proposal.proposalId,
      { status: 'DISMISSED' },
    )
    markProposalStatus(messageId, proposal.proposalId, 'DISMISSED')
  } catch {
    // request.ts 已提示
  } finally {
    const after = new Set(dismissingProposalIds.value)
    after.delete(proposal.proposalId)
    dismissingProposalIds.value = after
  }
}

// --- 外部联动方法（供 SpecComposePane 调用） ---
const sendQuickPrompt = async (prompt: string, focus?: PaperChatFocusContext | null) => {
  if (!props.visible) {
    emit('update:visible', true)
  }
  if (focus !== undefined) {
    emit('update:focusContext', focus)
  }
  await nextTick()
  if (hasApiKey.value === null) {
    await checkApiCredential()
  }
  if (hasApiKey.value === false) {
    showApiSettingsDialog.value = true
    return
  }
  await handleSendMessage({
    content: prompt,
    attachments: [],
    overrideFocus: focus,
  })
}

const focusComposer = () => {
  void nextTick(() => composerRef.value?.focusInput())
}

// --- 生命周期与监听 ---
watch(
  () => props.visible,
  (open) => {
    if (open) {
      if (hasApiKey.value === null) {
        void checkApiCredential()
      }
      if (props.paperId && sessions.value.length === 0 && !loadingSessions.value) {
        void loadSessionsForPaper(props.paperId)
      }
    }
  },
)

watch(
  () => props.paperId,
  (nextPaperId, prevPaperId) => {
    if (nextPaperId !== prevPaperId && props.visible) {
      void loadSessionsForPaper(nextPaperId)
    } else if (nextPaperId !== prevPaperId) {
      abortActiveStream()
      streaming.value = false
      sessions.value = []
      activeSessionId.value = ''
      messages.value = []
    }
  },
)

const handleGlobalKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Escape' && props.visible && !showApiSettingsDialog.value) {
    emit('update:visible', false)
  }
}

onMounted(() => {
  window.addEventListener('keydown', handleGlobalKeydown)
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleGlobalKeydown)
  abortActiveStream()
  stopResize()
})

defineExpose({
  sendQuickPrompt,
  focusComposer,
  markProposalStatus,
})
</script>

<template>
  <!-- 全屏宽统一的轻背景遮罩（点击外部快速收起抽屉，不挤压卷面画布） -->
  <transition name="fade">
    <div
      v-if="visible"
      class="fixed inset-0 z-50 bg-slate-900/15 backdrop-blur-[1px]"
      aria-hidden="true"
      @click="emit('update:visible', false)"
    ></div>
  </transition>

  <!-- 全屏宽统一采用右侧滑出抽屉（保留桌面端左边缘拖拽调宽） -->
  <transition name="slide-right">
    <aside
      v-if="visible"
      aria-label="AI 命题助手"
      :style="{ '--chat-drawer-w': `${drawerWidth}px` }"
      class="chat-drawer-shell fixed inset-y-0 right-0 z-[60] flex w-[min(100vw,460px)] shrink-0 flex-col overflow-hidden border-l border-slate-200/90 bg-slate-50/95 shadow-2xl"
    >
      <!-- 左侧宽度拖拽手柄（md 以上桌面端支持自由调节抽屉宽度） -->
      <div
        role="separator"
        aria-orientation="vertical"
        aria-label="拖拽调整 AI 助手宽度"
        title="向左或向右拖拽调整抽屉宽度"
        class="group/handle absolute inset-y-0 left-0 z-20 hidden w-1.5 cursor-col-resize items-center justify-center transition-colors hover:bg-brand-400/35 md:flex"
        :class="isResizing ? 'bg-brand-500/40' : ''"
        @mousedown="startResize"
      >
      <span
        class="h-8 w-0.5 rounded-full bg-slate-300 transition-colors group-hover/handle:bg-brand-500"
        aria-hidden="true"
      ></span>
    </div>

    <!-- 顶部栏：标题 + 会话切换 + 新建会话 + 关闭 -->
    <header class="flex shrink-0 items-center justify-between gap-2 border-b border-slate-200/80 bg-white px-3.5 py-2.5">
      <div class="flex min-w-0 flex-1 items-center gap-2">
        <div class="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-[#4D6BFE]/10">
          <deep-seek-icon :size="17" />
        </div>

        <!-- 会话下拉切换 -->
        <el-dropdown
          v-if="sessions.length > 0"
          trigger="click"
          placement="bottom-start"
          class="min-w-0 flex-1"
          @command="(id: string) => handleSelectSession(id)"
        >
          <button
            type="button"
            class="flex max-w-full cursor-pointer items-center gap-1 rounded-lg border border-transparent bg-transparent px-1.5 py-1 text-left transition-colors hover:border-slate-200 hover:bg-slate-50"
          >
            <span class="truncate text-sm font-semibold text-slate-800">
              {{ activeSession?.title || 'DeepSeek 命题助手' }}
            </span>
            <chevron-down :size="14" class="shrink-0 text-slate-400" aria-hidden="true" />
          </button>

          <template #dropdown>
            <el-dropdown-menu class="max-w-[300px] min-w-[230px]">
              <el-dropdown-item
                v-for="s in sessions"
                :key="s.id"
                :command="s.id"
                class="group/sitem"
              >
                <div class="flex w-full items-center justify-between gap-2">
                  <span
                    class="min-w-0 flex-1 truncate text-xs"
                    :class="s.id === activeSessionId ? 'font-semibold text-brand-600' : 'text-slate-700'"
                  >
                    {{ s.title }}
                  </span>
                  <button
                    type="button"
                    title="删除该会话"
                    aria-label="删除会话"
                    class="flex h-5 w-5 shrink-0 cursor-pointer items-center justify-center rounded border-none bg-transparent text-slate-400 hover:bg-rose-50 hover:text-rose-500"
                    @click.stop="handleDeleteSession(s)"
                  >
                    <trash2 :size="12" aria-hidden="true" />
                  </button>
                </div>
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <div v-else class="min-w-0 flex-1">
          <h3 class="truncate text-sm font-semibold text-slate-800">DeepSeek 命题助手</h3>
        </div>
      </div>

      <div class="flex shrink-0 items-center gap-1">
        <el-tooltip content="基于最新卷面开启新会话（刷新上下文基线）" placement="bottom">
          <button
            type="button"
            :disabled="!paperId || creatingSession"
            aria-label="新建会话"
            class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-lg border-none bg-transparent text-slate-500 transition-colors hover:bg-slate-100 hover:text-brand-600 disabled:cursor-not-allowed disabled:opacity-40"
            @click="handleCreateNewSession"
          >
            <loader2 v-if="creatingSession" :size="14" class="animate-spin" aria-hidden="true" />
            <message-square-plus v-else :size="15" aria-hidden="true" />
          </button>
        </el-tooltip>

        <el-tooltip content="收起 DeepSeek 命题助手" placement="bottom">
          <button
            type="button"
            aria-label="关闭 DeepSeek 命题助手"
            class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-lg border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700"
            @click="emit('update:visible', false)"
          >
            <x :size="16" aria-hidden="true" />
          </button>
        </el-tooltip>
      </div>
    </header>

    <!-- 主体内容区 -->
    <div class="relative flex min-h-0 flex-1 flex-col">
      <!-- 未配置 API Key 引导卡片 -->
      <div
        v-if="hasApiKey === false"
        class="flex flex-1 flex-col items-center justify-center px-6 py-10 text-center"
      >
        <div class="flex h-12 w-12 items-center justify-center rounded-2xl border border-amber-200 bg-amber-50 text-amber-600">
          <key-round :size="22" aria-hidden="true" />
        </div>
        <h4 class="mt-3.5 text-sm font-bold text-slate-800">尚未配置 DeepSeek API Key</h4>
        <p class="mt-1.5 max-w-xs text-xs leading-relaxed text-slate-500">
          组卷 AI 命题助手由您的个人 DeepSeek API Key 驱动。密钥将在服务端经 AES-256-GCM 加密存储，绝不透传给第三方。
        </p>
        <div class="mt-4 flex items-center gap-2">
          <el-button type="primary" size="small" @click="showApiSettingsDialog = true">
            前往个人中心配置 API Key
          </el-button>
          <el-button size="small" plain :loading="checkingCredential" @click="checkApiCredential">
            <span class="flex items-center gap-1">
              <refresh-cw :size="12" aria-hidden="true" /> 重新检测
            </span>
          </el-button>
        </div>
      </div>

      <!-- 未选择试卷空态 -->
      <div
        v-else-if="!paperId"
        class="flex flex-1 flex-col items-center justify-center px-6 py-10 text-center text-xs text-slate-500"
      >
        <deep-seek-icon :size="28" class="opacity-45" />
        <p class="mt-2 font-medium text-slate-600">请先在左侧选择或新建一份试卷</p>
        <p class="mt-1 text-slate-400">选中试卷后，AI 助手将自动同步整卷结构与多维细目表</p>
      </div>

      <!-- 加载中骨架 -->
      <div
        v-else-if="loadingSessions || loadingMessages"
        class="flex flex-1 flex-col items-center justify-center gap-2 text-xs text-slate-400"
      >
        <loader2 :size="18" class="animate-spin text-brand-500" aria-hidden="true" />
        <span>正在加载对话记录...</span>
      </div>

      <!-- 消息流滚动区 -->
      <div
        v-else
        ref="messageScrollRef"
        class="chat-scroll-area min-h-0 flex-1 overflow-y-auto overscroll-contain px-3.5 py-4"
        @scroll="handleMessagesScroll"
      >
        <!-- 空会话快捷指令 -->
        <div v-if="visibleMessages.length === 0" class="space-y-4 py-2">
          <div class="rounded-2xl border border-slate-200/80 bg-white p-4 shadow-2xs">
            <div class="flex items-center gap-2 text-sm font-bold text-slate-800">
              <deep-seek-icon :size="18" />
              <span>DeepSeek 命题助手</span>
            </div>
            <p class="mt-1.5 text-xs leading-relaxed text-slate-500">
              已就绪分析当前试卷<span v-if="paperTitle" class="font-medium text-slate-700">「{{ paperTitle }}」</span>。你可以让我诊断多维细目表、精修题目、改写情境材料、从题库换题或上传参考资料出新题。所有改题均以提案卡片确认后写时复制生效，绝不误改公共原题。
            </p>
          </div>

          <div class="space-y-2">
            <div class="px-1 text-[11px] font-semibold tracking-wide text-slate-400">
              快捷指令
            </div>
            <button
              v-for="item in EMPTY_QUICK_PROMPTS"
              :key="item.title"
              type="button"
              :disabled="streaming"
              class="block w-full cursor-pointer rounded-xl border border-slate-200/80 bg-white px-3.5 py-2.5 text-left transition-all hover:border-brand-300 hover:bg-brand-50/30 disabled:cursor-not-allowed disabled:opacity-50"
              @click="handleSendMessage({ content: item.prompt, attachments: [] })"
            >
              <div class="text-xs font-semibold text-slate-800">{{ item.title }}</div>
              <div class="mt-0.5 text-[11px] text-slate-500">{{ item.desc }}</div>
            </button>
          </div>
        </div>

        <!-- 对话消息列表 -->
        <div v-else class="space-y-4">
          <paper-chat-message-item
            v-for="msg in visibleMessages"
            :key="msg.id"
            :message="msg"
            :readonly="readonly"
            :applying-proposal-ids="applyingProposalIds"
            :dismissing-proposal-ids="dismissingProposalIds"
            :resolve-proposal-snapshot="resolveProposalSnapshot"
            @apply-proposal="handleApplyProposal"
            @dismiss-proposal="handleDismissProposal"
            @open-api-settings="showApiSettingsDialog = true"
          />
        </div>
      </div>

      <!-- 回到底部浮动按钮 -->
      <transition name="fade">
        <button
          v-if="!isNearBottom && visibleMessages.length > 0 && hasApiKey !== false"
          type="button"
          class="absolute right-4 bottom-3 z-10 inline-flex cursor-pointer items-center gap-1 rounded-full border border-slate-200 bg-white/95 px-2.5 py-1 text-[11px] font-medium text-slate-600 shadow-md backdrop-blur-xs transition-colors hover:border-brand-300 hover:text-brand-600"
          @click="scrollToBottom(true)"
        >
          <span
            v-if="streaming"
            class="inline-block h-1.5 w-1.5 animate-pulse rounded-full bg-brand-500"
            aria-hidden="true"
          ></span>
          <arrow-down :size="12" aria-hidden="true" />
          <span>回到底部</span>
        </button>
      </transition>
    </div>

    <!-- 底部输入与参考文件上传区 -->
    <paper-chat-composer
      ref="composerRef"
      :paper-id="paperId"
      :disabled="!paperId || hasApiKey === false"
      :streaming="streaming"
      :thinking-enabled="thinkingEnabled"
      :web-search-enabled="webSearchEnabled"
      :focus-context="focusContext"
      @update:thinking-enabled="(val) => (thinkingEnabled = val)"
      @update:web-search-enabled="(val) => (webSearchEnabled = val)"
      @clear-focus="emit('update:focusContext', null)"
      @send="(payload) => handleSendMessage(payload)"
      @stop="handleStopGeneration"
    />

    <!-- 原地打开个人中心 → 系统配置（DeepSeek API Key） -->
    <user-center v-model="showApiSettingsDialog" initial-tab="api" />
    </aside>
  </transition>
</template>

<style scoped lang="scss">
@media (min-width: 768px) {
  .chat-drawer-shell {
    width: var(--chat-drawer-w, 460px);
  }
}

.chat-scroll-area {
  overscroll-behavior: contain;
  scrollbar-gutter: stable;
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

.slide-right-enter-active,
.slide-right-leave-active {
  transition: transform 0.24s cubic-bezier(0.22, 1, 0.36, 1);
}

.slide-right-enter-from,
.slide-right-leave-to {
  transform: translateX(100%);
}
</style>
