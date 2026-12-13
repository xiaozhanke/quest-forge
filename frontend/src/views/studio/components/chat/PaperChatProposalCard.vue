<script setup lang="ts">
import {
  ArrowRight,
  Ban,
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  FileDiff,
  FileEdit,
  Loader2,
  PlusCircle,
  RefreshCw,
  ShieldCheck,
} from 'lucide-vue-next'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import { ContextType, DifficultyLevel, QuestionType } from '@/enums/modules/question'
import { formatCognitiveLabel, parseCoreCompetencies, parseQuestionOptions, parseScoringRubric } from '@/utils/question'
import type {
  CreateQuestionProposalPayload,
  PaperChatProposal,
  PaperChatProposalType,
  ProposalOptionsValue,
  ProposalRubricValue,
  ProposalTargetSnapshot,
  ReplaceBankCandidatePreview,
  ReplaceFromBankProposalPayload,
  UpdateGroupMaterialProposalPayload,
  UpdateQuestionProposalPayload,
} from '@/types/paper-chat'

defineOptions({
  name: 'PaperChatProposalCard',
})

const props = defineProps<{
  proposal: PaperChatProposal
  targetSnapshot?: ProposalTargetSnapshot | null
  readonly?: boolean
  applying?: boolean
  dismissing?: boolean
}>()

const emit = defineEmits<{
  (e: 'apply', proposal: PaperChatProposal): void
  (e: 'dismiss', proposal: PaperChatProposal): void
}>()

const expanded = ref(true)

const TYPE_META: Record<
  PaperChatProposalType,
  {
    label: string
    badgeClass: string
    borderClass: string
    icon: typeof FileEdit
  }
> = {
  UPDATE_QUESTION: {
    label: '精修本题',
    badgeClass: 'bg-brand-50 text-brand-700 border-brand-200/80',
    borderClass: 'border-brand-200/70',
    icon: FileEdit,
  },
  UPDATE_GROUP_MATERIAL: {
    label: '改写情境材料',
    badgeClass: 'bg-indigo-50 text-indigo-700 border-indigo-200/80',
    borderClass: 'border-indigo-200/70',
    icon: FileDiff,
  },
  CREATE_QUESTION: {
    label: '新增试题',
    badgeClass: 'bg-emerald-50 text-emerald-700 border-emerald-200/80',
    borderClass: 'border-emerald-200/70',
    icon: PlusCircle,
  },
  REPLACE_FROM_BANK: {
    label: '题库换题',
    badgeClass: 'bg-amber-50 text-amber-800 border-amber-200/80',
    borderClass: 'border-amber-200/70',
    icon: RefreshCw,
  },
}

const typeMeta = computed(() => TYPE_META[props.proposal.type] ?? TYPE_META.UPDATE_QUESTION)

/**
 * 将选项值统一格式化为可读 Markdown 文本，便于字段级 Diff 预览
 */
const formatOptionsForDisplay = (raw?: ProposalOptionsValue | null): string => {
  if (raw === undefined || raw === null) return ''
  if (typeof raw === 'string') {
    const parsed = parseQuestionOptions(raw)
    if (parsed.length > 0) {
      return parsed.map((opt) => (opt.key ? `${opt.key}. ${opt.content}` : opt.content)).join('\n')
    }
    return raw.trim()
  }
  if (Array.isArray(raw)) {
    return raw
      .map((item) => {
        if (typeof item === 'string') return item
        return item.key ? `${item.key}. ${item.content}` : item.content
      })
      .filter(Boolean)
      .join('\n')
  }
  return Object.entries(raw)
    .map(([k, v]) => `${k}. ${String(v ?? '')}`)
    .join('\n')
}

/**
 * 将采分点统一格式化为可读文本
 */
const formatRubricForDisplay = (raw?: ProposalRubricValue | null): string => {
  if (raw === undefined || raw === null) return ''
  if (typeof raw === 'string') {
    const parsed = parseScoringRubric(raw)
    if (parsed.length > 0) {
      return parsed
        .map((p) => `${p.point}${p.score != null ? `（${p.score}分）` : ''}`)
        .join('\n')
    }
    return raw.trim()
  }
  if (Array.isArray(raw)) {
    return raw
      .map((item) => {
        if (typeof item === 'string') return item
        return `${item.point}${item.score != null ? `（${item.score}分）` : ''}`
      })
      .filter(Boolean)
      .join('\n')
  }
  return ''
}

const formatDifficulty = (val?: string | null): string => {
  if (!val) return ''
  return DifficultyLevel.Map[val]?.label || val
}

const formatQuestionType = (val?: string | null): string => {
  if (!val) return ''
  return QuestionType.Map[val]?.label || val
}

const formatContextType = (val?: string | null): string => {
  if (!val) return ''
  return ContextType.Map[val]?.label || val
}

interface DiffFieldEntry {
  key: string
  label: string
  before: string
  after: string
  isMarkdown?: boolean
}

/**
 * 计算字段级 Diff 列表（涵盖精修本题、改写情境材料两类更新型提案）
 */
const diffFields = computed<DiffFieldEntry[]>(() => {
  const fields: DiffFieldEntry[] = []
  const snap = props.targetSnapshot

  if (props.proposal.type === 'UPDATE_QUESTION') {
    const p = props.proposal.payload as UpdateQuestionProposalPayload
    const orig = p.originalSnapshot
    const pushIfProvided = (
      key: string,
      label: string,
      beforeRaw: string,
      afterRaw: string | undefined | null,
      isMarkdown = true,
    ) => {
      if (afterRaw === undefined || afterRaw === null) return
      const after = afterRaw.trim()
      const before = beforeRaw.trim()
      if (!after && !before) return
      if (after === before) return
      fields.push({ key, label, before, after, isMarkdown })
    }

    pushIfProvided('localMaterial', '前置阶段性材料', snap?.localMaterial ?? '', p.localMaterial, true)
    pushIfProvided('stem', '题干', snap?.stem ?? orig?.stem ?? '', p.stem, true)

    const nextOptions = p.optionsJson ?? p.options
    if (nextOptions !== undefined && nextOptions !== null) {
      pushIfProvided(
        'options',
        '选项',
        formatOptionsForDisplay(snap?.options ?? orig?.options),
        formatOptionsForDisplay(nextOptions),
        true,
      )
    }

    pushIfProvided('answer', '参考答案', snap?.answer ?? orig?.answer ?? '', p.answer, true)

    if (p.scoringRubric !== undefined && p.scoringRubric !== null) {
      pushIfProvided(
        'scoringRubric',
        '采分点 / 评分标准',
        formatRubricForDisplay(snap?.scoringRubric ?? orig?.scoringRubric),
        formatRubricForDisplay(p.scoringRubric),
        false,
      )
    }

    pushIfProvided('analysis', '解析', snap?.analysis ?? orig?.analysis ?? '', p.analysis, true)

    if (p.difficultyLevel) {
      pushIfProvided(
        'difficultyLevel',
        '难度等级',
        formatDifficulty(snap?.difficultyLevel),
        formatDifficulty(p.difficultyLevel),
        false,
      )
    }
    if (p.cognitiveLevel) {
      pushIfProvided(
        'cognitiveLevel',
        '认知水平',
        snap?.cognitiveLevel ? formatCognitiveLabel(snap.cognitiveLevel) : '',
        formatCognitiveLabel(p.cognitiveLevel),
        false,
      )
    }
    if (Array.isArray(p.knowledgePointNames) && p.knowledgePointNames.length > 0) {
      pushIfProvided(
        'knowledgePointNames',
        '知识点',
        (snap?.knowledgePointNames ?? []).join('、'),
        p.knowledgePointNames.join('、'),
        false,
      )
    }
    if (p.coreCompetencies !== undefined && p.coreCompetencies !== null) {
      const nextComp = parseCoreCompetencies(p.coreCompetencies)
      if (nextComp.length > 0) {
        pushIfProvided(
          'coreCompetencies',
          '核心素养',
          (snap?.coreCompetencies ?? []).join('、'),
          nextComp.join('、'),
          false,
        )
      }
    }
  } else if (props.proposal.type === 'UPDATE_GROUP_MATERIAL') {
    const p = props.proposal.payload as UpdateGroupMaterialProposalPayload
    const beforeTitle = (snap?.groupTitle ?? p.originalTitle ?? '').trim()
    const beforeMaterial = (snap?.sharedMaterial ?? p.originalSharedMaterial ?? '').trim()
    if (p.overrideTitle && p.overrideTitle.trim() !== beforeTitle) {
      fields.push({
        key: 'overrideTitle',
        label: '题组标题（仅本卷覆写）',
        before: beforeTitle,
        after: p.overrideTitle.trim(),
        isMarkdown: false,
      })
    }
    if (p.overrideSharedMaterial && p.overrideSharedMaterial.trim() !== beforeMaterial) {
      fields.push({
        key: 'overrideSharedMaterial',
        label: '开篇情境材料（仅本卷覆写）',
        before: beforeMaterial,
        after: p.overrideSharedMaterial.trim(),
        isMarkdown: true,
      })
    }
  }

  return fields
})

const createPayload = computed<CreateQuestionProposalPayload | null>(() => {
  if (props.proposal.type !== 'CREATE_QUESTION') return null
  return props.proposal.payload as CreateQuestionProposalPayload
})

const replacePayload = computed<ReplaceFromBankProposalPayload | null>(() => {
  if (props.proposal.type !== 'REPLACE_FROM_BANK') return null
  return props.proposal.payload as ReplaceFromBankProposalPayload
})

const replaceCandidateObj = computed<ReplaceBankCandidatePreview | null>(() => {
  const preview = replacePayload.value?.candidatePreview
  if (preview && typeof preview === 'object') {
    return preview
  }
  return null
})

const replaceCandidateText = computed(() => {
  const p = replacePayload.value
  if (!p) return ''
  if (typeof p.candidatePreview === 'string' && p.candidatePreview.trim()) {
    return p.candidatePreview.trim()
  }
  if (replaceCandidateObj.value) {
    const obj = replaceCandidateObj.value
    if (obj.stemPreview?.trim()) return obj.stemPreview.trim()
    if (obj.sharedMaterialPreview?.trim()) {
      return obj.title?.trim()
        ? `**${obj.title.trim()}**\n\n${obj.sharedMaterialPreview.trim()}`
        : obj.sharedMaterialPreview.trim()
    }
    return obj.title?.trim() || ''
  }
  return p.candidateTitle || ''
})

const summaryText = computed(() => {
  if (props.proposal.summary?.trim()) return props.proposal.summary.trim()
  const payloadSummary = props.proposal.payload?.summary
  if (typeof payloadSummary === 'string' && payloadSummary.trim()) return payloadSummary.trim()
  const payloadReason = props.proposal.payload?.reason
  if (typeof payloadReason === 'string' && payloadReason.trim()) return payloadReason.trim()
  return `${typeMeta.value.label}变更提案`
})

const formatScalarPayloadField = (val: unknown): string => {
  if (typeof val === 'string') return val.trim()
  if (typeof val === 'number') return String(val)
  return ''
}

const targetLabel = computed(() => {
  if (props.targetSnapshot?.displayLabel) return props.targetSnapshot.displayLabel
  const p = props.proposal.payload
  if (props.proposal.type === 'CREATE_QUESTION') {
    if (props.targetSnapshot?.sectionName) return `插入至：${props.targetSnapshot.sectionName}`
    const afterNo = formatScalarPayloadField(p.insertAfterDisplayNo)
    if (afterNo) return `插入在第 ${afterNo} 题后`
    return '新增至当前试卷'
  }
  const subId = formatScalarPayloadField(p.targetSubQuestionId)
  if (subId) return `目标子问 #${subId}`
  const itemId = formatScalarPayloadField(p.targetPaperItemId)
  if (itemId) return `目标题项 #${itemId}`
  return ''
})

const isPending = computed(() => props.proposal.status === 'PENDING')
const isCopyOnWriteProtected = computed(
  () => props.proposal.type === 'UPDATE_QUESTION' || props.proposal.type === 'UPDATE_GROUP_MATERIAL',
)
</script>

<template>
  <section
    class="mt-2.5 overflow-hidden rounded-xl border bg-white shadow-2xs transition-colors"
    :class="[
      proposal.status === 'APPLIED'
        ? 'border-emerald-200/90 bg-emerald-50/15'
        : proposal.status === 'DISMISSED'
          ? 'border-slate-200/80 opacity-75'
          : typeMeta.borderClass,
    ]"
  >
    <!-- 卡片头部：类型徽标 + 摘要 + 状态徽标 + 折叠开关 -->
    <div class="flex items-start justify-between gap-2 border-b border-slate-100 bg-slate-50/70 px-3 py-2.5">
      <div class="min-w-0 flex-1 space-y-1">
        <div class="flex flex-wrap items-center gap-1.5">
          <span
            class="inline-flex items-center gap-1 rounded-md border px-1.5 py-0.5 text-[11px] font-semibold"
            :class="typeMeta.badgeClass"
          >
            <component :is="typeMeta.icon" :size="12" aria-hidden="true" />
            <span>{{ typeMeta.label }}</span>
          </span>

          <span
            v-if="targetLabel"
            class="max-w-full truncate rounded-md bg-white px-1.5 py-0.5 text-[11px] text-slate-500 ring-1 ring-slate-200/80"
          >
            {{ targetLabel }}
          </span>

          <span
            v-if="proposal.status === 'APPLIED'"
            class="inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2 py-0.5 text-[11px] font-semibold text-emerald-700"
          >
            <check-circle2 :size="11" aria-hidden="true" />
            <span>已应用到本卷</span>
          </span>
          <span
            v-else-if="proposal.status === 'DISMISSED'"
            class="inline-flex items-center gap-1 rounded-full bg-slate-200/80 px-2 py-0.5 text-[11px] font-medium text-slate-600"
          >
            <ban :size="11" aria-hidden="true" />
            <span>已忽略</span>
          </span>
        </div>

        <p class="text-xs leading-relaxed font-medium text-slate-800">
          {{ summaryText }}
        </p>
      </div>

      <button
        type="button"
        :aria-expanded="expanded"
        :title="expanded ? '收起提案详情' : '展开提案详情'"
        class="flex h-6 w-6 shrink-0 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-200/70 hover:text-slate-700"
        @click="expanded = !expanded"
      >
        <chevron-up v-if="expanded" :size="14" aria-hidden="true" />
        <chevron-down v-else :size="14" aria-hidden="true" />
      </button>
    </div>

    <!-- 卡片主体：字段级 Diff 或新增/换题预览 -->
    <div v-if="expanded" class="space-y-2.5 px-3 py-2.5 text-xs">
      <!-- 1. 更新型提案（精修本题 / 改写情境材料）字段级 Diff -->
      <template v-if="proposal.type === 'UPDATE_QUESTION' || proposal.type === 'UPDATE_GROUP_MATERIAL'">
        <div v-if="diffFields.length > 0" class="space-y-2">
          <div
            v-for="field in diffFields"
            :key="field.key"
            class="overflow-hidden rounded-lg border border-slate-200/80"
          >
            <div class="border-b border-slate-100 bg-slate-50/80 px-2.5 py-1 text-[11px] font-semibold text-slate-600">
              {{ field.label }}
            </div>

            <!-- 变更前 -->
            <div v-if="field.before" class="border-b border-rose-100/80 bg-rose-50/45 px-2.5 py-1.5">
              <div class="mb-0.5 text-[10px] font-semibold tracking-wide text-rose-600">原内容</div>
              <div v-if="field.isMarkdown" class="proposal-diff-prose text-slate-600">
                <markdown-render :content="field.before" />
              </div>
              <p v-else class="whitespace-pre-wrap text-slate-600 line-through decoration-rose-400/70">
                {{ field.before }}
              </p>
            </div>

            <!-- 变更后 -->
            <div class="bg-emerald-50/45 px-2.5 py-1.5">
              <div class="mb-0.5 text-[10px] font-semibold tracking-wide text-emerald-700">
                {{ field.before ? '修改为' : '补充为' }}
              </div>
              <div v-if="field.isMarkdown" class="proposal-diff-prose text-slate-800">
                <markdown-render :content="field.after" />
              </div>
              <p v-else class="whitespace-pre-wrap font-medium text-slate-800">
                {{ field.after }}
              </p>
            </div>
          </div>
        </div>
        <p v-else class="rounded-lg bg-slate-50 px-2.5 py-2 text-slate-500">
          该提案字段与当前画布内容一致或未提供可预览文本差异。
        </p>
      </template>

      <!-- 2. 新增试题预览 -->
      <template v-else-if="proposal.type === 'CREATE_QUESTION' && createPayload">
        <div class="flex flex-wrap items-center gap-1.5 text-[11px] text-slate-600">
          <span v-if="createPayload.questionType" class="rounded bg-slate-100 px-1.5 py-0.5 font-medium">
            {{ formatQuestionType(createPayload.questionType) }}
          </span>
          <span v-if="createPayload.score != null" class="rounded bg-slate-100 px-1.5 py-0.5 font-mono tabular-nums">
            {{ createPayload.score }} 分
          </span>
          <span v-if="createPayload.difficultyLevel" class="rounded bg-slate-100 px-1.5 py-0.5">
            {{ formatDifficulty(createPayload.difficultyLevel) }}
          </span>
          <span v-if="createPayload.cognitiveLevel" class="rounded bg-slate-100 px-1.5 py-0.5">
            {{ formatCognitiveLabel(createPayload.cognitiveLevel) }}
          </span>
        </div>

        <div
          v-if="createPayload.localMaterial"
          class="rounded-lg border border-slate-200/80 bg-slate-50/50 px-2.5 py-1.5"
        >
          <div class="mb-0.5 text-[10px] font-semibold text-slate-500">前置材料</div>
          <div class="proposal-diff-prose">
            <markdown-render :content="createPayload.localMaterial" />
          </div>
        </div>

        <div v-if="createPayload.stem" class="rounded-lg border border-emerald-200/70 bg-emerald-50/35 px-2.5 py-2">
          <div class="mb-0.5 text-[10px] font-semibold text-emerald-700">新题干</div>
          <div class="proposal-diff-prose">
            <markdown-render :content="createPayload.stem" />
          </div>
          <div
            v-if="formatOptionsForDisplay(createPayload.options)"
            class="proposal-diff-prose mt-1.5 border-t border-emerald-200/50 pt-1.5 text-slate-700"
          >
            <markdown-render :content="formatOptionsForDisplay(createPayload.options)" />
          </div>
        </div>

        <div
          v-if="createPayload.answer || createPayload.analysis || createPayload.scoringRubric"
          class="space-y-1.5 rounded-lg border border-slate-200/80 bg-slate-50/60 px-2.5 py-2"
        >
          <div v-if="createPayload.answer">
            <span class="font-semibold text-slate-600">参考答案：</span>
            <div class="proposal-diff-prose mt-0.5">
              <markdown-render :content="createPayload.answer" />
            </div>
          </div>
          <div v-if="formatRubricForDisplay(createPayload.scoringRubric)">
            <span class="font-semibold text-slate-600">采分点：</span>
            <p class="mt-0.5 whitespace-pre-wrap text-slate-700">
              {{ formatRubricForDisplay(createPayload.scoringRubric) }}
            </p>
          </div>
          <div v-if="createPayload.analysis">
            <span class="font-semibold text-slate-600">解析：</span>
            <div class="proposal-diff-prose mt-0.5 text-slate-600">
              <markdown-render :content="createPayload.analysis" />
            </div>
          </div>
        </div>

        <div
          v-if="
            (createPayload.knowledgePointNames && createPayload.knowledgePointNames.length > 0) ||
            parseCoreCompetencies(createPayload.coreCompetencies).length > 0
          "
          class="flex flex-wrap gap-1"
        >
          <span
            v-for="kp in createPayload.knowledgePointNames || []"
            :key="`kp-${kp}`"
            class="rounded bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-600"
          >
            {{ kp }}
          </span>
          <span
            v-for="comp in parseCoreCompetencies(createPayload.coreCompetencies)"
            :key="`comp-${comp}`"
            class="rounded bg-brand-50 px-1.5 py-0.5 text-[11px] text-brand-700"
          >
            {{ comp }}
          </span>
        </div>
      </template>

      <!-- 3. 题库换题预览 -->
      <template v-else-if="proposal.type === 'REPLACE_FROM_BANK' && replacePayload">
        <div class="rounded-lg border border-amber-200/70 bg-amber-50/35 p-2.5">
          <div class="flex flex-wrap items-center gap-1.5 text-[11px] font-medium text-slate-700">
            <span class="rounded bg-white px-1.5 py-0.5 ring-1 ring-slate-200/80">
              {{ targetLabel || '当前题位' }}
            </span>
            <arrow-right :size="12" class="text-amber-600" aria-hidden="true" />
            <span class="rounded bg-amber-100/80 px-1.5 py-0.5 font-mono text-amber-900">
              {{
                replacePayload.candidateGroupId
                  ? `题库题组 #${String(replacePayload.candidateGroupId)}`
                  : `题库母题 #${String(replacePayload.candidateQuestionId ?? '-')}`
              }}
            </span>
          </div>
          <p v-if="replacePayload.reason" class="mt-1.5 text-xs leading-relaxed text-slate-700">
            <span class="font-semibold text-slate-600">推荐理由：</span>{{ replacePayload.reason }}
          </p>
          <div
            v-if="replaceCandidateObj"
            class="mt-1.5 flex flex-wrap items-center gap-1 text-[11px] text-slate-600"
          >
            <span
              v-if="replaceCandidateObj.questionType"
              class="rounded bg-white px-1.5 py-0.5 ring-1 ring-amber-200/80"
            >
              {{ formatQuestionType(replaceCandidateObj.questionType) }}
            </span>
            <span
              v-if="replaceCandidateObj.subQuestionCount != null"
              class="rounded bg-white px-1.5 py-0.5 ring-1 ring-amber-200/80 tabular-nums"
            >
              {{ replaceCandidateObj.subQuestionCount }} 问
            </span>
            <span
              v-if="replaceCandidateObj.difficultyLevel"
              class="rounded bg-white px-1.5 py-0.5 ring-1 ring-amber-200/80"
            >
              {{ formatDifficulty(replaceCandidateObj.difficultyLevel) }}
            </span>
            <span
              v-if="replaceCandidateObj.cognitiveLevel"
              class="rounded bg-white px-1.5 py-0.5 ring-1 ring-amber-200/80"
            >
              {{ formatCognitiveLabel(replaceCandidateObj.cognitiveLevel) }}
            </span>
            <span
              v-if="replaceCandidateObj.contextType"
              class="rounded bg-white px-1.5 py-0.5 ring-1 ring-amber-200/80"
            >
              {{ formatContextType(replaceCandidateObj.contextType) }}
            </span>
          </div>
          <div
            v-if="replaceCandidateText"
            class="proposal-diff-prose mt-1.5 rounded border border-amber-200/60 bg-white/80 px-2 py-1.5 text-slate-700"
          >
            <markdown-render :content="replaceCandidateText" />
          </div>
          <div
            v-if="replaceCandidateObj?.knowledgePointNames?.length"
            class="mt-1.5 flex flex-wrap gap-1"
          >
            <span
              v-for="kp in replaceCandidateObj.knowledgePointNames"
              :key="kp"
              class="rounded bg-white/90 px-1.5 py-0.5 text-[10px] text-slate-600 ring-1 ring-slate-200/70"
            >
              {{ kp }}
            </span>
          </div>
        </div>
      </template>
    </div>

    <!-- 卡片底部操作区 -->
    <div
      class="flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 bg-slate-50/40 px-3 py-2"
    >
      <span
        v-if="isCopyOnWriteProtected"
        class="inline-flex items-center gap-1 text-[11px] text-slate-400"
        title="点击应用后将在本卷通过写时复制生成派生副本，原公共题库与历史试卷不受影响"
      >
        <shield-check :size="12" class="text-emerald-600/80" aria-hidden="true" />
        <span>仅生效于本卷（写时复制）</span>
      </span>
      <span v-else class="text-[11px] text-slate-400">
        {{ proposal.type === 'CREATE_QUESTION' ? '将创建个人草稿新题并加入本卷' : '直接替换为所选题库试题' }}
      </span>

      <div v-if="isPending" class="flex items-center gap-1.5">
        <button
          type="button"
          :disabled="applying || dismissing"
          class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-600 transition-colors hover:border-slate-300 hover:bg-slate-50 hover:text-slate-800 disabled:cursor-not-allowed disabled:opacity-50"
          @click="emit('dismiss', proposal)"
        >
          <loader2 v-if="dismissing" :size="12" class="animate-spin" aria-hidden="true" />
          <span>忽略</span>
        </button>

        <el-tooltip
          :disabled="!readonly"
          content="当前试卷为只读归档卷，请先点击顶部「另存为新组卷」后再应用 AI 提案"
          placement="top"
        >
          <button
            type="button"
            :disabled="readonly || applying || dismissing"
            class="inline-flex cursor-pointer items-center gap-1 rounded-lg border-none bg-brand-600 px-2.5 py-1 text-xs font-medium text-white shadow-2xs transition-colors hover:bg-brand-700 disabled:cursor-not-allowed disabled:opacity-50"
            @click="emit('apply', proposal)"
          >
            <loader2 v-if="applying" :size="12" class="animate-spin" aria-hidden="true" />
            <check v-else :size="12" aria-hidden="true" />
            <span>{{ applying ? '应用中...' : '应用到本卷' }}</span>
          </button>
        </el-tooltip>
      </div>
    </div>
  </section>
</template>

<style scoped lang="scss">
.proposal-diff-prose {
  overflow-x: auto;

  :deep(.prose) {
    max-width: none;
    font-size: 0.75rem;
    line-height: 1.6;
    color: inherit;

    p {
      margin-top: 0;
      margin-bottom: 0.35rem;

      &:last-child {
        margin-bottom: 0;
      }
    }

    img {
      max-height: 160px;
      margin: 0.35rem 0;
      border-radius: 0.375rem;
    }
  }
}
</style>
