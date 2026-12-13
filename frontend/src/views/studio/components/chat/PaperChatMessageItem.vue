<script setup lang="ts">
import {
  AlertCircle,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  ExternalLink,
  FileText,
  Globe,
  Loader2,
  Paperclip,
  Target,
  Wrench,
} from 'lucide-vue-next'
import DeepSeekIcon from '@/components/common/DeepSeekIcon.vue'
import DeepThinkIcon from '@/components/common/DeepThinkIcon.vue'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import PaperChatProposalCard from './PaperChatProposalCard.vue'
import type {
  PaperChatMessage,
  PaperChatProposal,
  ProposalTargetSnapshot,
} from '@/types/paper-chat'

defineOptions({
  name: 'PaperChatMessageItem',
})

const props = defineProps<{
  message: PaperChatMessage
  readonly?: boolean
  applyingProposalIds?: Set<string>
  dismissingProposalIds?: Set<string>
  resolveProposalSnapshot?: (proposal: PaperChatProposal) => ProposalTargetSnapshot | null
}>()

const emit = defineEmits<{
  (e: 'applyProposal', payload: { messageId: string; proposal: PaperChatProposal }): void
  (e: 'dismissProposal', payload: { messageId: string; proposal: PaperChatProposal }): void
  (e: 'openApiSettings'): void
}>()

// 思考过程折叠态：流式仅在思考阶段默认展开，正文输出后自动收起（用户手动点开后尊重用户选择）
const userToggledReasoning = ref(false)
const reasoningOpen = ref(Boolean(props.message.streaming && props.message.reasoningContent && !props.message.content))

watch(
  () => [props.message.streaming, Boolean(props.message.reasoningContent), Boolean(props.message.content)] as const,
  ([streaming, hasReasoning, hasContent]) => {
    if (userToggledReasoning.value) return
    if (streaming && hasReasoning && !hasContent) {
      reasoningOpen.value = true
    } else if (hasContent) {
      reasoningOpen.value = false
    }
  },
)

const toggleReasoning = () => {
  userToggledReasoning.value = true
  reasoningOpen.value = !reasoningOpen.value
}

const isThinkingPhase = computed(
  () => Boolean(props.message.streaming && props.message.reasoningContent && !props.message.content),
)

const isWaitingFirstToken = computed(
  () =>
    Boolean(
      props.message.streaming &&
        !props.message.content &&
        !props.message.reasoningContent &&
        (!props.message.toolSteps || props.message.toolSteps.length === 0) &&
        (!props.message.proposals || props.message.proposals.length === 0),
    ),
)

const focusBadgeText = computed(() => {
  const fc = props.message.focusContext
  if (!fc) return ''
  if (fc.label) return fc.label
  if (fc.displayNo) {
    return fc.title ? `第 ${fc.displayNo} 题 · ${fc.title}` : `第 ${fc.displayNo} 题`
  }
  return fc.title || (fc.itemType === 'GROUP' ? '聚焦情境题组' : '聚焦试题')
})

const formatFileSize = (bytes: number): string => {
  if (!Number.isFinite(bytes) || bytes <= 0) return ''
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

const formatCompactTokens = (val?: number): string => {
  if (val === undefined || val === null || !Number.isFinite(val)) return '0'
  if (val >= 1000) return `${(val / 1000).toFixed(1)}k`
  return String(val)
}

const extractHostname = (url: string): string => {
  try {
    return new URL(url).hostname.replace(/^www\./, '')
  } catch {
    return url
  }
}

const isToolRunning = (status: string) => {
  const lower = status.toLowerCase()
  return lower === 'running' || lower === 'pending' || lower === 'in_progress'
}

const isToolError = (status: string) => {
  const lower = status.toLowerCase()
  return lower === 'error' || lower === 'failed'
}

const isWebTool = (tool: string) => tool.includes('web_search') || tool.includes('read_url')

const usageSummary = computed(() => {
  const u = props.message.usage
  if (!u) return null
  const prompt = u.promptTokens ?? ((u.cacheHitTokens ?? 0) + (u.cacheMissTokens ?? 0) || undefined)
  const hit = u.cacheHitTokens
  const completion = u.completionTokens
  const hitRate =
    prompt && prompt > 0 && hit !== undefined && hit >= 0 ? Math.min(100, Math.round((hit / prompt) * 100)) : null

  const parts: string[] = []
  if (prompt !== undefined) {
    parts.push(
      hitRate !== null && hitRate > 0
        ? `输入 ${formatCompactTokens(prompt)}（缓存命中 ${hitRate}%）`
        : `输入 ${formatCompactTokens(prompt)}`,
    )
  }
  if (completion !== undefined) {
    parts.push(`输出 ${formatCompactTokens(completion)}`)
  }
  if (parts.length === 0 && u.totalTokens !== undefined) {
    parts.push(`总计 ${formatCompactTokens(u.totalTokens)} tokens`)
  }
  return parts.length > 0 ? parts.join(' · ') : null
})

const isApiKeyError = computed(() => {
  const msg = props.message.errorMessage ?? ''
  return /api\s*key|密钥|未配置|余额|401|402/i.test(msg)
})
</script>

<template>
  <!-- 用户消息 -->
  <div v-if="message.role === 'user'" class="flex justify-end">
    <div class="max-w-[88%] space-y-1.5">
      <!-- 聚焦题位 + 附件胶囊 -->
      <div
        v-if="focusBadgeText || (message.attachments && message.attachments.length > 0)"
        class="flex flex-wrap justify-end gap-1.5"
      >
        <span
          v-if="focusBadgeText"
          class="inline-flex max-w-full items-center gap-1 rounded-full border border-brand-200 bg-brand-50/80 px-2.5 py-0.5 text-[11px] font-medium text-brand-700"
        >
          <target :size="11" class="shrink-0" aria-hidden="true" />
          <span class="truncate">{{ focusBadgeText }}</span>
        </span>
        <span
          v-for="att in message.attachments || []"
          :key="att.id"
          class="inline-flex max-w-full items-center gap-1 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-[11px] text-slate-600 shadow-2xs"
          :title="`${att.originalFilename}${att.fileSize ? ` (${formatFileSize(att.fileSize)})` : ''}`"
        >
          <paperclip :size="11" class="shrink-0 text-slate-400" aria-hidden="true" />
          <span class="max-w-[160px] truncate">{{ att.originalFilename }}</span>
          <span v-if="att.fileSize" class="shrink-0 font-mono text-[10px] text-slate-400 tabular-nums">
            {{ formatFileSize(att.fileSize) }}
          </span>
        </span>
      </div>

      <!-- 用户气泡正文 -->
      <div
        class="rounded-2xl rounded-tr-sm bg-brand-600 px-3.5 py-2.5 text-[13px] leading-relaxed whitespace-pre-wrap text-white shadow-2xs"
      >
        {{ message.content }}
      </div>
    </div>
  </div>

  <!-- 助手消息 -->
  <div v-else-if="message.role === 'assistant'" class="flex items-start gap-2.5">
    <div
      class="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-xl border border-[#4D6BFE]/25 bg-[#4D6BFE]/8 shadow-2xs"
      aria-hidden="true"
    >
      <deep-seek-icon :size="16" />
    </div>

    <div class="min-w-0 flex-1 space-y-2">
      <!-- 1. 折叠式思考过程 -->
      <div
        v-if="message.reasoningContent"
        class="overflow-hidden rounded-xl border border-slate-200/80 bg-slate-50/75"
      >
        <button
          type="button"
          :aria-expanded="reasoningOpen"
          class="flex w-full cursor-pointer items-center justify-between gap-2 border-none bg-transparent px-3 py-1.5 text-left text-xs text-slate-600 transition-colors hover:bg-slate-100/80"
          @click="toggleReasoning"
        >
          <span class="flex items-center gap-1.5 font-medium">
            <deep-think-icon :size="14" class="text-[#4D6BFE]" />
            <span v-if="isThinkingPhase" class="flex items-center gap-1.5">
              <span>深度思考中</span>
              <span class="inline-block h-1.5 w-1.5 animate-pulse rounded-full bg-indigo-500"></span>
            </span>
            <span v-else class="tabular-nums">
              已深度思考（{{ message.reasoningContent.length }} 字）
            </span>
          </span>
          <chevron-down v-if="reasoningOpen" :size="14" class="shrink-0 text-slate-400" aria-hidden="true" />
          <chevron-right v-else :size="14" class="shrink-0 text-slate-400" aria-hidden="true" />
        </button>

        <div
          v-if="reasoningOpen"
          class="max-h-56 overflow-y-auto border-t border-slate-200/70 px-3 py-2 text-xs leading-relaxed whitespace-pre-wrap text-slate-500"
        >
          {{ message.reasoningContent }}
        </div>
      </div>

      <!-- 2. 工具执行进度条（细目表查询 / 题库检索 / 联网搜索 / 生成提案） -->
      <div v-if="message.toolSteps && message.toolSteps.length > 0" class="space-y-1">
        <div
          v-for="(step, sIdx) in message.toolSteps"
          :key="`${step.tool}-${sIdx}`"
          class="flex items-center gap-2 rounded-lg border px-2.5 py-1.5 text-xs transition-colors"
          :class="
            isToolError(step.status)
              ? 'border-rose-200/80 bg-rose-50/60 text-rose-700'
              : isToolRunning(step.status)
                ? 'border-brand-200/70 bg-brand-50/50 text-brand-700'
                : 'border-slate-200/70 bg-slate-50/70 text-slate-600'
          "
        >
          <loader2
            v-if="isToolRunning(step.status)"
            :size="13"
            class="shrink-0 animate-spin text-brand-600"
            aria-hidden="true"
          />
          <alert-circle
            v-else-if="isToolError(step.status)"
            :size="13"
            class="shrink-0 text-rose-500"
            aria-hidden="true"
          />
          <check-circle2 v-else :size="13" class="shrink-0 text-emerald-600" aria-hidden="true" />

          <globe v-if="isWebTool(step.tool)" :size="12" class="shrink-0 opacity-75" aria-hidden="true" />
          <wrench v-else :size="12" class="shrink-0 opacity-75" aria-hidden="true" />

          <span class="min-w-0 flex-1 truncate font-medium">{{ step.label || step.tool }}</span>
          <span v-if="step.summary" class="shrink-0 text-[11px] opacity-75">{{ step.summary }}</span>
        </div>
      </div>

      <!-- 3. 首次响应等待态 -->
      <div
        v-if="isWaitingFirstToken"
        class="inline-flex items-center gap-2 rounded-2xl rounded-tl-sm border border-slate-200/80 bg-white px-3.5 py-2.5 text-xs text-slate-500 shadow-2xs"
      >
        <loader2 :size="13" class="animate-spin text-brand-600" aria-hidden="true" />
        <span>正在阅读当前试卷并组织思路...</span>
      </div>

      <!-- 4. 正文内容（复用 MarkdownRender 渲染正文、LaTeX 公式与表格） -->
      <div
        v-if="message.content"
        class="rounded-2xl rounded-tl-sm border border-slate-200/80 bg-white px-3.5 py-2.5 shadow-2xs"
      >
        <div class="chat-assistant-prose">
          <markdown-render :content="message.content" />
        </div>
        <span
          v-if="message.streaming"
          class="mt-1 inline-block h-3.5 w-1.5 animate-pulse rounded-xs bg-brand-500 align-middle"
          aria-hidden="true"
        ></span>
      </div>

      <!-- 5. 异常错误提示块 -->
      <div
        v-if="message.errorMessage"
        class="flex flex-col gap-2 rounded-xl border border-rose-200 bg-rose-50/80 px-3 py-2.5 text-xs text-rose-700"
      >
        <div class="flex items-start gap-2">
          <alert-circle :size="14" class="mt-0.5 shrink-0" aria-hidden="true" />
          <span class="leading-relaxed">{{ message.errorMessage }}</span>
        </div>
        <div v-if="isApiKeyError" class="pl-5">
          <button
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-rose-300 bg-white px-2.5 py-1 text-[11px] font-medium text-rose-700 transition-colors hover:bg-rose-50"
            @click="emit('openApiSettings')"
          >
            前往个人中心检查 API Key 与余额
          </button>
        </div>
      </div>

      <!-- 6. 联网引用来源胶囊 -->
      <div v-if="message.citations && message.citations.length > 0" class="space-y-1">
        <div class="flex items-center gap-1 text-[11px] font-medium text-slate-400">
          <globe :size="11" aria-hidden="true" />
          <span>参考来源 ({{ message.citations.length }})</span>
        </div>
        <div class="flex flex-wrap gap-1.5">
          <a
            v-for="(cit, cIdx) in message.citations"
            :key="`${cit.url}-${cIdx}`"
            :href="cit.url"
            target="_blank"
            rel="noopener noreferrer"
            :title="cit.snippet || cit.title || cit.url"
            class="inline-flex max-w-[240px] items-center gap-1 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-[11px] text-slate-600 no-underline transition-colors hover:border-brand-300 hover:bg-brand-50/50 hover:text-brand-700"
          >
            <file-text :size="11" class="shrink-0 text-slate-400" aria-hidden="true" />
            <span class="truncate">{{ cit.title || extractHostname(cit.url) }}</span>
            <external-link :size="10" class="shrink-0 opacity-60" aria-hidden="true" />
          </a>
        </div>
      </div>

      <!-- 7. AI 结构化变更提案卡片（支持多张） -->
      <div v-if="message.proposals && message.proposals.length > 0" class="space-y-2">
        <paper-chat-proposal-card
          v-for="proposal in message.proposals"
          :key="proposal.proposalId"
          :proposal="proposal"
          :target-snapshot="resolveProposalSnapshot ? resolveProposalSnapshot(proposal) : null"
          :readonly="readonly"
          :applying="applyingProposalIds?.has(proposal.proposalId)"
          :dismissing="dismissingProposalIds?.has(proposal.proposalId)"
          @apply="(p) => emit('applyProposal', { messageId: message.id, proposal: p })"
          @dismiss="(p) => emit('dismissProposal', { messageId: message.id, proposal: p })"
        />
      </div>

      <!-- 8. Token 与前缀缓存命中统计小字 -->
      <div
        v-if="usageSummary && !message.streaming"
        class="flex items-center gap-1.5 px-1 text-[11px] text-slate-400 tabular-nums"
        :title="`Prompt: ${message.usage?.promptTokens ?? '-'} / Cache Hit: ${message.usage?.cacheHitTokens ?? '-'} / Completion: ${message.usage?.completionTokens ?? '-'}`"
      >
        <span>{{ usageSummary }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.chat-assistant-prose {
  overflow-x: auto;

  :deep(.prose) {
    max-width: none;
    font-size: 0.8125rem;
    line-height: 1.65;
    color: var(--color-slate-800);

    p {
      margin-top: 0;
      margin-bottom: 0.5rem;

      &:last-child {
        margin-bottom: 0;
      }
    }

    ul,
    ol {
      margin-top: 0.35rem;
      margin-bottom: 0.5rem;
      padding-left: 1.25rem;
    }

    pre {
      margin: 0.5rem 0;
      padding: 0.65rem 0.75rem;
      font-size: 0.75rem;
      border-radius: 0.5rem;
      background-color: var(--color-slate-900);
      color: var(--color-slate-100);
      overflow-x: auto;
    }

    table {
      display: table;
      width: 100%;
      margin: 0.5rem 0;
      font-size: 0.75rem;
      border-collapse: collapse;
      border: 1px solid var(--color-slate-200);
    }

    th,
    td {
      padding: 0.3rem 0.5rem;
      border: 1px solid var(--color-slate-200);
    }

    th {
      background-color: var(--color-slate-50);
      font-weight: 600;
    }
  }
}
</style>
