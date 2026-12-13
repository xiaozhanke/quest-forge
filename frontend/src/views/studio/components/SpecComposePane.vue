<script setup lang="ts">
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import {
  Activity,
  AlertTriangle,
  ArrowDown,
  ArrowRight,
  ArrowUp,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  Copy,
  Download,
  Eye,
  EyeOff,
  FileCheck,
  FilePlus2,
  FileSearch,
  FileSpreadsheet,
  FileText,
  Layers,
  List,
  ListPlus,
  Loader2,
  Lock,
  MoreVertical,
  Pencil,
  Plus,
  RotateCcw,
  Save,
  ShoppingBag,
  SquarePen,
  TableProperties,
  Trash2,
  X,
} from 'lucide-vue-next'
import {
  clonePaper,
  createPaper,
  exportPaperDocument,
  getPaper,
  getPaperItems,
  getPaperPage,
  savePaperItems,
} from '@/api/paper'
import { getPaperSpecification } from '@/api/blueprint'
import {
  createQuestionV2,
  getQuestionGroup,
  getQuestionGroupUsage,
  getQuestionUsage,
  getQuestionV2,
  updateQuestionGroup,
  updateQuestionV2,
} from '@/api/question-bank'
import {
  computeGroupMaterialBaseHash,
  computeQuestionBaseHash,
  normalizeEntityId,
  updatePaperChatProposalStatus,
} from '@/api/paper-chat'
import { getRegionTree } from '@/api/system'
import { usePaperStore, type PaperBasketItem } from '@/stores/paper'
import DeepSeekIcon from '@/components/common/DeepSeekIcon.vue'
import PageEmptyState from '@/components/common/PageEmptyState.vue'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import PaperDetail from '@/views/paper/PaperDetail.vue'
import QuestionDetailDialog from '@/views/bank/QuestionDetailDialog.vue'
import CreatePaperDialog from './CreatePaperDialog.vue'
import ManualQuestionDialog from './ManualQuestionDialog.vue'
import MaterialEditDialog from './MaterialEditDialog.vue'
import PaperCanvasHeader from './PaperCanvasHeader.vue'
import PaperChatDrawer from './chat/PaperChatDrawer.vue'
import { Subject } from '@/enums/modules/common'
import { PaperType } from '@/enums/modules/paper'
import { DifficultyLevel, QuestionType } from '@/enums/modules/question'
import type {
  BlueprintConfig,
  DimensionStatItem,
  Paper,
  PaperExportType,
  PaperForm,
  PaperItemPayload,
  PaperItemView,
  SpecificationTable,
  SubItemOverride,
} from '@/types/paper'
import type {
  QuestionBankItem,
  QuestionEditSaveResult,
  QuestionGroup,
  QuestionSavePayload,
  QuestionUsage,
} from '@/types/question'
import type { RegionOption } from '@/types/region'
import type {
  ApplyProposalEventPayload,
  CreateQuestionProposalPayload,
  EntityId,
  PaperChatFocusContext,
  PaperChatProposal,
  PaperChatProposalStatus,
  ProposalOptionsValue,
  ProposalRubricValue,
  ProposalTargetSnapshot,
  ReplaceFromBankProposalPayload,
  UpdateGroupMaterialProposalPayload,
  UpdateQuestionProposalPayload,
} from '@/types/paper-chat'
import { saveBlobResponse } from '@/utils/file'
import {
  formatCognitiveLabel,
  parseCoreCompetencies,
  parseQuestionOptions,
  parseScoringRubric,
} from '@/utils/question'

defineOptions({
  name: 'SpecComposePane',
})

const props = defineProps<{
  paperId?: string
}>()

const emit = defineEmits<{
  (e: 'selectPaper', paperId: string): void
}>()

const router = useRouter()
const paperStore = usePaperStore()

// --- 本地编排数据结构 ---
interface LocalSubOverride {
  score: number
  hidden: boolean
  /** 本卷写时复制替换后的新子题 ID（仅替换该槽位，不复制未修改的其他子问） */
  replacementQuestionId?: string
}

interface LocalComposeItem {
  localKey: string
  id?: string
  itemType: 'STANDALONE' | 'GROUP'
  questionId?: string
  groupId?: string
  displayNo: string
  score: number
  title: string
  questionType?: string
  difficultyLevel?: string | null
  difficultyValue?: number | string | null
  cognitiveLevel?: string | null
  coreCompetencies: string[]
  knowledgePointNames: string[]
  subItemOverrides: Record<string, LocalSubOverride>
  /** 本卷覆写的情境题组标题（不修改题库原大题） */
  overrideTitle?: string | null
  /** 本卷覆写的情境题组开篇共享背景材料（不修改题库原大题） */
  overrideSharedMaterial?: string | null
  question?: QuestionBankItem | null
  group?: QuestionGroup | null
  /** 大纲模式下是否展开题组子问 */
  outlineExpanded?: boolean
}

interface LocalComposeSection {
  localKey: string
  id?: string
  name: string
  description: string
  items: LocalComposeItem[]
}

// --- 页面与试卷编排状态 ---
const loadingPapers = ref(false)
const loadingWorkspace = ref(false)
const savingItems = ref(false)
const autoSaveStatus = ref<'idle' | 'saving' | 'saved' | 'error'>('idle')
const lastSavedTimeText = ref('')
const cloningPaper = ref(false)
const exportingType = ref<PaperExportType | null>(null)
const dirty = ref(false)

let autoSaveTimer: ReturnType<typeof setTimeout> | null = null
let activeSavePromise: Promise<boolean> | null = null
let needsResaveAfterCurrent = false
let suppressAutoSaveWatch = false

const paperList = ref<Paper[]>([])
const regionOptions = ref<RegionOption[]>([])
const selectedPaperId = ref<string>('')
const currentPaper = ref<Paper | null>(null)
const sections = ref<LocalComposeSection[]>([])
const targetSectionKey = ref<string>('')

// 卷头可编辑字段（随保存编排一并持久化）
const draftTitle = ref('')
const draftRegion = ref('')
const draftFullScore = ref(100)
const draftDuration = ref(60)
const draftExamNotice = ref('')

// 画布展示模式：paper（连续纸质卷面） | outline（紧凑大纲调序）
const viewMode = ref<'paper' | 'outline'>('paper')
const showAnswers = ref(false)

const specTable = ref<SpecificationTable | null>(null)
const showSpecDrawer = ref(false)
const showSpecRowsDialog = ref(false)
const previewDialogVisible = ref(false)
const openingPreview = ref(false)

// AI 命题助手抽屉状态
interface PaperChatDrawerExposed {
  sendQuickPrompt: (prompt: string, focus?: PaperChatFocusContext | null) => Promise<void>
  focusComposer: () => void
  markProposalStatus: (
    messageId: string,
    proposalId: string,
    status: PaperChatProposalStatus,
    appliedQuestionId?: string,
  ) => void
}

const chatDrawerVisible = ref(false)
const chatFocusContext = ref<PaperChatFocusContext | null>(null)
const applyingProposalIds = ref<Set<string>>(new Set())
const chatDrawerRef = ref<PaperChatDrawerExposed | null>(null)

// 新建试卷弹窗状态
const createDialogVisible = ref(false)
const creatingPaper = ref(false)
const includeBasketInNewPaper = ref(true)

// 手动编写新题弹窗状态
const manualDialogVisible = ref(false)
const manualTargetSectionKey = ref('')
const manualTargetSection = computed(
  () => sections.value.find((s) => s.localKey === manualTargetSectionKey.value) ?? sections.value[0] ?? null,
)

// 试题详情 / 在线编辑弹窗状态
const detailDialogVisible = ref(false)
const detailQuestion = ref<QuestionBankItem | null>(null)
const detailGroup = ref<QuestionGroup | null>(null)
const detailInitialMode = ref<'view' | 'edit'>('view')

// 左侧原题卡片展开状态与真实溢出测量映射
const BASKET_COLLAPSED_MAX_HEIGHT = 112
const BASKET_OVERFLOW_TOLERANCE = 12
const expandedBasketUids = ref<Record<string, boolean>>({})
const overflowBasketUids = ref<Record<string, boolean>>({})
const basketInnerEls = new Map<string, HTMLElement>()
let basketResizeObserver: ResizeObserver | null = null

const measureBasketOverflow = (uid: string, el: HTMLElement) => {
  const isOverflow = el.scrollHeight > BASKET_COLLAPSED_MAX_HEIGHT + BASKET_OVERFLOW_TOLERANCE
  if (overflowBasketUids.value[uid] !== isOverflow) {
    overflowBasketUids.value[uid] = isOverflow
  }
}

const ensureBasketResizeObserver = () => {
  if (basketResizeObserver || typeof ResizeObserver === 'undefined') return basketResizeObserver
  basketResizeObserver = new ResizeObserver((entries) => {
    for (const entry of entries) {
      const el = entry.target as HTMLElement
      const uid = el.dataset.basketUid
      if (uid) {
        measureBasketOverflow(uid, el)
      }
    }
  })
  return basketResizeObserver
}

const setBasketInnerRef = (uid: string, el: unknown) => {
  const prev = basketInnerEls.get(uid)
  if (prev && prev !== el) {
    basketResizeObserver?.unobserve(prev)
    basketInnerEls.delete(uid)
  }
  if (el instanceof HTMLElement) {
    el.dataset.basketUid = uid
    basketInnerEls.set(uid, el)
    ensureBasketResizeObserver()?.observe(el)
    measureBasketOverflow(uid, el)
  }
}

// --- 归档只读状态与下拉选项 ---
const isPaperReadonly = computed(() => {
  if (!currentPaper.value) return false
  return currentPaper.value.sourceType === 'UPLOAD' || currentPaper.value.status === 'PUBLISHED'
})

const readonlyReason = computed(() => {
  if (!currentPaper.value) return ''
  if (currentPaper.value.sourceType === 'UPLOAD') {
    return '历史上传原卷已归档只读，不可直接修改编排；如需改编，请另存为新组卷。'
  }
  return '该试卷已发布归档处于只读状态，不可直接修改编排；如需二次改编，请另存为新组卷。'
})

/**
 * 顶部下拉仅列出自组卷；若从试卷管理页跳转查看了某份上传原卷，则将其临时置顶回显避免下拉显示空白
 */
const selectorPaperOptions = computed<Paper[]>(() => {
  const cur = currentPaper.value
  if (cur && !paperList.value.some((p) => p.id === cur.id)) {
    return [cur, ...paperList.value]
  }
  return paperList.value
})

const localTotalScore = computed(() =>
  sections.value.reduce(
    (sum, sec) => sum + sec.items.reduce((itemSum, item) => itemSum + (Number(item.score) || 0), 0),
    0,
  ),
)

const localTotalItems = computed(() =>
  sections.value.reduce((sum, sec) => sum + sec.items.length, 0),
)

const targetFullScore = computed(() => {
  return draftFullScore.value || specTable.value?.targetFullScore || currentPaper.value?.fullScore || 100
})

const specTotalScore = computed(() => {
  return dirty.value ? localTotalScore.value : (specTable.value?.actualTotalScore ?? localTotalScore.value)
})

const specEstimatedP = computed(() => {
  const val = specTable.value?.estimatedDifficultyP
  return typeof val === 'number' ? val.toFixed(2) : '-'
})

const normalizedDifficultyStats = computed<DimensionStatItem[]>(() => specTable.value?.difficultyStats ?? [])
const normalizedCognitiveStats = computed<DimensionStatItem[]>(() => specTable.value?.cognitiveStats ?? [])
const normalizedCompetencyCoverage = computed<Array<{ name: string; count: number }>>(() => {
  const raw = specTable.value?.competencyStats ?? []
  return raw.map((item) => ({ name: item.label || item.code, count: item.questionCount ?? 0 }))
})

const currentBlueprintConfig = computed<BlueprintConfig | null>(() => {
  if (specTable.value?.blueprintConfig) return specTable.value.blueprintConfig
  if (!currentPaper.value?.blueprintConfig) return null
  try {
    return JSON.parse(currentPaper.value.blueprintConfig) as BlueprintConfig
  } catch {
    return null
  }
})

// 实时汇总右侧当前试卷已编排的题目/题组唯一键
const composedItemKeys = computed(() => {
  const keys = new Set<string>()
  for (const sec of sections.value) {
    for (const item of sec.items) {
      if (item.itemType === 'GROUP' && item.groupId) {
        keys.add(`group:${item.groupId}`)
      } else if (item.itemType === 'STANDALONE' && item.questionId) {
        keys.add(`standalone:${item.questionId}`)
      }
    }
  }
  return keys
})

const isBasketItemInPaper = (item: PaperBasketItem) => {
  return Boolean(selectedPaperId.value) && composedItemKeys.value.has(item.uid)
}

const pendingBasketCount = computed(() => {
  if (!selectedPaperId.value) return paperStore.count
  return paperStore.items.filter((item) => !composedItemKeys.value.has(item.uid)).length
})

let uidCounter = 1
const nextKey = (prefix: string) => `${prefix}_${Date.now()}_${uidCounter++}`

const parseSubOverrides = (
  raw?: string | Record<string, SubItemOverride | number> | null,
): Record<string, LocalSubOverride> => {
  if (!raw) return {}
  let source: Record<string, unknown>
  if (typeof raw === 'string') {
    try {
      source = JSON.parse(raw) as Record<string, unknown>
    } catch {
      return {}
    }
  } else {
    source = raw as Record<string, unknown>
  }
  const out: Record<string, LocalSubOverride> = {}
  Object.entries(source).forEach(([k, v]) => {
    if (v && typeof v === 'object') {
      const ov = v as SubItemOverride
      out[k] = {
        score: Number(ov.score ?? 0) || 0,
        hidden: Boolean(ov.hidden),
        replacementQuestionId: ov.replacementQuestionId ? String(ov.replacementQuestionId) : undefined,
      }
    } else {
      out[k] = {
        score: Number(v) || 0,
        hidden: false,
      }
    }
  })
  return out
}

const getSubSlotKey = (sub: QuestionBankItem): string => String(sub.originalSubQuestionId ?? sub.id)

const isSubHidden = (item: LocalComposeItem, slotKey: string): boolean => {
  return Boolean(item.subItemOverrides[slotKey]?.hidden)
}

const getVisibleSubQuestions = (item: LocalComposeItem): QuestionBankItem[] => {
  const subs = item.group?.subQuestions ?? []
  return subs.filter((sub) => !isSubHidden(item, getSubSlotKey(sub)))
}

const getHiddenSubQuestions = (item: LocalComposeItem): QuestionBankItem[] => {
  const subs = item.group?.subQuestions ?? []
  return subs.filter((sub) => isSubHidden(item, getSubSlotKey(sub)))
}

const getSubScore = (item: LocalComposeItem, sub: QuestionBankItem) => {
  const ov = item.subItemOverrides[getSubSlotKey(sub)]
  return ov !== undefined ? ov.score : Number(sub.recommendedScore ?? 2)
}

const recalcGroupScore = (item: LocalComposeItem) => {
  if (!item.group?.subQuestions) return
  item.score = getVisibleSubQuestions(item).reduce((sum, sub) => sum + getSubScore(item, sub), 0)
}

const withToSorted = <T>(arr: readonly T[]) =>
  arr as readonly T[] & { toSorted(compareFn?: (a: T, b: T) => number): T[] }

/**
 * 去除大题前缀序号（如“一、”“二、”“第 1 大题”）以便与唯一情境题组标题智能去重
 */
const stripSectionOrdinal = (name?: string) => {
  if (!name) return ''
  return name
    .trim()
    .replace(/^[一二三四五六七八九十百]+[、.．\s]+/, '')
    .replace(/^第\s*\d+\s*大题[:：、.\s]*/, '')
    .trim()
}

/**
 * 判断某大题是否仅包含 1 个同名情境题组（如上海生物“五道大题”模式），若是则在卷面视图中合并标题层
 */
const isMergedSingleGroupSection = (sec: LocalComposeSection): boolean => {
  if (sec.items.length !== 1) return false
  const only = sec.items[0]
  if (!only || only.itemType !== 'GROUP') return false
  const secTitle = stripSectionOrdinal(sec.name)
  const groupTitle = (only.group?.title || only.title || '').trim()
  if (!secTitle || !groupTitle) return false
  return secTitle === groupTitle || secTitle.includes(groupTitle) || groupTitle.includes(secTitle)
}

/**
 * 统计单个大题下展开后的总小题数（自动跳过本卷隐藏子问）与总分
 */
const getSectionQuestionCount = (sec: LocalComposeSection) => {
  return sec.items.reduce((sum, item) => {
    if (item.itemType === 'GROUP' && item.group?.subQuestions?.length) {
      return sum + getVisibleSubQuestions(item).length
    }
    return sum + 1
  }, 0)
}

const getSectionTotalScore = (sec: LocalComposeSection) => {
  return sec.items.reduce((sum, item) => sum + (Number(item.score) || 0), 0)
}

/**
 * 清理 Markdown/LaTeX 符号生成干净的大纲单行摘要
 */
const toPlainSummary = (raw?: string | null) => {
  if (!raw) return '（无题干内容）'
  return raw
    .replace(/!\[[^\]]*\]\([^)]+\)/g, '[图]')
    .replace(/[#>*_`~]/g, '')
    .replace(/\|/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
}

/**
 * 组装卷面全局连续题号映射（独立题与题组可见子问顺延编号 1, 2, 3...）
 */
const paperQuestionNoMap = computed(() => {
  const map = new Map<string, number>()
  let seq = 1
  for (const sec of sections.value) {
    for (const item of sec.items) {
      if (item.itemType === 'GROUP' && item.group?.subQuestions?.length) {
        for (const sub of getVisibleSubQuestions(item)) {
          map.set(`${item.localKey}:${sub.id}`, seq++)
        }
      } else {
        map.set(item.localKey, seq++)
      }
    }
  }
  return map
})

const getStandalonePaperNo = (item: LocalComposeItem) => {
  return paperQuestionNoMap.value.get(item.localKey) ?? item.displayNo
}

const getSubPaperNo = (item: LocalComposeItem, sub: QuestionBankItem, fallbackIdx: number) => {
  return paperQuestionNoMap.value.get(`${item.localKey}:${sub.id}`) ?? (sub.subOrder ?? fallbackIdx + 1)
}

/**
 * 将后端 Paper + PaperItemView 组装为可编辑的大题栏目与编排列表
 */
const buildLocalSections = (paper: Paper, items: PaperItemView[]) => {
  const sectionMap = new Map<string, LocalComposeSection>()
  const sortedSections = withToSorted(paper.sections ?? []).toSorted((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))

  for (const sec of sortedSections) {
    sectionMap.set(sec.id, {
      localKey: nextKey('sec'),
      id: sec.id,
      name: sec.name || '未命名大题',
      description: sec.material || sec.description || '',
      items: [],
    })
  }

  const sortedItems = withToSorted(items).toSorted((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
  for (const item of sortedItems) {
    const secKey = item.sectionId || '__default__'
    if (!sectionMap.has(secKey)) {
      sectionMap.set(secKey, {
        localKey: nextKey('sec'),
        id: item.sectionId || undefined,
        name: item.sectionName || '一、综合编排区',
        description: '',
        items: [],
      })
    }

    const sec = sectionMap.get(secKey)!
    const isGroup = item.itemType === 'GROUP'
    const q = item.question
    const g = item.group
    const subOverrides = parseSubOverrides(item.subItemOverrides)

    let defaultScore = Number(item.score ?? 0)
    if (!defaultScore && isGroup && g?.subQuestions) {
      defaultScore = g.subQuestions.reduce((acc, sub) => acc + (Number(sub.recommendedScore) || 2), 0)
    } else if (!defaultScore && q?.recommendedScore) {
      defaultScore = Number(q.recommendedScore)
    }

    const competencies = isGroup
      ? Array.from(new Set((g?.subQuestions ?? []).flatMap((sub) => parseCoreCompetencies(sub.coreCompetencies))))
      : parseCoreCompetencies(q?.coreCompetencies)

    const kpNames = isGroup
      ? Array.from(new Set((g?.subQuestions ?? []).flatMap((sub) => sub.knowledgePointNames ?? [])))
      : (q?.knowledgePointNames ?? [])

    sec.items.push({
      localKey: nextKey('item'),
      id: item.id,
      itemType: isGroup ? 'GROUP' : 'STANDALONE',
      questionId: item.questionId ?? q?.id,
      groupId: item.groupId ?? g?.id,
      displayNo: item.displayNo || String(sec.items.length + 1),
      score: defaultScore || 2,
      title: isGroup ? g?.title || `情境题组 #${item.groupId}` : q?.stem || `母题 #${item.questionId}`,
      questionType: isGroup ? 'COMPOSITE' : q?.questionType,
      difficultyLevel: q?.difficultyLevel,
      difficultyValue: q?.difficultyValue,
      cognitiveLevel: q?.cognitiveLevel,
      coreCompetencies: competencies,
      knowledgePointNames: kpNames,
      subItemOverrides: subOverrides,
      overrideTitle: item.overrideTitle ?? null,
      overrideSharedMaterial: item.overrideSharedMaterial ?? null,
      question: q,
      group: g,
      outlineExpanded: true,
    })
  }

  const list = Array.from(sectionMap.values())
  if (list.length === 0) {
    list.push({
      localKey: nextKey('sec'),
      name: '一、综合试题',
      description: '',
      items: [],
    })
  }
  sections.value = list
  targetSectionKey.value = list[0]?.localKey ?? ''
}

const syncDraftHeaderFromPaper = (paper: Paper | null) => {
  draftTitle.value = paper?.title ?? ''
  draftRegion.value = paper?.region ?? ''
  draftFullScore.value = Number(paper?.fullScore ?? 100)
  draftDuration.value = Number(paper?.duration ?? 60)
  draftExamNotice.value = paper?.examNotice ?? ''
}

/**
 * 加载试卷详情、编排项与实时细目表
 */
const loadPaperWorkspace = async (id: string) => {
  clearAutoSaveTimer()
  autoSaveStatus.value = 'idle'
  lastSavedTimeText.value = ''
  chatFocusContext.value = null
  if (!id) {
    currentPaper.value = null
    syncDraftHeaderFromPaper(null)
    sections.value = []
    targetSectionKey.value = ''
    specTable.value = null
    dirty.value = false
    return
  }

  loadingWorkspace.value = true
  suppressAutoSaveWatch = true
  try {
    const [paper, composition] = await Promise.all([getPaper(id), getPaperItems(id).catch(() => null)])
    const mergedPaper: Paper =
      composition && (!paper.sections || paper.sections.length === 0)
        ? { ...paper, sections: composition.sections }
        : paper
    currentPaper.value = mergedPaper
    syncDraftHeaderFromPaper(mergedPaper)
    buildLocalSections(mergedPaper, composition?.items ?? [])
    dirty.value = false

    await refreshSpecification(id)
  } catch {
    ElMessage.error('加载试卷编排数据失败')
  } finally {
    loadingWorkspace.value = false
    void nextTick(() => {
      suppressAutoSaveWatch = false
    })
  }
}

const refreshSpecification = async (id: string) => {
  try {
    specTable.value = await getPaperSpecification(id)
  } catch {
    specTable.value = null
  }
}

/**
 * 加载可选自组卷列表（排除历史上传原卷 UPLOAD）及上海地区树
 */
const loadBaseData = async () => {
  loadingPapers.value = true
  try {
    const [paperRes, regions] = await Promise.all([
      getPaperPage({ page: 0, size: 50, sort: 'updateTime,desc', excludeSourceType: 'UPLOAD' }),
      regionOptions.value.length > 0 ? Promise.resolve(regionOptions.value) : getRegionTree().catch(() => []),
    ])
    paperList.value = paperRes.content ?? []
    if (regions.length > 0) {
      regionOptions.value = regions
    }
  } finally {
    loadingPapers.value = false
  }
}

const handleSelectPaper = async (id?: string) => {
  const nextId = id ?? ''
  if (nextId !== selectedPaperId.value && (dirty.value || activeSavePromise)) {
    const saved = await flushPendingSave()
    if (!saved) {
      try {
        await ElMessageBox.confirm(
          '当前试卷仍有未保存的修改且自动保存失败，确定放弃修改并切换试卷吗？',
          '切换试卷确认',
          {
            type: 'warning',
            confirmButtonText: '放弃修改并切换',
            cancelButtonText: '留在当前试卷',
          },
        )
      } catch {
        return
      }
    }
  }
  selectedPaperId.value = nextId
  emit('selectPaper', nextId)
  await loadPaperWorkspace(nextId)
}

/**
 * 将归档只读卷（上传原卷或已发布卷）一键深拷贝另存为可编辑的新组卷
 */
const handleCloneCurrentPaper = async () => {
  if (!currentPaper.value) return
  cloningPaper.value = true
  try {
    const cloned = await clonePaper(currentPaper.value.id)
    ElMessage.success(`已另存为可编辑新组卷「${cloned.title}」`)
    await loadBaseData()
    await handleSelectPaper(cloned.id)
  } catch (error) {
    console.error('复制试卷失败:', error)
  } finally {
    cloningPaper.value = false
  }
}

// --- 左侧已选原题入卷交互 ---
const upgradingBasketUids = ref<Set<string>>(new Set())

const getBasketStandaloneGroupId = (item: PaperBasketItem): string | null => {
  if (item.itemType !== 'STANDALONE' || !item.question || !('groupId' in item.question)) return null
  return item.question.groupId ? String(item.question.groupId) : null
}

const getBasketStandaloneGroupTitle = (item: PaperBasketItem): string => {
  if (item.itemType !== 'STANDALONE' || !item.question || !('groupTitle' in item.question)) return ''
  return item.question.groupTitle || '综合大题'
}

/**
 * 将左侧某道带所属大题的单题一键升级为完整情境大题（自动带入开篇材料、阶段性材料与全部子问）
 */
const handleUpgradeBasketToGroup = async (item: PaperBasketItem) => {
  const groupId = getBasketStandaloneGroupId(item)
  if (!groupId || upgradingBasketUids.value.has(item.uid)) return
  const nextSet = new Set(upgradingBasketUids.value)
  nextSet.add(item.uid)
  upgradingBasketUids.value = nextSet
  try {
    const group = await getQuestionGroup(groupId)
    paperStore.upgradeQuestionToGroup(item.id, group)
  } catch {
    ElMessage.error('加载完整大题信息失败')
  } finally {
    const after = new Set(upgradingBasketUids.value)
    after.delete(item.uid)
    upgradingBasketUids.value = after
  }
}

const isPlaceholderSectionName = (name: string) => {
  const clean = stripSectionOrdinal(name)
  return !clean || clean === '试题部分' || clean === '综合试题' || clean === '综合编排区' || clean === '未命名大题'
}

const buildOrderedSectionTitle = (index: number, rawTitle: string) => {
  const clean = stripSectionOrdinal(rawTitle) || '综合试题'
  const prefix = CHINESE_NUMBERS[index] ? `${CHINESE_NUMBERS[index]}、` : `第 ${index + 1} 大题 `
  return `${prefix}${clean}`
}

const convertBasketItemToLocal = (basketItem: PaperBasketItem, displayNo: string): LocalComposeItem => {
  const subOverrides: Record<string, LocalSubOverride> = {}
  if (basketItem.itemType === 'GROUP' && basketItem.group?.subQuestions) {
    for (const sub of basketItem.group.subQuestions) {
      subOverrides[sub.id] = { score: Number(sub.recommendedScore) || 2, hidden: false }
    }
  }
  const q = basketItem.question
  return {
    localKey: nextKey('item'),
    itemType: basketItem.itemType,
    questionId: basketItem.itemType === 'STANDALONE' ? basketItem.id : undefined,
    groupId: basketItem.itemType === 'GROUP' ? basketItem.id : undefined,
    displayNo,
    score: basketItem.score || 2,
    title: basketItem.title,
    questionType: basketItem.questionType,
    difficultyLevel: basketItem.difficultyLevel,
    difficultyValue: basketItem.difficultyValue,
    cognitiveLevel: basketItem.cognitiveLevel,
    coreCompetencies: basketItem.coreCompetencies,
    knowledgePointNames: basketItem.knowledgePointNames,
    subItemOverrides: subOverrides,
    question: q && 'aiAnnotated' in q ? q : null,
    group: basketItem.group ?? null,
    outlineExpanded: true,
  }
}

const resolveTargetSection = (): LocalComposeSection => {
  let targetSec = sections.value.find((s) => s.localKey === targetSectionKey.value) ?? sections.value[0]
  if (!targetSec) {
    targetSec = { localKey: nextKey('sec'), name: '一、综合试题', description: '', items: [] }
    sections.value.push(targetSec)
    targetSectionKey.value = targetSec.localKey
  }
  return targetSec
}

/**
 * 智能判断左侧情境题组是否应作为独立新大题加入（目标大题非空时自动新开大题，契合上海五道大题结构）
 */
const shouldAddGroupAsNewSection = computed(() => {
  if (!selectedPaperId.value || sections.value.length === 0) return false
  const target = sections.value.find((s) => s.localKey === targetSectionKey.value) ?? sections.value[0]
  return Boolean(target && target.items.length > 0)
})

const insertBasketItemSmartly = (basketItem: PaperBasketItem): LocalComposeSection => {
  const targetSec = resolveTargetSection()
  if (basketItem.itemType === 'GROUP') {
    if (targetSec.items.length === 0) {
      if (isPlaceholderSectionName(targetSec.name)) {
        const secIdx = Math.max(0, sections.value.indexOf(targetSec))
        targetSec.name = buildOrderedSectionTitle(secIdx, basketItem.title)
      }
      targetSec.items.push(convertBasketItemToLocal(basketItem, '1'))
      return targetSec
    }
    // 目标大题已有题目时，自动新开一个以该情境大题命名的独立大题栏目
    const newSec: LocalComposeSection = {
      localKey: nextKey('sec'),
      name: buildOrderedSectionTitle(sections.value.length, basketItem.title),
      description: '',
      items: [convertBasketItemToLocal(basketItem, '1')],
    }
    sections.value.push(newSec)
    targetSectionKey.value = newSec.localKey
    return newSec
  }

  const nextNo = String(targetSec.items.length + 1)
  targetSec.items.push(convertBasketItemToLocal(basketItem, nextNo))
  return targetSec
}

const handleAddSingleBasketItem = (basketItem: PaperBasketItem) => {
  if (!selectedPaperId.value) {
    openCreatePaperDialog(true)
    return
  }
  if (isPaperReadonly.value) {
    ElMessage.warning('当前为只读归档卷，请先点击“另存为新组卷”或新建一份试卷')
    return
  }
  if (isBasketItemInPaper(basketItem)) {
    ElMessage.info('该题已在当前试卷中')
    return
  }

  const placedSec = insertBasketItemSmartly(basketItem)
  dirty.value = true
  ElMessage.success(`已加入「${placedSec.name}」`)
}

const handleImportBasket = () => {
  if (!selectedPaperId.value) {
    ElMessage.warning('请先选择或新建一份试卷')
    return
  }
  if (isPaperReadonly.value) {
    ElMessage.warning('当前为只读归档卷，请先另存为新组卷')
    return
  }
  if (paperStore.items.length === 0) {
    ElMessage.info('已选原题为空，请先前往题库选题')
    return
  }

  const existingKeys = new Set(composedItemKeys.value)
  let added = 0
  for (const bItem of paperStore.items) {
    if (existingKeys.has(bItem.uid)) continue
    insertBasketItemSmartly(bItem)
    existingKeys.add(bItem.uid)
    added++
  }

  if (added === 0) {
    ElMessage.info('已选原题中的题目已全部在本卷中')
    return
  }

  dirty.value = true
  ElMessage.success(`已智能编排加入 ${added} 项原题`)
}

const handleClearBasket = async () => {
  if (paperStore.count === 0) return
  try {
    await ElMessageBox.confirm(
      '确定清空左侧全部已选原题吗？已加入右侧试卷并保存的题目不受影响。',
      '清空已选原题',
      {
        confirmButtonText: '确定清空',
        cancelButtonText: '取消',
        type: 'warning',
      },
    )
    paperStore.clearBasket()
    expandedBasketUids.value = {}
    overflowBasketUids.value = {}
  } catch {
    // 取消清空操作
  }
}

const handleRemoveFromBasket = (item: PaperBasketItem) => {
  paperStore.removeItem(item.uid)
  delete expandedBasketUids.value[item.uid]
  delete overflowBasketUids.value[item.uid]
}

const toggleBasketExpand = (uid: string) => {
  expandedBasketUids.value[uid] = !expandedBasketUids.value[uid]
}

const getBasketOptions = (item: PaperBasketItem) => {
  if (item.itemType !== 'STANDALONE') return []
  return parseQuestionOptions(item.question?.options)
}

const shouldShowBasketExpand = (item: PaperBasketItem) => {
  if (item.itemType === 'GROUP' && (item.group?.sharedMaterial || item.group?.subQuestions?.length)) {
    return true
  }
  return Boolean(overflowBasketUids.value[item.uid])
}

const goQuestionBank = () => {
  void router.push('/bank')
}

// --- 新建组卷弹窗 ---
const openCreatePaperDialog = (withBasket = paperStore.count > 0) => {
  includeBasketInNewPaper.value = withBasket && paperStore.count > 0
  createDialogVisible.value = true
}

const handleCreatePaperSubmit = async ({ form, includeBasket }: { form: PaperForm; includeBasket: boolean }) => {
  creatingPaper.value = true
  try {
    const created = await createPaper({ ...form, sourceType: 'COMPOSED' })
    if (includeBasket && paperStore.items.length > 0) {
      // 智能按情境题组独立成大题、独立单题归并入大题的规则生成初始结构
      const initialSections: LocalComposeSection[] = []
      let standaloneSection: LocalComposeSection | null = null
      for (const bItem of paperStore.items) {
        if (bItem.itemType === 'GROUP') {
          initialSections.push({
            localKey: nextKey('sec'),
            name: buildOrderedSectionTitle(initialSections.length, bItem.title),
            description: '',
            items: [convertBasketItemToLocal(bItem, '1')],
          })
          standaloneSection = null
        } else {
          if (!standaloneSection) {
            standaloneSection = {
              localKey: nextKey('sec'),
              name: buildOrderedSectionTitle(initialSections.length, '试题部分'),
              description: '',
              items: [],
            }
            initialSections.push(standaloneSection)
          }
          standaloneSection.items.push(
            convertBasketItemToLocal(bItem, String(standaloneSection.items.length + 1)),
          )
        }
      }
      const payload = buildSavePayload(initialSections, {
        title: created.title,
        region: created.region,
        fullScore: created.fullScore ?? form.fullScore,
        duration: created.duration ?? form.duration,
      })
      await savePaperItems(created.id, payload)
    }

    createDialogVisible.value = false
    await loadBaseData()
    await handleSelectPaper(created.id)
    ElMessage.success('试卷创建成功')
  } catch (error) {
    console.error('新建试卷失败:', error)
  } finally {
    creatingPaper.value = false
  }
}

// --- 大题栏目与题目编排操作 ---
const CHINESE_NUMBERS = ['一', '二', '三', '四', '五', '六', '七', '八', '九', '十']

const addSection = () => {
  if (isPaperReadonly.value) return
  const idx = sections.value.length
  const prefix = CHINESE_NUMBERS[idx] ? `${CHINESE_NUMBERS[idx]}、` : `第 ${idx + 1} 大题 `
  const sec: LocalComposeSection = {
    localKey: nextKey('sec'),
    name: `${prefix}综合试题`,
    description: '',
    items: [],
  }
  sections.value.push(sec)
  targetSectionKey.value = sec.localKey
  dirty.value = true
}

const moveSection = (index: number, delta: -1 | 1) => {
  if (isPaperReadonly.value) return
  const targetIdx = index + delta
  if (targetIdx < 0 || targetIdx >= sections.value.length) return
  const [moved] = sections.value.splice(index, 1)
  if (moved) {
    sections.value.splice(targetIdx, 0, moved)
    dirty.value = true
  }
}

const removeSection = (index: number) => {
  if (isPaperReadonly.value) return
  if (sections.value.length <= 1) {
    ElMessage.warning('至少保留一个大题栏目')
    return
  }
  sections.value.splice(index, 1)
  if (!sections.value.some((s) => s.localKey === targetSectionKey.value)) {
    targetSectionKey.value = sections.value[0]?.localKey ?? ''
  }
  dirty.value = true
}

const moveItem = (sec: LocalComposeSection, index: number, delta: -1 | 1) => {
  if (isPaperReadonly.value) return
  const targetIdx = index + delta
  if (targetIdx < 0 || targetIdx >= sec.items.length) return
  const [moved] = sec.items.splice(index, 1)
  if (moved) {
    sec.items.splice(targetIdx, 0, moved)
    dirty.value = true
  }
}

const removeItem = (sec: LocalComposeSection, index: number) => {
  if (isPaperReadonly.value) return
  sec.items.splice(index, 1)
  dirty.value = true
}

const handleStandaloneScoreInput = (item: LocalComposeItem, event: Event) => {
  const raw = Number((event.target as HTMLInputElement).value)
  item.score = Number.isFinite(raw) && raw >= 0 ? raw : 0
  dirty.value = true
}

const handleSubScoreChange = (item: LocalComposeItem, slotKey: string, val: number | undefined) => {
  const safeVal = Number.isFinite(Number(val)) && Number(val) >= 0 ? Number(val) : 0
  const prev = item.subItemOverrides[slotKey]
  item.subItemOverrides[slotKey] = {
    score: safeVal,
    hidden: Boolean(prev?.hidden),
    replacementQuestionId: prev?.replacementQuestionId,
  }
  recalcGroupScore(item)
  dirty.value = true
}

const handleSubScoreNativeInput = (item: LocalComposeItem, slotKey: string, event: Event) => {
  const raw = Number((event.target as HTMLInputElement).value)
  handleSubScoreChange(item, slotKey, Number.isFinite(raw) ? raw : 0)
}

/**
 * 按本卷粒度移出或加回情境题组中的单个子问（不修改题库原题组，实时重算总分与连续题号）
 */
const toggleSubHidden = (item: LocalComposeItem, sub: QuestionBankItem, hidden: boolean) => {
  if (isPaperReadonly.value) return
  if (hidden && getVisibleSubQuestions(item).length <= 1) {
    ElMessage.warning('请至少保留 1 道可见子问；若整道大题都不需要，请直接移出该题组')
    return
  }
  const slotKey = getSubSlotKey(sub)
  const prev = item.subItemOverrides[slotKey]
  const currentScore = getSubScore(item, sub)
  item.subItemOverrides[slotKey] = {
    score: currentScore,
    hidden,
    replacementQuestionId: prev?.replacementQuestionId,
  }
  recalcGroupScore(item)
  dirty.value = true
}

const restoreAllHiddenSubs = (item: LocalComposeItem) => {
  if (isPaperReadonly.value) return
  for (const sub of getHiddenSubQuestions(item)) {
    const slotKey = getSubSlotKey(sub)
    const prev = item.subItemOverrides[slotKey]
    item.subItemOverrides[slotKey] = {
      score: getSubScore(item, sub),
      hidden: false,
      replacementQuestionId: prev?.replacementQuestionId,
    }
  }
  recalcGroupScore(item)
  dirty.value = true
}

// --- 画布原地材料编排弹窗（开篇材料 / 任意小题前置阶段性材料 / 自建大题材料） ---
type MaterialEditTarget =
  | { mode: 'group-shared'; item: LocalComposeItem }
  | { mode: 'question-local'; question: QuestionBankItem; item?: LocalComposeItem }
  | { mode: 'section-material'; section: LocalComposeSection }

const materialDialogVisible = ref(false)
const materialDialogSaving = ref(false)
const materialDialogTitle = ref('')
const materialDialogSubtitle = ref('')
const materialDialogContent = ref('')
const materialDialogAllowClear = ref(true)
const materialDialogUsage = ref<QuestionUsage | null>(null)
const materialEditTarget = ref<MaterialEditTarget | null>(null)
let materialUsageReqSeq = 0

const loadMaterialUsage = async (loader: () => Promise<QuestionUsage>) => {
  const seq = ++materialUsageReqSeq
  materialDialogUsage.value = null
  try {
    const usage = await loader()
    if (seq === materialUsageReqSeq) {
      materialDialogUsage.value = usage
    }
  } catch {
    if (seq === materialUsageReqSeq) {
      materialDialogUsage.value = null
    }
  }
}

const openGroupSharedMaterialEditor = (item: LocalComposeItem) => {
  if (!item.group) return
  materialEditTarget.value = { mode: 'group-shared', item }
  materialDialogTitle.value = '编辑大题开篇背景材料'
  materialDialogSubtitle.value = `${item.group.title || item.title} · 仅放第 1 小问前的开篇材料、图 1 与表 1`
  materialDialogContent.value = item.group.sharedMaterial ?? ''
  materialDialogAllowClear.value = false
  materialDialogVisible.value = true
  if (!isPaperReadonly.value && selectedPaperId.value && item.group.id) {
    const groupId = item.group.id
    const paperId = selectedPaperId.value
    void loadMaterialUsage(() => getQuestionGroupUsage(groupId, paperId))
  } else {
    materialUsageReqSeq++
    materialDialogUsage.value = null
  }
}

const openQuestionLocalMaterialEditor = (
  question: QuestionBankItem | null | undefined,
  questionNoLabel: string,
  item?: LocalComposeItem,
) => {
  if (!question) return
  materialEditTarget.value = { mode: 'question-local', question, item }
  materialDialogTitle.value = question.localMaterial?.trim()
    ? `编辑第 ${questionNoLabel} 题前置阶段性材料`
    : `在第 ${questionNoLabel} 题前插入阶段性材料`
  materialDialogSubtitle.value = '用于补充穿插在小题之间的新实验导语、图 2/表 2，保存后同步生效于预览与 Word 导出'
  materialDialogContent.value = question.localMaterial ?? ''
  materialDialogAllowClear.value = true
  materialDialogVisible.value = true
  if (!isPaperReadonly.value && selectedPaperId.value && question.id) {
    const questionId = question.id
    const paperId = selectedPaperId.value
    void loadMaterialUsage(() => getQuestionUsage(questionId, paperId))
  } else {
    materialUsageReqSeq++
    materialDialogUsage.value = null
  }
}

const openSectionMaterialEditor = (section: LocalComposeSection) => {
  materialUsageReqSeq++
  materialDialogUsage.value = null
  materialEditTarget.value = { mode: 'section-material', section }
  materialDialogTitle.value = '编辑大题背景材料 / 作答说明'
  materialDialogSubtitle.value = `${section.name || '未命名大题'} · 支持 Markdown、图片与表格，随试卷保存一并持久化`
  materialDialogContent.value = section.description ?? ''
  materialDialogAllowClear.value = true
  materialDialogVisible.value = true
}

/**
 * 写时复制后仅替换当前画布情境大题中被修改的那 1 道子问（不复制其余未改子问）
 */
const replaceSubQuestionOnCanvas = (
  oldSubId: string,
  newQuestion: QuestionBankItem,
  localGroupPatch?: { groupId: string; groupTitle?: string; sharedMaterial?: string } | null,
): boolean => {
  let replaced = false
  for (const sec of sections.value) {
    for (const item of sec.items) {
      if (item.itemType !== 'GROUP' || !item.group?.subQuestions?.length) continue
      const matchIdx = item.group.subQuestions.findIndex((sub) => String(sub.id) === String(oldSubId))
      if (matchIdx === -1) continue

      const origSub = item.group.subQuestions[matchIdx]!
      const slotKey = getSubSlotKey(origSub)
      const prevOv = item.subItemOverrides[slotKey]
      const currentScore = getSubScore(item, origSub)

      const nextTitle = localGroupPatch?.groupTitle?.trim() || item.group.title
      const nextSharedMaterial = localGroupPatch?.sharedMaterial?.trim() || item.group.sharedMaterial
      const replacedSub: QuestionBankItem = {
        ...newQuestion,
        groupId: null,
        originalSubQuestionId: slotKey,
        subOrder: origSub.subOrder ?? newQuestion.subOrder,
        groupTitle: nextTitle,
        sharedMaterial: nextSharedMaterial,
      }

      const nextSubs = item.group.subQuestions.map((sub, idx) => (idx === matchIdx ? replacedSub : sub))
      item.group = {
        ...item.group,
        title: nextTitle,
        sharedMaterial: nextSharedMaterial,
        subQuestions: nextSubs,
      }
      if (localGroupPatch?.groupTitle?.trim()) {
        item.overrideTitle = localGroupPatch.groupTitle.trim()
        item.title = localGroupPatch.groupTitle.trim()
      }
      if (localGroupPatch?.sharedMaterial?.trim()) {
        item.overrideSharedMaterial = localGroupPatch.sharedMaterial.trim()
      }
      item.subItemOverrides[slotKey] = {
        score: prevOv ? prevOv.score : currentScore,
        hidden: Boolean(prevOv?.hidden),
        replacementQuestionId: newQuestion.id,
      }
      item.coreCompetencies = Array.from(
        new Set(nextSubs.flatMap((sub) => parseCoreCompetencies(sub.coreCompetencies))),
      )
      item.knowledgePointNames = Array.from(
        new Set(nextSubs.flatMap((sub) => sub.knowledgePointNames ?? [])),
      )
      recalcGroupScore(item)
      replaced = true
    }
  }
  if (replaced) {
    dirty.value = true
  }
  return replaced
}

/**
 * 写时复制后替换当前画布上的独立单题
 */
const replaceStandaloneOnCanvas = (oldQuestionId: string, newQuestion: QuestionBankItem): boolean => {
  let replaced = false
  for (const sec of sections.value) {
    for (const item of sec.items) {
      if (
        item.itemType === 'STANDALONE' &&
        String(item.questionId ?? item.question?.id ?? '') === String(oldQuestionId)
      ) {
        item.questionId = newQuestion.id
        item.question = newQuestion
        item.title = newQuestion.stem
        item.questionType = newQuestion.questionType
        item.difficultyLevel = newQuestion.difficultyLevel
        item.difficultyValue = newQuestion.difficultyValue
        item.cognitiveLevel = newQuestion.cognitiveLevel
        item.coreCompetencies = parseCoreCompetencies(newQuestion.coreCompetencies)
        item.knowledgePointNames = newQuestion.knowledgePointNames ?? []
        replaced = true
      }
    }
  }
  if (replaced) {
    dirty.value = true
  }
  return replaced
}

const buildQuestionUpdatePayloadForMaterial = (
  q: QuestionBankItem,
  nextLocalMaterial: string,
  parentGroupId?: string | null,
): QuestionSavePayload => {
  const numDifficulty =
    q.difficultyValue != null && String(q.difficultyValue).trim() !== ''
      ? Number(q.difficultyValue)
      : null
  const resolvedGroupId = q.originalSubQuestionId ? null : (q.groupId ?? parentGroupId ?? null)
  return {
    groupId: resolvedGroupId,
    subOrder: q.subOrder ?? null,
    localMaterial: nextLocalMaterial.trim() || null,
    subject: q.subject ?? currentPaper.value?.subject ?? null,
    grade: q.grade ?? currentPaper.value?.grade ?? null,
    questionType: q.questionType,
    stem: q.stem,
    options: q.options ?? null,
    answer: q.answer ?? null,
    scoringRubric: q.scoringRubric ?? null,
    analysis: q.analysis ?? null,
    difficultyValue: numDifficulty != null && Number.isFinite(numDifficulty) ? numDifficulty : null,
    difficultyLevel: q.difficultyLevel ?? null,
    cognitiveLevel: q.cognitiveLevel ?? null,
    thinkingLevel: q.thinkingLevel ?? null,
    contextType: q.contextType ?? null,
    coreCompetencies: q.coreCompetencies ?? null,
    recommendedScore: q.recommendedScore != null ? Number(q.recommendedScore) : null,
    sourceYear: q.sourceYear ?? null,
    sourceRegion: q.sourceRegion ?? null,
    sourcePaperType: q.sourcePaperType ?? null,
    status: q.status ?? 'APPROVED',
    knowledgePointIds: q.knowledgePointIds ?? [],
  }
}

const handleMaterialDialogSave = async (nextContent: string, strategy: 'in-place' | 'clone' = 'in-place') => {
  const target = materialEditTarget.value
  if (!target) return

  if (target.mode === 'section-material') {
    target.section.description = nextContent
    dirty.value = true
    materialDialogVisible.value = false
    ElMessage.success('大题材料已更新')
    return
  }

  materialDialogSaving.value = true
  try {
    if (target.mode === 'group-shared') {
      const group = target.item.group
      if (!group) return
      if (!nextContent.trim()) {
        ElMessage.warning('大题开篇背景材料不能为空')
        return
      }
      if (strategy === 'clone') {
        target.item.overrideSharedMaterial = nextContent
        target.item.group = {
          ...group,
          sharedMaterial: nextContent,
        }
        dirty.value = true
        materialDialogVisible.value = false
        ElMessage.success('已仅修改本卷开篇材料，不影响原卷与题库原大题')
        return
      }
      const updatedGroup = await updateQuestionGroup(group.id, {
        subject: group.subject || currentPaper.value?.subject || 'BIOLOGY',
        grade: group.grade ?? currentPaper.value?.grade ?? null,
        title: group.title || target.item.title || '综合大题',
        sharedMaterial: nextContent,
        contextType: group.contextType ?? null,
        sourceYear: group.sourceYear ?? null,
        sourceRegion: group.sourceRegion ?? null,
        sourcePaperType: group.sourcePaperType ?? null,
        status: group.status ?? 'APPROVED',
      })
      const groupPatch = {
        groupId: updatedGroup.id,
        groupTitle: updatedGroup.title || group.title || '',
        sharedMaterial: updatedGroup.sharedMaterial || nextContent,
      }
      for (const sec of sections.value) {
        for (const item of sec.items) {
          if (item.itemType === 'GROUP' && item.group && String(item.group.id) === String(updatedGroup.id)) {
            item.group = {
              ...item.group,
              title: groupPatch.groupTitle || item.group.title,
              sharedMaterial: groupPatch.sharedMaterial,
            }
          }
        }
      }
      const firstSub = group.subQuestions?.[0]
      if (firstSub) {
        paperStore.syncUpdatedQuestion(firstSub, groupPatch)
      }
      materialDialogVisible.value = false
      ElMessage.success('大题开篇背景材料已保存')
      return
    }

    if (target.mode === 'question-local') {
      const q = target.question
      const payload = buildQuestionUpdatePayloadForMaterial(
        q,
        nextContent,
        target.item?.group?.id ?? target.item?.groupId ?? null,
      )
      if (strategy === 'clone') {
        const created = await createQuestionV2({
          ...payload,
          groupId: null,
          subOrder: 0,
          status: 'APPROVED',
        })
        if (target.item?.itemType === 'GROUP' && target.item.group) {
          replaceSubQuestionOnCanvas(q.id, created)
        } else {
          replaceStandaloneOnCanvas(q.id, created)
        }
        materialDialogVisible.value = false
        ElMessage.success('已仅将本题另存为新题并替换本卷，不影响原卷与其他小题')
        return
      }
      const updated = await updateQuestionV2(q.id, payload)
      handleQuestionEdited({ question: updated, strategy: 'in-place', groupPatch: null })
      materialDialogVisible.value = false
      ElMessage.success(nextContent ? '阶段性前置材料已保存' : '已移除该题前置材料')
    }
  } catch (error) {
    console.error('保存背景材料失败:', error)
    ElMessage.error('保存材料失败，请稍后重试')
  } finally {
    materialDialogSaving.value = false
  }
}

// --- 试题详情 / 在线编辑弹窗交互 ---
const INTERACTIVE_CLICK_SELECTOR =
  'button, a, input, textarea, select, summary, .el-button, .el-input, .el-input-number, .el-checkbox'

const isClickOnInteractiveChild = (event: MouseEvent): boolean => {
  const target = event.target as HTMLElement | null
  if (!target) return false
  if (target.closest(INTERACTIVE_CLICK_SELECTOR)) return true
  const selection = window.getSelection()
  return Boolean(selection && selection.toString().trim().length > 0)
}

const openQuestionDetail = (question: QuestionBankItem | null | undefined, mode: 'view' | 'edit' = 'view') => {
  if (!question) return
  detailGroup.value = null
  detailQuestion.value = question
  detailInitialMode.value = mode
  detailDialogVisible.value = true
}

const openSubQuestionDetail = (
  item: LocalComposeItem,
  sub: QuestionBankItem,
  mode: 'view' | 'edit' = 'view',
) => {
  const enriched: QuestionBankItem = {
    ...sub,
    // 已经按卷单题替换的新题属于独立改编题，不重新挂回旧大题 ID，避免二次保存误改旧大题
    groupId: sub.originalSubQuestionId ? null : (sub.groupId ?? item.group?.id ?? item.groupId ?? null),
    groupTitle: sub.groupTitle ?? item.group?.title ?? item.title ?? null,
    sharedMaterial: sub.sharedMaterial ?? item.group?.sharedMaterial ?? null,
  }
  openQuestionDetail(enriched, mode)
}

const handleStandaloneClick = (item: LocalComposeItem, event: MouseEvent) => {
  if (isClickOnInteractiveChild(event)) return
  openQuestionDetail(item.question, 'view')
}

const handleSubQuestionClick = (item: LocalComposeItem, sub: QuestionBankItem, event: MouseEvent) => {
  if (isClickOnInteractiveChild(event)) return
  openSubQuestionDetail(item, sub, 'view')
}

/**
 * 弹窗内在线编辑试题保存后，按保存策略同步右侧画布（写时复制替换本卷或原地勘误）
 */
const handleQuestionEdited = (result: QuestionEditSaveResult) => {
  const updated = result.question
  const groupPatch = result.groupPatch ?? null

  if (result.strategy === 'clone') {
    if (result.replacedQuestionId) {
      replaceSubQuestionOnCanvas(result.replacedQuestionId, updated, result.localGroupPatch)
      replaceStandaloneOnCanvas(result.replacedQuestionId, updated)
    }
    if (
      detailQuestion.value &&
      (detailQuestion.value.id === result.replacedQuestionId || detailQuestion.value.id === updated.id)
    ) {
      detailQuestion.value = updated
    }
    return
  }

  for (const sec of sections.value) {
    for (const item of sec.items) {
      if (item.itemType === 'STANDALONE' && item.question?.id === updated.id) {
        item.question = updated
        item.title = updated.stem
        item.questionType = updated.questionType
        item.difficultyLevel = updated.difficultyLevel
        item.difficultyValue = updated.difficultyValue
        item.cognitiveLevel = updated.cognitiveLevel
        item.coreCompetencies = parseCoreCompetencies(updated.coreCompetencies)
        item.knowledgePointNames = updated.knowledgePointNames ?? []
      } else if (item.itemType === 'GROUP' && item.group) {
        if (groupPatch && String(item.group.id) === String(groupPatch.groupId)) {
          item.group = {
            ...item.group,
            title: groupPatch.groupTitle || item.group.title,
            sharedMaterial: groupPatch.sharedMaterial,
          }
          item.title = groupPatch.groupTitle || item.title
        }
        if (item.group.subQuestions?.some((sub) => sub.id === updated.id)) {
          item.group = {
            ...item.group,
            subQuestions: item.group.subQuestions.map((sub) =>
              sub.id === updated.id
                ? {
                    ...updated,
                    originalSubQuestionId: sub.originalSubQuestionId ?? updated.originalSubQuestionId,
                    subOrder: sub.subOrder ?? updated.subOrder,
                  }
                : sub,
            ),
          }
          item.coreCompetencies = Array.from(
            new Set(item.group.subQuestions.flatMap((sub) => parseCoreCompetencies(sub.coreCompetencies))),
          )
          item.knowledgePointNames = Array.from(
            new Set(item.group.subQuestions.flatMap((sub) => sub.knowledgePointNames ?? [])),
          )
        }
      }
    }
  }

  paperStore.syncUpdatedQuestion(updated, groupPatch)

  if (detailQuestion.value?.id === updated.id) {
    detailQuestion.value = groupPatch
      ? {
          ...updated,
          groupTitle: groupPatch.groupTitle,
          sharedMaterial: groupPatch.sharedMaterial,
        }
      : updated
  }

  if (selectedPaperId.value) {
    void refreshSpecification(selectedPaperId.value)
  }
}

/**
 * 组装保存编排的请求载荷（含卷头元信息与大题/题目编排）
 */
const buildSavePayload = (
  sourceSections: LocalComposeSection[],
  paperMeta?: { title?: string; region?: string; examNotice?: string; fullScore?: number; duration?: number },
): PaperItemPayload => {
  let globalOrder = 1
  const sectionPayloads = sourceSections.map((sec, sIdx) => ({
    id: sec.id,
    name: sec.name.trim() || `第 ${sIdx + 1} 大题`,
    material: sec.description.trim() || undefined,
    sortOrder: sIdx + 1,
  }))

  const flatItems = sourceSections.flatMap((sec, sIdx) =>
    sec.items.map((item, iIdx) => {
      const overrides: Record<string, SubItemOverride> = {}
      if (item.itemType === 'GROUP') {
        Object.entries(item.subItemOverrides).forEach(([subId, ov]) => {
          overrides[subId] = {
            score: Number(ov.score) || 0,
            hidden: Boolean(ov.hidden),
            ...(ov.replacementQuestionId ? { replacementQuestionId: ov.replacementQuestionId } : {}),
          }
        })
      }
      return {
        sectionId: sec.id,
        sectionIndex: sIdx,
        itemType: item.itemType,
        questionId: item.itemType === 'STANDALONE' ? item.questionId : undefined,
        groupId: item.itemType === 'GROUP' ? item.groupId : undefined,
        displayNo: item.displayNo.trim() || String(iIdx + 1),
        score: Number(item.score) || 0,
        sortOrder: globalOrder++,
        subItemOverrides: Object.keys(overrides).length > 0 ? overrides : undefined,
        overrideTitle: item.itemType === 'GROUP' && item.overrideTitle?.trim() ? item.overrideTitle.trim() : undefined,
        overrideSharedMaterial:
          item.itemType === 'GROUP' && item.overrideSharedMaterial?.trim()
            ? item.overrideSharedMaterial.trim()
            : undefined,
      }
    }),
  )

  return {
    title: (paperMeta?.title ?? draftTitle.value).trim() || currentPaper.value?.title,
    region: paperMeta?.region ?? draftRegion.value,
    examNotice: paperMeta?.examNotice ?? draftExamNotice.value,
    fullScore: paperMeta?.fullScore ?? draftFullScore.value ?? currentPaper.value?.fullScore,
    duration: paperMeta?.duration ?? draftDuration.value ?? currentPaper.value?.duration,
    sections: sectionPayloads,
    items: flatItems,
  }
}

const formatSavedClock = () => {
  const now = new Date()
  const hh = String(now.getHours()).padStart(2, '0')
  const mm = String(now.getMinutes()).padStart(2, '0')
  return `${hh}:${mm}`
}

const clearAutoSaveTimer = () => {
  if (autoSaveTimer) {
    clearTimeout(autoSaveTimer)
    autoSaveTimer = null
  }
}

const persistCurrentPaper = async ({ silent }: { silent: boolean }): Promise<boolean> => {
  const paperId = selectedPaperId.value
  if (!paperId || isPaperReadonly.value) {
    if (!silent && !paperId) {
      ElMessage.warning('请先选择试卷')
    } else if (!silent && isPaperReadonly.value) {
      ElMessage.warning('当前为只读归档卷，请先另存为新组卷')
    }
    return false
  }
  if (!draftTitle.value.trim()) {
    if (!silent) {
      ElMessage.warning('试卷标题不能为空')
    }
    return false
  }

  clearAutoSaveTimer()

  if (activeSavePromise) {
    needsResaveAfterCurrent = true
    return activeSavePromise
  }

  const runSave = async (): Promise<boolean> => {
    savingItems.value = !silent
    autoSaveStatus.value = 'saving'
    needsResaveAfterCurrent = false
    try {
      const payload = buildSavePayload(sections.value)
      const saved = await savePaperItems(paperId, payload)

      // 仅当仍在同一份试卷时回填服务端生成的最新栏目 ID 与卷头元信息，避免打断输入与折叠态
      if (selectedPaperId.value === paperId) {
        suppressAutoSaveWatch = true
        const savedSections = withToSorted(saved.sections ?? []).toSorted(
          (a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0),
        )
        sections.value.forEach((sec, idx) => {
          const matched = savedSections[idx]
          if (matched?.id) {
            sec.id = matched.id
          }
        })
        // 同步回填服务端最新生成的 paperItem.id，便于 AI 助手聚焦题位与提案定位
        const savedItems = withToSorted(saved.items ?? []).toSorted(
          (a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0),
        )
        let flatItemIdx = 0
        for (const sec of sections.value) {
          for (const item of sec.items) {
            const matchedItem = savedItems[flatItemIdx++]
            if (matchedItem?.id) {
              item.id = matchedItem.id
            }
          }
        }
        if (currentPaper.value) {
          currentPaper.value = {
            ...currentPaper.value,
            title: saved.title ?? draftTitle.value,
            region: saved.region ?? draftRegion.value,
            examNotice: saved.examNotice ?? draftExamNotice.value,
            fullScore: saved.fullScore ?? draftFullScore.value,
            duration: saved.duration ?? draftDuration.value,
          }
        }
        const listTarget = paperList.value.find((p) => p.id === paperId)
        if (listTarget) {
          listTarget.title = saved.title ?? draftTitle.value
          listTarget.fullScore = saved.fullScore ?? draftFullScore.value
        }

        if (!needsResaveAfterCurrent) {
          dirty.value = false
          autoSaveStatus.value = 'saved'
          lastSavedTimeText.value = formatSavedClock()
        }
        void nextTick(() => {
          suppressAutoSaveWatch = false
        })
        void refreshSpecification(paperId)
      }

      if (!silent) {
        ElMessage.success('编排已保存')
      }
      return true
    } catch (error) {
      console.error('保存试卷编排失败:', error)
      autoSaveStatus.value = 'error'
      if (!silent) {
        ElMessage.error('保存试卷失败，请稍后重试')
      }
      return false
    } finally {
      savingItems.value = false
      activeSavePromise = null
    }
  }

  activeSavePromise = runSave()
  const ok = await activeSavePromise
  if (ok && needsResaveAfterCurrent && selectedPaperId.value === paperId && dirty.value) {
    return persistCurrentPaper({ silent: true })
  }
  return ok
}

const scheduleAutoSave = (delayMs = 900) => {
  if (suppressAutoSaveWatch || loadingWorkspace.value || !selectedPaperId.value || isPaperReadonly.value) {
    return
  }
  if (!dirty.value || !draftTitle.value.trim()) {
    return
  }
  if (activeSavePromise) {
    needsResaveAfterCurrent = true
    return
  }
  clearAutoSaveTimer()
  autoSaveTimer = setTimeout(() => {
    autoSaveTimer = null
    void persistCurrentPaper({ silent: true })
  }, delayMs)
}

const flushPendingSave = async (): Promise<boolean> => {
  clearAutoSaveTimer()
  if (activeSavePromise) {
    const ok = await activeSavePromise
    if (!ok) return false
  }
  if (dirty.value && selectedPaperId.value && !isPaperReadonly.value && draftTitle.value.trim()) {
    return persistCurrentPaper({ silent: true })
  }
  return true
}

const handleSaveItems = async () => {
  await persistCurrentPaper({ silent: false })
}

const openManualQuestionDialog = (sec: LocalComposeSection) => {
  if (isPaperReadonly.value) return
  manualTargetSectionKey.value = sec.localKey
  manualDialogVisible.value = true
}

const handleManualQuestionCreated = ({ question, score }: { question: QuestionBankItem; score: number }) => {
  const sec =
    sections.value.find((s) => s.localKey === manualTargetSectionKey.value) ?? resolveTargetSection()
  sec.items.push({
    localKey: nextKey('item'),
    itemType: 'STANDALONE',
    questionId: question.id,
    displayNo: String(sec.items.length + 1),
    score,
    title: question.stem,
    questionType: question.questionType,
    difficultyLevel: question.difficultyLevel,
    difficultyValue: question.difficultyValue,
    cognitiveLevel: question.cognitiveLevel,
    coreCompetencies: parseCoreCompetencies(question.coreCompetencies),
    knowledgePointNames: question.knowledgePointNames ?? [],
    subItemOverrides: {},
    question,
    outlineExpanded: true,
  })
  dirty.value = true
}

const handleMoreCommand = (command: string) => {
  if (command === 'spec-drawer') {
    showSpecDrawer.value = true
    return
  }
  if (command === 'spec-rows') {
    showSpecRowsDialog.value = true
    return
  }
  if (command === 'clone') {
    void handleCloneCurrentPaper()
  }
}

const handleOpenFinalPreview = async () => {
  if (!selectedPaperId.value || !currentPaper.value) {
    ElMessage.warning('请先选择试卷')
    return
  }
  if (dirty.value || activeSavePromise) {
    openingPreview.value = true
    try {
      const saved = await flushPendingSave()
      if (!saved) {
        ElMessage.warning('当前编排自动保存失败，请先点击“保存”后再预览最新效果')
        return
      }
    } finally {
      openingPreview.value = false
    }
  }
  previewDialogVisible.value = true
}

const handleExport = async (type: PaperExportType) => {
  if (!selectedPaperId.value || !currentPaper.value) {
    ElMessage.warning('请先选择要导出的试卷')
    return
  }
  if (dirty.value || activeSavePromise) {
    const saved = await flushPendingSave()
    if (!saved) {
      ElMessage.warning('编排自动保存失败，请先点击“保存”后再导出最新文件')
      return
    }
  }

  const title = currentPaper.value.title || `paper_${selectedPaperId.value}`
  const fallbackMap: Record<PaperExportType, string> = {
    'paper-pdf': `${title}-规范试卷.pdf`,
    'answer-pdf': `${title}-参考答案.pdf`,
    paper: `${title}-规范试卷.docx`,
    answer: `${title}-参考答案.docx`,
    'spec-table': `${title}-命题多维细目表.xlsx`,
  }

  exportingType.value = type
  try {
    const response = await exportPaperDocument(selectedPaperId.value, type)
    saveBlobResponse(response, fallbackMap[type])
    ElMessage.success(`已导出：${fallbackMap[type]}`)
  } catch (error) {
    console.error('导出文档失败:', error)
  } finally {
    exportingType.value = null
  }
}

const getAlertClass = (level?: string) => {
  if (level === 'ERROR') return 'border-red-200 bg-red-50 text-red-700'
  if (level === 'WARNING') return 'border-amber-200 bg-amber-50 text-amber-800'
  return 'border-blue-200 bg-blue-50 text-blue-700'
}

// --- AI 命题助手联动与提案写时复制闭环 ---
const ensureSavedBeforeAiFocus = async () => {
  if (dirty.value || activeSavePromise) {
    await flushPendingSave()
  }
}

const openAiRefineForStandalone = async (sec: LocalComposeSection, item: LocalComposeItem) => {
  await ensureSavedBeforeAiFocus()
  const displayNo = String(getStandalonePaperNo(item))
  const summaryTitle = toPlainSummary(item.question?.stem || item.title).slice(0, 36)
  chatFocusContext.value = {
    paperItemId: item.id,
    questionId: item.questionId ?? item.question?.id,
    sectionId: sec.id,
    displayNo,
    label: `第 ${displayNo} 题 · ${summaryTitle}`,
    sectionName: sec.name,
    itemType: 'STANDALONE',
    title: summaryTitle,
  }
  chatDrawerVisible.value = true
  void nextTick(() => chatDrawerRef.value?.focusComposer())
}

const openAiRefineForSubQuestion = async (
  sec: LocalComposeSection,
  item: LocalComposeItem,
  sub: QuestionBankItem,
  subIdx: number,
) => {
  await ensureSavedBeforeAiFocus()
  const displayNo = String(getSubPaperNo(item, sub, subIdx))
  const summaryTitle = toPlainSummary(sub.stem).slice(0, 36)
  chatFocusContext.value = {
    paperItemId: item.id,
    subQuestionId: sub.id,
    groupId: item.groupId ?? item.group?.id,
    questionId: sub.id,
    sectionId: sec.id,
    displayNo,
    label: `第 ${displayNo} 题 · ${summaryTitle}`,
    sectionName: sec.name,
    itemType: 'GROUP',
    title: summaryTitle,
  }
  chatDrawerVisible.value = true
  void nextTick(() => chatDrawerRef.value?.focusComposer())
}

const openAiRefineForGroup = async (sec: LocalComposeSection, item: LocalComposeItem) => {
  await ensureSavedBeforeAiFocus()
  const groupTitle = (item.overrideTitle || item.group?.title || item.title || '情境题组').slice(0, 36)
  chatFocusContext.value = {
    paperItemId: item.id,
    groupId: item.groupId ?? item.group?.id,
    sectionId: sec.id,
    label: `情境题组 · ${groupTitle}`,
    sectionName: sec.name,
    itemType: 'GROUP',
    title: groupTitle,
  }
  chatDrawerVisible.value = true
  void nextTick(() => chatDrawerRef.value?.focusComposer())
}

/**
 * 细目表合规告警一键交由 AI 诊断修复
 */
const handleDiagnoseSpecAlertsWithAi = async () => {
  const alerts = specTable.value?.alerts ?? []
  if (alerts.length === 0) return
  await ensureSavedBeforeAiFocus()
  showSpecDrawer.value = false
  chatDrawerVisible.value = true
  const alertLines = alerts
    .map((a, idx) => `${idx + 1}. [${a.level || 'WARNING'}] ${a.message}`)
    .join('\n')
  const prompt = `当前试卷的多维细目表体检出现以下 ${alerts.length} 条蓝图合规告警：\n${alertLines}\n\n请先调用细目表工具核对各项指标，给出针对性的诊断结论，并生成可直接应用的改题、换题或加题提案帮我逐项修复。`
  await nextTick()
  void chatDrawerRef.value?.sendQuickPrompt(prompt, null)
}

/**
 * 根据提案载荷在画布中定位目标大题、编排项与子问
 */
const locateProposalTarget = (
  targetPaperItemId?: string | number | null,
  targetSubQuestionId?: string | number | null,
): { section: LocalComposeSection; item: LocalComposeItem; sub: QuestionBankItem | null } | null => {
  const itemIdStr = normalizeEntityId(targetPaperItemId)
  const subIdStr = normalizeEntityId(targetSubQuestionId)

  for (const sec of sections.value) {
    for (const item of sec.items) {
      const matchedItem =
        (itemIdStr && normalizeEntityId(item.id) === itemIdStr) ||
        (itemIdStr && item.itemType === 'STANDALONE' && normalizeEntityId(item.questionId) === itemIdStr)
      if (!matchedItem) continue

      if (subIdStr && item.itemType === 'GROUP' && item.group?.subQuestions?.length) {
        const sub =
          item.group.subQuestions.find(
            (s) =>
              normalizeEntityId(s.id) === subIdStr ||
              normalizeEntityId(getSubSlotKey(s)) === subIdStr,
          ) ?? null
        return { section: sec, item, sub }
      }
      return { section: sec, item, sub: null }
    }
  }

  // 兜底：若仅命中了某个子问 ID（例如 paperItemId 重建后变化），按子问 ID 全局回查
  if (subIdStr) {
    for (const sec of sections.value) {
      for (const item of sec.items) {
        if (item.itemType !== 'GROUP' || !item.group?.subQuestions?.length) continue
        const sub = item.group.subQuestions.find(
          (s) =>
            normalizeEntityId(s.id) === subIdStr ||
            normalizeEntityId(getSubSlotKey(s)) === subIdStr,
        )
        if (sub) {
          return { section: sec, item, sub }
        }
      }
    }
  }
  return null
}

/**
 * 为提案卡片生成当前画布对应题位的实时快照，用于字段级 Diff 展示
 */
const resolveProposalSnapshot = (proposal: PaperChatProposal): ProposalTargetSnapshot | null => {
  const p = proposal.payload

  if (proposal.type === 'CREATE_QUESTION') {
    const createPayload = p as CreateQuestionProposalPayload
    const targetSecId = normalizeEntityId(createPayload.targetSectionId)
    const sec =
      sections.value.find((s) => targetSecId && normalizeEntityId(s.id) === targetSecId) ??
      sections.value.find((s) => s.localKey === targetSectionKey.value) ??
      sections.value[0]
    return sec
      ? {
          displayLabel: `插入至：${sec.name}`,
          itemType: 'STANDALONE',
          sectionName: sec.name,
        }
      : null
  }

  const located = locateProposalTarget(
    p.targetPaperItemId as string | number | undefined,
    p.targetSubQuestionId as string | number | undefined,
  )
  if (!located) return null

  const { item, sub } = located
  if (proposal.type === 'UPDATE_GROUP_MATERIAL' || (item.itemType === 'GROUP' && !sub)) {
    const groupTitle = item.overrideTitle || item.group?.title || item.title
    return {
      displayLabel: `情境题组 · ${groupTitle}`,
      itemType: 'GROUP',
      groupTitle,
      sharedMaterial: item.overrideSharedMaterial ?? item.group?.sharedMaterial ?? '',
    }
  }

  const q = sub ?? item.question
  if (!q) return null
  const displayNo = sub
    ? String(getSubPaperNo(item, sub, 0))
    : String(getStandalonePaperNo(item))

  return {
    displayLabel: `第 ${displayNo} 题`,
    itemType: item.itemType,
    stem: q.stem,
    options: q.options ?? null,
    answer: q.answer ?? null,
    analysis: q.analysis ?? null,
    scoringRubric: q.scoringRubric ?? null,
    localMaterial: q.localMaterial ?? null,
    difficultyLevel: q.difficultyLevel ?? null,
    cognitiveLevel: q.cognitiveLevel ?? null,
    knowledgePointNames: q.knowledgePointNames ?? [],
    coreCompetencies: parseCoreCompetencies(q.coreCompetencies),
  }
}

const serializeProposalOptions = (raw?: ProposalOptionsValue | null): string | null => {
  if (raw === undefined || raw === null) return null
  if (typeof raw === 'string') {
    const trimmed = raw.trim()
    return trimmed || null
  }
  return JSON.stringify(raw)
}

const serializeProposalRubric = (raw?: ProposalRubricValue | null): string | null => {
  if (raw === undefined || raw === null) return null
  if (typeof raw === 'string') {
    const trimmed = raw.trim()
    return trimmed || null
  }
  return JSON.stringify(raw)
}

const serializeProposalCompetencies = (raw?: string[] | string | null): string | null => {
  if (raw === undefined || raw === null) return null
  const parsed = parseCoreCompetencies(raw)
  return parsed.length > 0 ? JSON.stringify(parsed) : null
}

const normalizeProposalKnowledgePointIds = (raw?: EntityId[] | null): string[] | null => {
  if (!Array.isArray(raw) || raw.length === 0) return null
  const ids = Array.from(new Set(raw.map((id) => normalizeEntityId(id)).filter(Boolean)))
  return ids.length > 0 ? ids : null
}

const confirmOverwriteOnHashMismatch = async (targetDesc: string): Promise<boolean> => {
  try {
    await ElMessageBox.confirm(
      `「${targetDesc}」在 AI 生成提案后已被手动修改（内容摘要已变更）。继续应用将以 AI 提案内容在本卷生成新副本覆盖该题位，原公共母题不受影响，是否继续？`,
      '检测到题目已手动修改',
      {
        type: 'warning',
        confirmButtonText: '仍以 AI 提案覆盖',
        cancelButtonText: '取消应用',
      },
    )
    return true
  } catch {
    return false
  }
}

/**
 * 统一执行 AI 提案「应用到本卷」（严格写时复制，绝不修改公共原母题；含 baseHash 防脏写校验）
 */
const handleApplyChatProposal = async ({
  sessionId,
  messageId,
  proposal,
}: ApplyProposalEventPayload) => {
  if (!selectedPaperId.value) return
  if (isPaperReadonly.value) {
    ElMessage.warning('当前为只读归档卷，请先点击「另存为新组卷」后再应用 AI 提案')
    return
  }
  if (applyingProposalIds.value.has(proposal.proposalId)) return

  const nextApplying = new Set(applyingProposalIds.value)
  nextApplying.add(proposal.proposalId)
  applyingProposalIds.value = nextApplying

  try {
    let appliedQuestionId: string | undefined
    let affectedItem: LocalComposeItem | null = null

    if (proposal.type === 'UPDATE_QUESTION') {
      const p = proposal.payload as UpdateQuestionProposalPayload
      const located = locateProposalTarget(p.targetPaperItemId, p.targetSubQuestionId)
      const targetQuestion = located?.sub ?? located?.item.question ?? null
      if (!located || !targetQuestion) {
        ElMessage.warning('当前画布未找到目标题位（可能已被移出），无法应用该提案')
        return
      }
      affectedItem = located.item

      // 1. baseHash 防脏写校验
      if (proposal.baseHash) {
        const currentHash = await computeQuestionBaseHash({
          stem: targetQuestion.stem,
          options: targetQuestion.options,
          answer: targetQuestion.answer,
          analysis: targetQuestion.analysis,
          scoringRubric: targetQuestion.scoringRubric,
        })
        if (currentHash !== proposal.baseHash) {
          const label = located.sub
            ? `第 ${getSubPaperNo(located.item, located.sub, 0)} 题`
            : `第 ${getStandalonePaperNo(located.item)} 题`
          const confirmed = await confirmOverwriteOnHashMismatch(label)
          if (!confirmed) return
        }
      }

      // 2. 严格写时复制：基于原题字段叠加 AI 提案改动，通过 createQuestionV2 创建全新派生副本（绝不修改原公共母题）
      const nextOptions =
        p.optionsJson !== undefined
          ? serializeProposalOptions(p.optionsJson)
          : p.options !== undefined
            ? serializeProposalOptions(p.options)
            : (targetQuestion.options ?? null)
      const nextRubric =
        p.scoringRubric !== undefined
          ? serializeProposalRubric(p.scoringRubric)
          : (targetQuestion.scoringRubric ?? null)
      const nextCompetencies =
        p.coreCompetencies !== undefined
          ? serializeProposalCompetencies(p.coreCompetencies)
          : (targetQuestion.coreCompetencies ?? null)
      const rawDiff =
        p.difficultyValue !== undefined && p.difficultyValue !== null
          ? Number(p.difficultyValue)
          : targetQuestion.difficultyValue != null && String(targetQuestion.difficultyValue).trim() !== ''
            ? Number(targetQuestion.difficultyValue)
            : null

      const createPayload: QuestionSavePayload = {
        groupId: null,
        subOrder: 0,
        localMaterial:
          p.localMaterial !== undefined
            ? p.localMaterial?.trim() || null
            : (targetQuestion.localMaterial ?? null),
        subject: targetQuestion.subject ?? currentPaper.value?.subject ?? null,
        grade: targetQuestion.grade ?? currentPaper.value?.grade ?? null,
        questionType: p.questionType || targetQuestion.questionType,
        stem: p.stem?.trim() ? p.stem : targetQuestion.stem,
        options: nextOptions,
        answer: p.answer !== undefined ? (p.answer ?? null) : (targetQuestion.answer ?? null),
        scoringRubric: nextRubric,
        analysis:
          p.analysis !== undefined ? (p.analysis ?? null) : (targetQuestion.analysis ?? null),
        difficultyValue: rawDiff !== null && Number.isFinite(rawDiff) ? rawDiff : null,
        difficultyLevel: p.difficultyLevel ?? targetQuestion.difficultyLevel ?? null,
        cognitiveLevel: p.cognitiveLevel ?? targetQuestion.cognitiveLevel ?? null,
        thinkingLevel: p.thinkingLevel ?? targetQuestion.thinkingLevel ?? null,
        contextType: p.contextType ?? targetQuestion.contextType ?? null,
        coreCompetencies: nextCompetencies,
        recommendedScore:
          p.recommendedScore != null
            ? Number(p.recommendedScore)
            : targetQuestion.recommendedScore != null
              ? Number(targetQuestion.recommendedScore)
              : null,
        sourceYear: targetQuestion.sourceYear ?? currentPaper.value?.year ?? null,
        sourceRegion: targetQuestion.sourceRegion ?? draftRegion.value ?? null,
        sourcePaperType: targetQuestion.sourcePaperType ?? currentPaper.value?.paperType ?? null,
        status: targetQuestion.status ?? 'APPROVED',
        knowledgePointIds:
          normalizeProposalKnowledgePointIds(p.knowledgePointIds) ??
          (targetQuestion.knowledgePointIds ?? []),
      }

      const created = await createQuestionV2(createPayload)
      appliedQuestionId = created.id

      // 3. 复用画布写时复制替换：子问写入 replacementQuestionId，独立题替换 questionId
      if (located.sub) {
        replaceSubQuestionOnCanvas(located.sub.id, created)
      } else {
        replaceStandaloneOnCanvas(targetQuestion.id, created)
      }
    } else if (proposal.type === 'UPDATE_GROUP_MATERIAL') {
      const p = proposal.payload as UpdateGroupMaterialProposalPayload
      const located = locateProposalTarget(p.targetPaperItemId)
      const existingGroup = located?.item.group
      if (!located || located.item.itemType !== 'GROUP' || !existingGroup) {
        ElMessage.warning('当前画布未找到目标情境题组，无法应用该提案')
        return
      }
      const item = located.item
      affectedItem = item
      const currentTitle = item.overrideTitle || existingGroup.title || item.title
      const currentMaterial = item.overrideSharedMaterial ?? existingGroup.sharedMaterial ?? ''

      if (proposal.baseHash) {
        const currentHash = await computeGroupMaterialBaseHash({
          title: currentTitle,
          sharedMaterial: currentMaterial,
        })
        if (currentHash !== proposal.baseHash) {
          const confirmed = await confirmOverwriteOnHashMismatch(currentTitle || '情境题组材料')
          if (!confirmed) return
        }
      }

      const nextTitle = p.overrideTitle?.trim() || currentTitle
      const nextMaterial = p.overrideSharedMaterial?.trim() || currentMaterial
      if (p.overrideTitle?.trim()) {
        item.overrideTitle = p.overrideTitle.trim()
        item.title = p.overrideTitle.trim()
      }
      if (p.overrideSharedMaterial?.trim()) {
        item.overrideSharedMaterial = p.overrideSharedMaterial.trim()
      }
      item.group = {
        ...existingGroup,
        title: nextTitle,
        sharedMaterial: nextMaterial,
      }
      dirty.value = true
    } else if (proposal.type === 'CREATE_QUESTION') {
      const p = proposal.payload as CreateQuestionProposalPayload
      const targetSecId = normalizeEntityId(p.targetSectionId)
      const targetSec =
        sections.value.find((s) => targetSecId && normalizeEntityId(s.id) === targetSecId) ??
        resolveTargetSection()
      const score = p.score != null && Number(p.score) > 0 ? Number(p.score) : 2

      const createPayload: QuestionSavePayload = {
        groupId: null,
        subOrder: 0,
        localMaterial: p.localMaterial?.trim() || null,
        subject: currentPaper.value?.subject ?? 'BIOLOGY',
        grade: currentPaper.value?.grade ?? null,
        questionType: p.questionType || 'SINGLE_CHOICE',
        stem: p.stem?.trim() || '（AI 新增试题）',
        options: serializeProposalOptions(p.options),
        answer: p.answer ?? null,
        scoringRubric: serializeProposalRubric(p.scoringRubric),
        analysis: p.analysis ?? null,
        difficultyValue:
          p.difficultyValue != null && Number.isFinite(Number(p.difficultyValue))
            ? Number(p.difficultyValue)
            : null,
        difficultyLevel: p.difficultyLevel ?? 'MEDIUM',
        cognitiveLevel: p.cognitiveLevel ?? null,
        thinkingLevel: p.thinkingLevel ?? null,
        contextType: p.contextType ?? null,
        coreCompetencies: serializeProposalCompetencies(p.coreCompetencies),
        recommendedScore: score,
        sourceYear: currentPaper.value?.year ?? null,
        sourceRegion: draftRegion.value || currentPaper.value?.region || null,
        sourcePaperType: currentPaper.value?.paperType ?? null,
        status: 'DRAFT',
        knowledgePointIds: normalizeProposalKnowledgePointIds(p.knowledgePointIds) ?? [],
      }

      const created = await createQuestionV2(createPayload)
      appliedQuestionId = created.id

      const newComposeItem: LocalComposeItem = {
        localKey: nextKey('item'),
        itemType: 'STANDALONE',
        questionId: created.id,
        displayNo: String(targetSec.items.length + 1),
        score,
        title: created.stem,
        questionType: created.questionType,
        difficultyLevel: created.difficultyLevel,
        difficultyValue: created.difficultyValue,
        cognitiveLevel: created.cognitiveLevel,
        coreCompetencies: parseCoreCompetencies(created.coreCompetencies),
        knowledgePointNames: created.knowledgePointNames ?? [],
        subItemOverrides: {},
        question: created,
        outlineExpanded: true,
      }

      // 支持按 insertAfterDisplayNo 插入到指定题位后
      let insertIdx = targetSec.items.length
      if (p.insertAfterDisplayNo) {
        const afterStr = String(p.insertAfterDisplayNo).trim()
        const matchedIdx = targetSec.items.findIndex(
          (it) =>
            String(it.displayNo).trim() === afterStr ||
            String(getStandalonePaperNo(it)) === afterStr,
        )
        if (matchedIdx >= 0) {
          insertIdx = matchedIdx + 1
        }
      }
      targetSec.items.splice(insertIdx, 0, newComposeItem)
      affectedItem = newComposeItem
      dirty.value = true
    } else if (proposal.type === 'REPLACE_FROM_BANK') {
      const p = proposal.payload as ReplaceFromBankProposalPayload
      const located = locateProposalTarget(p.targetPaperItemId, p.targetSubQuestionId)
      if (!located) {
        ElMessage.warning('当前画布未找到目标题位，无法执行换题提案')
        return
      }
      affectedItem = located.item

      // baseHash 防脏写校验
      if (proposal.baseHash) {
        let currentHash = ''
        let targetDesc = '当前题位'
        if (located.sub) {
          currentHash = await computeQuestionBaseHash({
            stem: located.sub.stem,
            options: located.sub.options,
            answer: located.sub.answer,
            analysis: located.sub.analysis,
            scoringRubric: located.sub.scoringRubric,
          })
          targetDesc = `第 ${getSubPaperNo(located.item, located.sub, 0)} 题`
        } else if (located.item.itemType === 'GROUP' && located.item.group) {
          const groupTitle = located.item.overrideTitle || located.item.group.title || located.item.title
          currentHash = await computeGroupMaterialBaseHash({
            title: groupTitle,
            sharedMaterial: located.item.overrideSharedMaterial ?? located.item.group.sharedMaterial ?? '',
          })
          targetDesc = groupTitle || '情境题组'
        } else if (located.item.question) {
          currentHash = await computeQuestionBaseHash({
            stem: located.item.question.stem,
            options: located.item.question.options,
            answer: located.item.question.answer,
            analysis: located.item.question.analysis,
            scoringRubric: located.item.question.scoringRubric,
          })
          targetDesc = `第 ${getStandalonePaperNo(located.item)} 题`
        }
        if (currentHash && currentHash !== proposal.baseHash) {
          const confirmed = await confirmOverwriteOnHashMismatch(targetDesc)
          if (!confirmed) return
        }
      }

      const candidateGroupId = normalizeEntityId(p.candidateGroupId)
      const candidateQuestionId = normalizeEntityId(p.candidateQuestionId)

      if (candidateGroupId) {
        const group = await getQuestionGroup(candidateGroupId)
        appliedQuestionId = group.id
        const nextOverrides: Record<string, LocalSubOverride> = {}
        for (const sub of group.subQuestions ?? []) {
          nextOverrides[sub.id] = { score: Number(sub.recommendedScore) || 2, hidden: false }
        }
        const totalScore = (group.subQuestions ?? []).reduce(
          (acc, sub) => acc + (Number(sub.recommendedScore) || 2),
          0,
        )
        located.item.itemType = 'GROUP'
        located.item.groupId = group.id
        located.item.questionId = undefined
        located.item.question = null
        located.item.group = group
        located.item.title = group.title
        located.item.questionType = 'COMPOSITE'
        located.item.score = totalScore || located.item.score || 2
        located.item.subItemOverrides = nextOverrides
        located.item.overrideTitle = null
        located.item.overrideSharedMaterial = null
        located.item.coreCompetencies = Array.from(
          new Set((group.subQuestions ?? []).flatMap((sub) => parseCoreCompetencies(sub.coreCompetencies))),
        )
        located.item.knowledgePointNames = Array.from(
          new Set((group.subQuestions ?? []).flatMap((sub) => sub.knowledgePointNames ?? [])),
        )
        dirty.value = true
      } else if (candidateQuestionId) {
        const candidate = await getQuestionV2(candidateQuestionId)
        appliedQuestionId = candidate.id
        if (located.sub) {
          replaceSubQuestionOnCanvas(located.sub.id, candidate)
        } else {
          located.item.itemType = 'STANDALONE'
          located.item.questionId = candidate.id
          located.item.groupId = undefined
          located.item.group = null
          located.item.question = candidate
          located.item.title = candidate.stem
          located.item.questionType = candidate.questionType
          located.item.difficultyLevel = candidate.difficultyLevel
          located.item.difficultyValue = candidate.difficultyValue
          located.item.cognitiveLevel = candidate.cognitiveLevel
          located.item.coreCompetencies = parseCoreCompetencies(candidate.coreCompetencies)
          located.item.knowledgePointNames = candidate.knowledgePointNames ?? []
          dirty.value = true
        }
      } else {
        ElMessage.warning('该换题提案缺少候选试题 ID')
        return
      }
    }

    // 统一落库试卷编排并刷新多维细目表
    const saved = await persistCurrentPaper({ silent: true })
    if (!saved) {
      ElMessage.warning('画布已更新，但试卷编排自动保存失败，请点击顶部「保存」按钮')
      return
    }

    // 回写后端提案状态为 APPLIED 并同步抽屉 UI 徽标
    const appliedPaperItemId = affectedItem?.id
    await updatePaperChatProposalStatus(
      selectedPaperId.value,
      sessionId,
      messageId,
      proposal.proposalId,
      {
        status: 'APPLIED',
        appliedQuestionId,
        appliedPaperItemId,
      },
    )
    chatDrawerRef.value?.markProposalStatus(messageId, proposal.proposalId, 'APPLIED', appliedQuestionId)

    const successTipMap: Record<PaperChatProposal['type'], string> = {
      UPDATE_QUESTION: '已通过写时复制应用到本卷（原公共母题不受影响）',
      UPDATE_GROUP_MATERIAL: '已在本卷覆写情境材料（原题组不受影响）',
      CREATE_QUESTION: '已创建新题并插入当前试卷',
      REPLACE_FROM_BANK: '已从题库替换当前题位',
    }
    ElMessage.success(successTipMap[proposal.type] ?? '提案已应用到本卷')
  } catch (error) {
    console.error('应用 AI 提案失败:', error)
    ElMessage.error('应用 AI 提案失败，请稍后重试')
  } finally {
    const after = new Set(applyingProposalIds.value)
    after.delete(proposal.proposalId)
    applyingProposalIds.value = after
  }
}

watch(
  () => props.paperId,
  (val) => {
    const nextId = val || ''
    if (nextId !== selectedPaperId.value) {
      selectedPaperId.value = nextId
      void loadPaperWorkspace(nextId)
    }
  },
)

watch(dirty, (isDirty) => {
  if (isDirty) {
    scheduleAutoSave()
  }
})

watch(
  [draftTitle, draftRegion, draftFullScore, draftDuration, draftExamNotice, sections],
  () => {
    if (dirty.value) {
      scheduleAutoSave()
    }
  },
  { deep: true },
)

const handleBeforeUnload = (event: BeforeUnloadEvent) => {
  if (!dirty.value && !activeSavePromise) return
  event.preventDefault()
  event.returnValue = ''
}

onBeforeRouteLeave(async () => {
  if (!dirty.value && !activeSavePromise) return true
  const saved = await flushPendingSave()
  if (saved) return true
  try {
    await ElMessageBox.confirm(
      '当前试卷编排自动保存失败，离开页面可能会丢失最后一步操作，确定仍要离开吗？',
      '离开确认',
      {
        type: 'warning',
        confirmButtonText: '仍要离开',
        cancelButtonText: '留在本页',
      },
    )
    return true
  } catch {
    return false
  }
})

onMounted(async () => {
  window.addEventListener('beforeunload', handleBeforeUnload)
  await loadBaseData()
  if (props.paperId) {
    selectedPaperId.value = props.paperId
    await loadPaperWorkspace(props.paperId)
  } else if (paperList.value.length > 0 && !selectedPaperId.value) {
    // 优先默认打开最近一份未归档草稿自组卷
    const preferred = paperList.value.find((p) => p.status !== 'PUBLISHED') ?? paperList.value[0]
    if (preferred) {
      selectedPaperId.value = preferred.id
      await loadPaperWorkspace(preferred.id)
    }
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', handleBeforeUnload)
  clearAutoSaveTimer()
  basketResizeObserver?.disconnect()
  basketResizeObserver = null
  basketInnerEls.clear()
})
</script>

<template>
  <div class="flex w-full flex-1 flex-col gap-5 lg:flex-row">
    <!-- 左栏：已选原题面板（宽度、吸顶与视口高度与题库页左侧知识点目录保持一致） -->
    <aside
      aria-label="已选原题"
      class="flex w-full shrink-0 flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xs lg:sticky lg:top-22 lg:h-[calc(100dvh-6.5rem)] lg:w-72 lg:self-start xl:w-76"
    >
      <div class="flex items-center justify-between gap-2 border-b border-slate-100 px-4 py-3">
        <div class="flex min-w-0 items-center gap-2 text-sm font-semibold text-slate-800">
          <shopping-bag :size="16" class="text-brand-600 shrink-0" aria-hidden="true" />
          <h3 class="truncate text-sm font-semibold text-slate-800">已选原题</h3>
        </div>
        <span class="shrink-0 text-xs text-slate-500 tabular-nums">
          {{ paperStore.count }} 项
        </span>
      </div>

      <!-- 紧凑单行工具栏 -->
      <div v-if="paperStore.count > 0" class="flex items-center justify-between gap-2 border-b border-slate-100 px-4 py-2">
        <button
          type="button"
          class="inline-flex cursor-pointer items-center gap-1 rounded-md border-none bg-transparent px-1 py-0.5 text-xs font-medium text-brand-600 transition-colors hover:bg-brand-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
          @click="goQuestionBank"
        >
          <span>去题库选题</span>
          <arrow-right :size="12" aria-hidden="true" />
        </button>

        <div class="flex items-center gap-1">
          <el-tooltip
            v-if="selectedPaperId && sections.length > 0"
            :content="
              isPaperReadonly
                ? '当前为只读归档卷，请先另存为新组卷后再加入'
                : pendingBasketCount > 0
                  ? `一键全部加入当前大题（待加入 ${pendingBasketCount} 项）`
                  : '已选原题均已在当前试卷中'
            "
            placement="top"
          >
            <button
              type="button"
              :disabled="isPaperReadonly || pendingBasketCount === 0"
              :aria-label="
                isPaperReadonly
                  ? '当前为只读归档卷，不可加入题目'
                  : pendingBasketCount > 0
                    ? `一键全部加入当前大题（待加入 ${pendingBasketCount} 项）`
                    : '已选原题均已在当前试卷中'
              "
              class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-500 transition-colors hover:bg-slate-100 hover:text-brand-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 disabled:cursor-not-allowed disabled:opacity-40"
              @click="handleImportBasket"
            >
              <list-plus :size="15" aria-hidden="true" />
            </button>
          </el-tooltip>

          <el-tooltip content="清空全部已选原题" placement="top">
            <button
              type="button"
              aria-label="清空全部已选原题"
              class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-500 transition-colors hover:bg-red-50 hover:text-red-500 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              @click="handleClearBasket"
            >
              <trash2 :size="14" aria-hidden="true" />
            </button>
          </el-tooltip>
        </div>
      </div>

      <!-- 已选原题纵向滚动列表 -->
      <div
        v-if="paperStore.items.length > 0"
        class="basket-scroll-list max-h-80 min-h-0 flex-1 space-y-2.5 overflow-y-auto overscroll-contain p-3 lg:max-h-none"
      >
        <div
          v-for="item in paperStore.items"
          :key="item.uid"
          class="group rounded-xl border border-slate-200/90 bg-white p-3 transition-colors hover:border-slate-300"
        >
          <div class="flex items-center justify-between gap-2">
            <div class="flex min-w-0 flex-wrap items-center gap-1.5 text-[11px] text-slate-500">
              <span class="rounded-md bg-slate-100 px-1.5 py-0.5 font-medium text-slate-700">
                {{ item.itemType === 'GROUP' ? '情境题组' : $formatEnumLabel(QuestionType.Map, item.questionType || 'STANDALONE') }}
              </span>
              <span v-if="item.itemType === 'GROUP'" class="tabular-nums">
                · {{ item.subQuestionCount }} 问
              </span>
              <span v-else-if="item.difficultyLevel">
                · {{ $formatEnumLabel(DifficultyLevel.Map, item.difficultyLevel) }}
              </span>
              <span class="font-mono tabular-nums">· {{ item.score }} 分</span>
            </div>

            <button
              type="button"
              aria-label="从已选原题移出"
              title="移出"
              class="flex h-6 w-6 shrink-0 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 opacity-0 transition-[color,opacity,background-color] group-focus-within:opacity-100 group-hover:opacity-100 hover:bg-slate-100 hover:text-red-500 focus-visible:opacity-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 [@media(hover:none)]:opacity-100"
              @click="handleRemoveFromBasket(item)"
            >
              <x :size="14" aria-hidden="true" />
            </button>
          </div>

          <!-- 若单题归属于情境大题，提示并支持一键升级为完整大题（带回全部开篇与阶段性材料） -->
          <div
            v-if="getBasketStandaloneGroupId(item)"
            class="mt-1.5 flex items-center justify-between gap-1.5 rounded-lg bg-slate-50 px-2 py-1 text-[11px] text-slate-500"
          >
            <span class="flex min-w-0 items-center gap-1 truncate">
              <layers :size="11" class="shrink-0 text-slate-400" aria-hidden="true" />
              <span class="truncate">{{ getBasketStandaloneGroupTitle(item) }}</span>
            </span>
            <button
              type="button"
              :disabled="upgradingBasketUids.has(item.uid)"
              class="shrink-0 cursor-pointer rounded border-none bg-transparent px-1 py-0.5 text-[11px] font-medium text-brand-600 transition-colors hover:bg-brand-50 disabled:opacity-50"
              title="一键替换为完整情境大题（含全部背景材料与递进子问）"
              @click="handleUpgradeBasketToGroup(item)"
            >
              {{ upgradingBasketUids.has(item.uid) ? '加载中...' : '改为整组' }}
            </button>
          </div>

          <div class="relative mt-2">
            <div
              :class="!expandedBasketUids[item.uid] && overflowBasketUids[item.uid] ? 'max-h-28 overflow-hidden' : ''"
            >
              <div
                :ref="(el) => setBasketInnerRef(item.uid, el)"
                class="basket-card-prose space-y-1.5"
              >
                <markdown-render :content="item.title" />

                <div v-if="getBasketOptions(item).length > 0" class="flex flex-col gap-1 pt-0.5">
                  <div
                    v-for="(opt, optIdx) in getBasketOptions(item)"
                    :key="optIdx"
                    class="basket-option-prose pl-[1.25em] -indent-[1.25em]"
                  >
                    <markdown-render :content="opt.key ? `${opt.key}. ${opt.content}` : opt.content" disable-list />
                  </div>
                </div>
              </div>
            </div>

            <div
              v-if="!expandedBasketUids[item.uid] && overflowBasketUids[item.uid]"
              class="pointer-events-none absolute inset-x-0 bottom-0 h-7 bg-gradient-to-t from-white to-transparent"
              aria-hidden="true"
            ></div>

            <div
              v-if="item.itemType === 'GROUP' && expandedBasketUids[item.uid]"
              class="basket-card-prose mt-2 space-y-1.5 rounded-lg border border-slate-200/80 bg-slate-50/70 p-2 text-[11px]"
            >
              <markdown-render v-if="item.group?.sharedMaterial" :content="item.group.sharedMaterial" />
              <div v-if="item.group?.subQuestions?.length" class="space-y-1.5 border-t border-slate-200/70 pt-1.5">
                <div
                  v-for="(sub, subIdx) in item.group.subQuestions"
                  :key="sub.id"
                  class="flex items-start gap-1.5 text-slate-700"
                >
                  <span class="shrink-0 font-mono font-semibold text-slate-600 tabular-nums">
                    ({{ sub.subOrder ?? subIdx + 1 }})
                  </span>
                  <div class="min-w-0 flex-1">
                    <markdown-render :content="sub.stem" />
                  </div>
                  <span class="shrink-0 text-slate-400 tabular-nums">
                    {{ sub.recommendedScore ?? 2 }}分
                  </span>
                </div>
              </div>
            </div>
          </div>

          <div class="mt-2.5 flex items-center justify-between gap-2 border-t border-slate-100 pt-2">
            <div>
              <button
                v-if="shouldShowBasketExpand(item)"
                type="button"
                class="inline-flex cursor-pointer items-center gap-0.5 rounded border-none bg-transparent px-1 py-0.5 text-[11px] text-slate-500 transition-colors hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
                @click="toggleBasketExpand(item.uid)"
              >
                <span>{{ expandedBasketUids[item.uid] ? '收起' : '展开' }}</span>
                <chevron-up v-if="expandedBasketUids[item.uid]" :size="12" aria-hidden="true" />
                <chevron-down v-else :size="12" aria-hidden="true" />
              </button>
            </div>

            <div class="flex items-center">
              <button
                v-if="!selectedPaperId"
                type="button"
                class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 transition-colors hover:border-brand-300 hover:text-brand-600"
                @click="openCreatePaperDialog(true)"
              >
                新建并加入
              </button>
              <span
                v-else-if="isPaperReadonly"
                class="inline-flex items-center gap-1 py-1 text-[11px] text-slate-400"
                title="当前为只读归档卷，请先另存为新组卷"
              >
                <lock :size="11" aria-hidden="true" />
                <span>只读卷</span>
              </span>
              <button
                v-else-if="!isBasketItemInPaper(item)"
                type="button"
                class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-brand-200/80 bg-brand-50/40 px-2.5 py-1 text-xs font-medium text-brand-600 transition-colors hover:border-brand-300 hover:bg-brand-50"
                @click="handleAddSingleBasketItem(item)"
              >
                <plus :size="12" aria-hidden="true" />
                <span>{{ item.itemType === 'GROUP' && shouldAddGroupAsNewSection ? '作为新大题' : '加入试卷' }}</span>
              </button>
              <span
                v-else
                class="inline-flex items-center gap-1 py-1 text-[11px] font-medium text-slate-400"
              >
                <check-circle2 :size="12" aria-hidden="true" />
                <span>已在卷中</span>
              </span>
            </div>
          </div>
        </div>
      </div>

      <!-- 试题篮空状态 -->
      <div
        v-else
        class="flex min-h-48 flex-1 flex-col items-center justify-center gap-2 px-4 py-8 text-center"
      >
        <div class="flex h-10 w-10 items-center justify-center rounded-xl bg-slate-100 text-slate-400">
          <shopping-bag :size="18" aria-hidden="true" />
        </div>
        <p class="text-xs font-medium text-slate-600">暂未选择原题</p>
        <p class="text-xs leading-relaxed text-slate-400">可前往题库挑选已有题目，或在右侧直接手动编写新题</p>
        <el-button size="small" plain class="mt-2" @click="goQuestionBank">
          前往题库选题
        </el-button>
      </div>
    </aside>

    <!-- 右侧主工作区：紧凑单行工具栏 + 连续纸质试卷画布 -->
    <div class="flex min-w-0 flex-1 flex-col gap-3">
      <!-- 顶部单行工具栏（保持高度与题库页一致，次要项收纳至抽屉与下拉菜单） -->
      <div
        role="toolbar"
        aria-label="试卷编辑工具栏"
        class="flex flex-wrap items-center justify-between gap-2.5 rounded-2xl border border-slate-200 bg-white p-3.5 shadow-2xs"
      >
        <div role="group" aria-label="试卷切换" class="flex min-w-0 flex-1 flex-wrap items-center gap-2 sm:flex-nowrap">
          <el-select
            v-model="selectedPaperId"
            filterable
            clearable
            placeholder="选择我的组卷进行编排"
            class="min-w-[200px] flex-1 sm:max-w-sm"
            :loading="loadingPapers"
            @change="handleSelectPaper"
          >
            <el-option v-for="p in selectorPaperOptions" :key="p.id" :label="p.title" :value="p.id">
              <div class="flex items-center justify-between gap-3">
                <span class="truncate">{{ p.title }}</span>
                <span class="flex shrink-0 items-center gap-1.5 text-[11px] text-slate-400 tabular-nums">
                  <span
                    v-if="p.sourceType === 'UPLOAD' || p.status === 'PUBLISHED'"
                    class="rounded bg-slate-100 px-1.5 py-0.5 text-[10px] font-medium text-slate-500"
                  >
                    归档
                  </span>
                  <span v-else-if="p.subject">
                    {{ $formatEnumLabel(Subject.Map, p.subject) }}
                  </span>
                  <span>{{ p.fullScore ?? 100 }}分</span>
                </span>
              </div>
            </el-option>
          </el-select>

          <el-button plain class="studio-toolbar-btn shrink-0 px-3!" @click="openCreatePaperDialog(paperStore.count > 0)">
            <span class="flex items-center gap-1"><plus :size="15" aria-hidden="true" /> 新建试卷</span>
          </el-button>
        </div>

        <!-- 右侧：双视图切换 + 答案开关 + 细目表分值胶囊 + 保存/克隆 + 导出 + 更多 -->
        <div v-if="currentPaper" role="group" aria-label="视图与保存导出" class="flex flex-wrap items-center gap-2">
          <!-- 卷面 / 大纲 双视图分段切换 -->
          <div
            role="group"
            aria-label="试卷视图模式"
            class="inline-flex h-[38px] items-center rounded-xl border border-slate-200 bg-slate-100/80 p-0.5"
          >
            <button
              type="button"
              :aria-pressed="viewMode === 'paper'"
              class="inline-flex h-full cursor-pointer items-center gap-1 rounded-[9px] border-none px-2.5 text-xs font-medium transition-colors"
              :class="
                viewMode === 'paper'
                  ? 'bg-white text-slate-800 shadow-2xs'
                  : 'bg-transparent text-slate-500 hover:text-slate-700'
              "
              @click="viewMode = 'paper'"
            >
              <file-text :size="13" aria-hidden="true" />
              <span>卷面</span>
            </button>
            <button
              type="button"
              :aria-pressed="viewMode === 'outline'"
              class="inline-flex h-full cursor-pointer items-center gap-1 rounded-[9px] border-none px-2.5 text-xs font-medium transition-colors"
              :class="
                viewMode === 'outline'
                  ? 'bg-white text-slate-800 shadow-2xs'
                  : 'bg-transparent text-slate-500 hover:text-slate-700'
              "
              @click="viewMode = 'outline'"
            >
              <list :size="13" aria-hidden="true" />
              <span>大纲</span>
            </button>
          </div>

          <!-- 卷面模式下支持快速显隐答案与解析 -->
          <el-tooltip
            v-if="viewMode === 'paper'"
            :content="showAnswers ? '隐藏卷面答案与解析' : '在卷面显示参考答案与解析'"
            placement="top"
          >
            <button
              type="button"
              :aria-pressed="showAnswers"
              class="inline-flex h-[38px] cursor-pointer items-center gap-1 rounded-xl border px-2.5 text-xs font-medium transition-colors"
              :class="
                showAnswers
                  ? 'border-slate-300 bg-slate-800 text-white'
                  : 'border-slate-200 bg-white text-slate-600 hover:border-slate-300 hover:text-slate-800'
              "
              @click="showAnswers = !showAnswers"
            >
              <eye v-if="showAnswers" :size="14" aria-hidden="true" />
              <eye-off v-else :size="14" aria-hidden="true" />
              <span>答案</span>
            </button>
          </el-tooltip>

          <span role="separator" aria-orientation="vertical" class="mx-0.5 hidden h-5 w-px bg-slate-200 sm:block"></span>

          <!-- 主按钮：只读归档态为“另存为新组卷”，可编辑态展示轻量自动保存状态与手动“保存” -->
          <el-button
            v-if="isPaperReadonly"
            type="primary"
            class="studio-toolbar-btn px-3.5!"
            :loading="cloningPaper"
            @click="handleCloneCurrentPaper"
          >
            <span class="flex items-center gap-1.5">
              <copy :size="14" aria-hidden="true" /> 另存为新组卷
            </span>
          </el-button>
          <template v-else>
            <span
              v-if="autoSaveStatus === 'saving'"
              class="hidden items-center gap-1 text-xs text-slate-400 xl:inline-flex"
            >
              <loader2 :size="12" class="animate-spin" aria-hidden="true" />
              <span>自动保存中</span>
            </span>
            <span
              v-else-if="autoSaveStatus === 'saved' && !dirty && lastSavedTimeText"
              class="hidden text-xs text-slate-400 tabular-nums xl:inline"
            >
              已自动保存 {{ lastSavedTimeText }}
            </span>
            <span
              v-else-if="autoSaveStatus === 'error' && dirty"
              class="hidden text-xs text-red-500 xl:inline"
            >
              自动保存失败
            </span>
            <el-button
              type="primary"
              class="studio-toolbar-btn px-3.5!"
              :loading="savingItems"
              @click="handleSaveItems"
            >
              <span class="flex items-center gap-1">
                <save :size="15" aria-hidden="true" /> {{ dirty ? '保存*' : '保存' }}
              </span>
            </el-button>
          </template>

          <!-- 预览最终成卷 A4 效果 -->
          <el-button
            plain
            class="studio-toolbar-btn px-3!"
            :disabled="localTotalItems === 0"
            :loading="openingPreview"
            :title="localTotalItems === 0 ? '请先向试卷添加题目后再预览' : '预览最终 A4 成卷效果'"
            @click="handleOpenFinalPreview"
          >
            <span class="flex items-center gap-1">
              <file-search :size="15" aria-hidden="true" />
              <span>预览</span>
            </span>
          </el-button>

          <!-- 导出文档下拉（以 PDF 为主，兼容 Word 与多维细目表） -->
          <el-dropdown trigger="click" :disabled="localTotalItems === 0 || Boolean(exportingType)" @command="handleExport">
            <el-button
              plain
              class="studio-toolbar-btn px-3!"
              :disabled="localTotalItems === 0"
              :loading="Boolean(exportingType)"
              :title="localTotalItems === 0 ? '请先向试卷添加题目后再导出' : '导出试卷 PDF / Word / 细目表'"
            >
              <span class="flex items-center gap-1">
                <download :size="15" aria-hidden="true" />
                <span>导出</span>
                <chevron-down :size="14" aria-hidden="true" />
              </span>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="paper-pdf">
                  <span class="flex items-center gap-2 font-medium text-slate-800">
                    <file-text :size="14" class="text-brand-600" />
                    <span>导出试卷 (.pdf)</span>
                    <span class="rounded bg-brand-50 px-1.5 py-0.5 text-[10px] font-medium text-brand-700">推荐</span>
                  </span>
                </el-dropdown-item>
                <el-dropdown-item command="answer-pdf">
                  <span class="flex items-center gap-2 font-medium text-slate-800">
                    <file-check :size="14" class="text-brand-600" />
                    <span>参考答案 (.pdf)</span>
                  </span>
                </el-dropdown-item>
                <el-dropdown-item divided command="paper">
                  <span class="flex items-center gap-2 text-slate-600"><file-text :size="14" /> 导出试卷 (.docx)</span>
                </el-dropdown-item>
                <el-dropdown-item command="answer">
                  <span class="flex items-center gap-2 text-slate-600"><file-check :size="14" /> 参考答案 (.docx)</span>
                </el-dropdown-item>
                <el-dropdown-item divided command="spec-table">
                  <span class="flex items-center gap-2 text-slate-600"><file-spreadsheet :size="14" /> 命题细目表 (.xlsx)</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>

          <!-- 更多操作菜单（收纳细目表体检与副本另存；有分值未闭环或合规告警时右上角亮徽标） -->
          <el-dropdown trigger="click" placement="bottom-end" @command="handleMoreCommand">
            <el-button
              plain
              aria-label="更多操作与细目表体检"
              :title="
                specTable?.alerts?.length
                  ? `更多操作（当前 ${specTotalScore}/${targetFullScore} 分，${specTable.alerts.length} 条细目表告警）`
                  : `更多操作（当前 ${specTotalScore}/${targetFullScore} 分）`
              "
              class="studio-toolbar-btn relative px-2.5!"
            >
              <more-vertical :size="16" aria-hidden="true" />
              <span
                v-if="specTable?.alerts?.length"
                class="absolute -top-1 -right-1 flex h-4 min-w-4 items-center justify-center rounded-full bg-amber-500 px-1 text-[10px] font-bold text-white shadow-xs tabular-nums"
              >
                {{ specTable.alerts.length }}
              </span>
              <span
                v-else-if="specTotalScore !== targetFullScore"
                class="absolute top-1 right-1 h-2 w-2 rounded-full bg-amber-500"
                aria-hidden="true"
              ></span>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="spec-drawer">
                  <div class="flex w-full min-w-[210px] items-center justify-between gap-3">
                    <span class="flex items-center gap-2"><activity :size="14" class="text-brand-600" /> 细目表体检</span>
                    <span class="flex items-center gap-1.5 text-[11px] tabular-nums">
                      <strong :class="specTotalScore === targetFullScore ? 'text-emerald-600' : 'text-amber-600'">
                        {{ specTotalScore }}/{{ targetFullScore }}分
                      </strong>
                      <span
                        v-if="specTable?.alerts?.length"
                        class="rounded-full bg-amber-100 px-1.5 py-0.5 text-[10px] font-semibold text-amber-800"
                      >
                        {{ specTable.alerts.length }}告警
                      </span>
                    </span>
                  </div>
                </el-dropdown-item>
                <el-dropdown-item :disabled="!specTable?.rows?.length" command="spec-rows">
                  <span class="flex items-center gap-2"><table-properties :size="14" /> 逐题细目表预览</span>
                </el-dropdown-item>
                <el-dropdown-item divided command="clone">
                  <span class="flex items-center gap-2"><copy :size="14" /> 复制副本另存为新组卷</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>

      <!-- 右栏下部：连续纸质试卷画布（方案 A） -->
      <section class="flex min-w-0 flex-1 flex-col">
        <article
          v-if="selectedPaperId && currentPaper"
          v-loading="loadingWorkspace"
          class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xs"
        >
          <!-- 1. 卷头区（归档横幅 + 主标题 + 副标题/卷头设置 + 可选考生注意） -->
          <paper-canvas-header
            v-model:title="draftTitle"
            v-model:region="draftRegion"
            v-model:full-score="draftFullScore"
            v-model:duration="draftDuration"
            v-model:exam-notice="draftExamNotice"
            :paper="currentPaper"
            :readonly="isPaperReadonly"
            :readonly-reason="readonlyReason"
            :cloning="cloningPaper"
            :region-options="regionOptions"
            @dirty="dirty = true"
            @clone="handleCloneCurrentPaper"
          />

          <!-- 2. 大题与题目连续纸面流 -->
          <div class="divide-y divide-slate-200/80">
            <div
              v-for="(sec, sIdx) in sections"
              :key="sec.localKey"
              class="group/sec relative px-5 py-6 transition-colors sm:px-8"
              :class="
                !isPaperReadonly && sections.length > 1 && targetSectionKey === sec.localKey
                  ? 'bg-brand-50/15'
                  : ''
              "
              @click="!isPaperReadonly && (targetSectionKey = sec.localKey)"
            >
              <!-- 多于 1 个大题时，在当前入卷目标大题左侧显示极细竖条指示 -->
              <div
                v-if="!isPaperReadonly && sections.length > 1 && targetSectionKey === sec.localKey"
                class="bg-brand-500/75 absolute inset-y-4 left-0 w-0.5 rounded-r"
                aria-hidden="true"
              ></div>

              <!-- 大题标题行（无双层边框套娃，左侧与下方材料及小题严格齐平） -->
              <div class="flex flex-wrap items-center justify-between gap-2 pb-3.5">
                <div class="flex min-w-0 flex-1 items-center gap-2">
                  <input
                    v-if="!isPaperReadonly"
                    v-model="sec.name"
                    type="text"
                    aria-label="大题名称"
                    placeholder="大题名称（如：一、选择题）"
                    class="-ml-1.5 min-w-[200px] flex-1 rounded-md border border-transparent bg-transparent px-1.5 py-0.5 text-[15px] font-bold text-slate-900 transition-colors hover:border-slate-200 hover:bg-slate-50 focus:border-brand-400 focus:bg-white focus:outline-none sm:max-w-md"
                    @input="dirty = true"
                  />
                  <h2 v-else class="text-[15px] font-bold text-slate-900">
                    {{ sec.name }}
                  </h2>
                </div>

                <!-- 大题右侧：统计 + Hover 浮现的大题操作 -->
                <div class="flex shrink-0 items-center gap-2 text-xs text-slate-500">
                  <span
                    v-if="!isPaperReadonly && sections.length > 1 && targetSectionKey === sec.localKey"
                    class="rounded-md bg-slate-100 px-1.5 py-0.5 text-[11px] font-medium text-slate-600"
                  >
                    当前入卷区
                  </span>
                  <span class="font-mono tabular-nums">
                    共 {{ getSectionQuestionCount(sec) }} 题 · {{ getSectionTotalScore(sec) }} 分
                  </span>

                  <div
                    v-if="!isPaperReadonly"
                    class="flex items-center gap-0.5 opacity-0 transition-opacity group-focus-within/sec:opacity-100 group-hover/sec:opacity-100 [@media(hover:none)]:opacity-100"
                  >
                    <el-tooltip
                      v-if="!isMergedSingleGroupSection(sec)"
                      :content="sec.description ? '编辑大题背景材料 / 说明' : '添加大题背景材料（支持图片与表格）'"
                      placement="top"
                    >
                      <button
                        type="button"
                        aria-label="编辑大题材料"
                        class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700"
                        @click.stop="openSectionMaterialEditor(sec)"
                      >
                        <file-plus2 :size="13" aria-hidden="true" />
                      </button>
                    </el-tooltip>
                    <button
                      v-if="sections.length > 1"
                      type="button"
                      title="大题上移"
                      aria-label="大题上移"
                      :disabled="sIdx === 0"
                      class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700 disabled:opacity-30"
                      @click.stop="moveSection(sIdx, -1)"
                    >
                      <arrow-up :size="13" aria-hidden="true" />
                    </button>
                    <button
                      v-if="sections.length > 1"
                      type="button"
                      title="大题下移"
                      aria-label="大题下移"
                      :disabled="sIdx === sections.length - 1"
                      class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700 disabled:opacity-30"
                      @click.stop="moveSection(sIdx, 1)"
                    >
                      <arrow-down :size="13" aria-hidden="true" />
                    </button>
                    <button
                      v-if="sections.length > 1"
                      type="button"
                      title="删除大题"
                      aria-label="删除大题"
                      class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 transition-colors hover:bg-red-50 hover:text-red-500"
                      @click.stop="removeSection(sIdx)"
                    >
                      <trash2 :size="13" aria-hidden="true" />
                    </button>
                  </div>
                </div>
              </div>

              <!-- 普通大题背景材料（纯白纸面与小题左右齐平，Hover 浮现收起与编辑操作） -->
              <details
                v-if="viewMode === 'paper' && !isMergedSingleGroupSection(sec) && sec.description?.trim()"
                open
                class="paper-inline-details group/mat relative mb-4"
              >
                <summary
                  class="paper-inline-summary flex cursor-pointer list-none items-center gap-1.5 text-xs text-slate-400 select-none hover:text-slate-700"
                >
                  <span class="details-collapsed-label inline-flex items-center gap-1 rounded-lg border border-dashed border-slate-200 px-2.5 py-1 text-slate-500">
                    <chevron-right :size="12" aria-hidden="true" />
                    <span>已折叠材料，点击展开</span>
                  </span>
                  <span class="details-open-toolbar inline-flex items-center gap-1 rounded-lg border border-slate-200/80 bg-white/95 px-1.5 py-0.5 shadow-2xs backdrop-blur-xs">
                    <span class="inline-flex items-center gap-0.5 px-1 text-[11px] text-slate-500 hover:text-slate-800">
                      <chevron-up :size="12" aria-hidden="true" />
                      <span>收起</span>
                    </span>
                    <button
                      v-if="!isPaperReadonly"
                      type="button"
                      class="inline-flex cursor-pointer items-center gap-0.5 rounded border-none bg-transparent px-1 py-0.5 text-[11px] text-slate-500 hover:bg-slate-100 hover:text-slate-800"
                      @click.stop.prevent="openSectionMaterialEditor(sec)"
                    >
                      <pencil :size="11" aria-hidden="true" />
                      <span>编辑</span>
                    </button>
                  </span>
                </summary>
                <div class="paper-canvas-prose paper-material-prose">
                  <markdown-render :content="sec.description" />
                </div>
              </details>

              <!-- 空大题引导 -->
              <div
                v-if="sec.items.length === 0"
                class="flex flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-slate-200 px-4 py-8 text-center text-xs text-slate-500"
              >
                <p>
                  {{
                    isPaperReadonly
                      ? '该大题下暂无试题'
                      : '该大题暂无题目，可从左侧“已选原题”点击加入，或直接手动编写新题'
                  }}
                </p>
                <el-button v-if="!isPaperReadonly" size="small" plain @click.stop="openManualQuestionDialog(sec)">
                  <span class="flex items-center gap-1"><plus :size="14" aria-hidden="true" /> 手动编写新题</span>
                </el-button>
              </div>

              <!-- ==================== 视图一：卷面模式（默认，所见即所得连续阅读） ==================== -->
              <div v-else-if="viewMode === 'paper'" class="space-y-6">
                <div
                  v-for="(item, iIdx) in sec.items"
                  :key="item.localKey"
                  class="group/item relative"
                >
                  <!-- A. 情境题组渲染 -->
                  <template v-if="item.itemType === 'GROUP'">
                    <!-- 非同名合并大题时，渲染极简中性灰题组头；同名唯一题组自动去重 -->
                    <div
                      v-if="!isMergedSingleGroupSection(sec)"
                      class="mb-2.5 flex flex-wrap items-center justify-between gap-2"
                    >
                      <div class="flex min-w-0 items-center gap-2">
                        <span class="rounded-md bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-700">
                          {{ item.group?.title || item.title }}
                        </span>
                        <span class="text-xs text-slate-400 tabular-nums">
                          共 {{ getVisibleSubQuestions(item).length }} 问 · {{ item.score }} 分
                        </span>
                      </div>

                      <div
                        v-if="!isPaperReadonly"
                        class="flex items-center gap-0.5 opacity-0 transition-opacity group-focus-within/item:opacity-100 group-hover/item:opacity-100 [@media(hover:none)]:opacity-100"
                      >
                        <el-tooltip content="AI 精修此情境题组" placement="top">
                          <button
                            type="button"
                            aria-label="AI 精修此情境题组"
                            class="inline-flex h-6 cursor-pointer items-center gap-0.5 rounded-md border-none bg-transparent px-1.5 text-[11px] font-medium text-brand-600 hover:bg-brand-50"
                            @click.stop="openAiRefineForGroup(sec, item)"
                          >
                            <deep-seek-icon :size="13" />
                            <span>AI 精修</span>
                          </button>
                        </el-tooltip>
                        <el-tooltip
                          :content="item.group?.sharedMaterial ? '编辑开篇背景材料' : '添加开篇背景材料'"
                          placement="top"
                        >
                          <button
                            type="button"
                            aria-label="编辑开篇背景材料"
                            class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-100 hover:text-slate-700"
                            @click.stop="openGroupSharedMaterialEditor(item)"
                          >
                            <pencil :size="12" aria-hidden="true" />
                          </button>
                        </el-tooltip>
                        <button
                          type="button"
                          title="上移题组"
                          aria-label="上移题组"
                          :disabled="iIdx === 0"
                          class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-100 hover:text-slate-700 disabled:opacity-30"
                          @click.stop="moveItem(sec, iIdx, -1)"
                        >
                          <arrow-up :size="13" aria-hidden="true" />
                        </button>
                        <button
                          type="button"
                          title="下移题组"
                          aria-label="下移题组"
                          :disabled="iIdx === sec.items.length - 1"
                          class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-100 hover:text-slate-700 disabled:opacity-30"
                          @click.stop="moveItem(sec, iIdx, 1)"
                        >
                          <arrow-down :size="13" aria-hidden="true" />
                        </button>
                        <button
                          type="button"
                          title="从试卷移出题组"
                          aria-label="从试卷移出题组"
                          class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-red-50 hover:text-red-500"
                          @click.stop="removeItem(sec, iIdx)"
                        >
                          <trash2 :size="13" aria-hidden="true" />
                        </button>
                      </div>
                    </div>

                    <!-- 共享背景材料：纯白纸面与大题/小题严格左右对齐，保留原生 <details open> 折叠与页内搜索 -->
                    <details
                      v-if="item.group?.sharedMaterial"
                      open
                      class="paper-inline-details group/mat relative mb-4"
                    >
                      <summary
                        class="paper-inline-summary flex cursor-pointer list-none items-center gap-1.5 text-xs text-slate-400 select-none hover:text-slate-700"
                      >
                        <span class="details-collapsed-label inline-flex items-center gap-1 rounded-lg border border-dashed border-slate-200 px-2.5 py-1 text-slate-500">
                          <chevron-right :size="12" aria-hidden="true" />
                          <span>已折叠材料，点击展开</span>
                        </span>
                        <span class="details-open-toolbar inline-flex items-center gap-1 rounded-lg border border-slate-200/80 bg-white/95 px-1.5 py-0.5 shadow-2xs backdrop-blur-xs">
                          <span class="inline-flex items-center gap-0.5 px-1 text-[11px] text-slate-500 hover:text-slate-800">
                            <chevron-up :size="12" aria-hidden="true" />
                            <span>收起</span>
                          </span>
                          <button
                            type="button"
                            title="用 AI 精修或改写开篇背景材料"
                            class="inline-flex cursor-pointer items-center gap-0.5 rounded border-none bg-transparent px-1 py-0.5 text-[11px] font-medium text-brand-600 hover:bg-brand-50"
                            @click.stop.prevent="openAiRefineForGroup(sec, item)"
                          >
                            <deep-seek-icon :size="12" />
                            <span>AI 精修</span>
                          </button>
                          <button
                            type="button"
                            title="原地编辑开篇背景材料（支持上传/粘贴图片与表格）"
                            class="inline-flex cursor-pointer items-center gap-0.5 rounded border-none bg-transparent px-1 py-0.5 text-[11px] text-slate-500 hover:bg-slate-100 hover:text-slate-800"
                            @click.stop.prevent="openGroupSharedMaterialEditor(item)"
                          >
                            <pencil :size="11" aria-hidden="true" />
                            <span>编辑</span>
                          </button>
                          <button
                            v-if="isMergedSingleGroupSection(sec) && !isPaperReadonly"
                            type="button"
                            title="从本大题移出该情境题组"
                            class="inline-flex cursor-pointer items-center gap-0.5 rounded border-none bg-transparent px-1 py-0.5 text-[11px] text-slate-400 hover:bg-red-50 hover:text-red-500"
                            @click.stop.prevent="removeItem(sec, iIdx)"
                          >
                            <trash2 :size="11" aria-hidden="true" />
                            <span>移出</span>
                          </button>
                        </span>
                      </summary>

                      <div class="paper-canvas-prose paper-material-prose">
                        <markdown-render :content="item.group.sharedMaterial" />
                      </div>
                    </details>

                    <!-- 情境题组递进子问列表（仅显示本卷可见子问） -->
                    <div v-if="item.group?.subQuestions?.length" class="space-y-4">
                      <div
                        v-for="(sub, subIdx) in getVisibleSubQuestions(item)"
                        :key="sub.id"
                        class="group/sub -mx-2.5 cursor-pointer rounded-xl px-2.5 py-2 transition-colors hover:bg-slate-50/90"
                        @click="handleSubQuestionClick(item, sub, $event)"
                        @contextmenu.prevent="openSubQuestionDetail(item, sub, 'view')"
                      >
                        <!-- 阶段性局部补充材料（纯白纸面无底色标签，Hover 右上角浮现编辑按钮） -->
                        <div
                          v-if="sub.localMaterial"
                          class="group/lmat relative mb-3"
                          @click.stop
                        >
                          <button
                            type="button"
                            title="编辑此段材料"
                            class="absolute top-0 right-0 z-10 inline-flex cursor-pointer items-center gap-0.5 rounded-lg border border-slate-200/80 bg-white/95 px-2 py-0.5 text-[11px] text-slate-500 opacity-0 shadow-2xs backdrop-blur-xs transition-opacity group-hover/lmat:opacity-100 hover:border-slate-300 hover:text-slate-800 [@media(hover:none)]:opacity-100"
                            @click.stop="openQuestionLocalMaterialEditor(sub, String(getSubPaperNo(item, sub, subIdx)), item)"
                          >
                            <pencil :size="11" aria-hidden="true" />
                            <span>编辑</span>
                          </button>
                          <div class="paper-canvas-prose paper-material-prose">
                            <markdown-render :content="sub.localMaterial" />
                          </div>
                        </div>

                        <div class="flex items-start gap-2.5">
                          <!-- 题号 -->
                          <span class="mt-0.5 shrink-0 font-mono text-sm font-semibold text-slate-800 tabular-nums">
                            {{ getSubPaperNo(item, sub, subIdx) }}.
                          </span>

                          <!-- 题干、选项与可选答案 -->
                          <div class="min-w-0 flex-1">
                            <div class="paper-canvas-prose">
                              <markdown-render :content="sub.stem" />
                            </div>

                            <!-- 单列选项列表 -->
                            <div
                              v-if="parseQuestionOptions(sub.options).length > 0"
                              class="mt-2 flex flex-col gap-1.5"
                            >
                              <div
                                v-for="(opt, optIdx) in parseQuestionOptions(sub.options)"
                                :key="optIdx"
                                class="paper-option-prose pl-[1.35em] -indent-[1.35em]"
                              >
                                <markdown-render
                                  :content="opt.key ? `${opt.key}. ${opt.content}` : opt.content"
                                  disable-list
                                />
                              </div>
                            </div>

                            <!-- 卷面参考答案与采分点（开启“答案”开关时展示） -->
                            <div
                              v-if="showAnswers && (sub.answer || sub.analysis || parseScoringRubric(sub.scoringRubric).length > 0)"
                              class="mt-3 space-y-1.5 border-l-2 border-slate-300 bg-slate-50/70 py-2 pr-3 pl-3 text-xs text-slate-700"
                            >
                              <div v-if="sub.answer" class="flex items-start gap-1.5">
                                <span class="shrink-0 font-semibold text-slate-600">参考答案：</span>
                                <div class="paper-answer-prose min-w-0 flex-1">
                                  <markdown-render :content="sub.answer" />
                                </div>
                              </div>
                              <div v-if="parseScoringRubric(sub.scoringRubric).length > 0" class="space-y-0.5">
                                <span class="font-semibold text-slate-600">采分点：</span>
                                <ul class="list-disc space-y-0.5 pl-4 text-slate-600">
                                  <li v-for="(rp, rpIdx) in parseScoringRubric(sub.scoringRubric)" :key="rpIdx">
                                    {{ rp.point }}
                                    <span v-if="rp.score != null" class="font-mono text-slate-500 tabular-nums">（{{ rp.score }} 分）</span>
                                  </li>
                                </ul>
                              </div>
                              <div v-if="sub.analysis" class="flex items-start gap-1.5">
                                <span class="shrink-0 font-semibold text-slate-600">解析：</span>
                                <div class="paper-answer-prose min-w-0 flex-1 text-slate-600">
                                  <markdown-render :content="sub.analysis" />
                                </div>
                              </div>
                            </div>
                          </div>

                          <!-- 右侧退居二线的属性与轻操作：题型灰标 + 无框内联分值 + Hover 编辑 -->
                          <div class="flex shrink-0 items-center gap-1.5 pt-0.5">
                            <span class="hidden rounded bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-500 sm:inline-block">
                              {{ $formatEnumLabel(QuestionType.Map, sub.questionType) }}
                            </span>

                            <!-- 无框内联分值输入（失焦即纯纸面文本，点击直接改分） -->
                            <label
                              v-if="!isPaperReadonly"
                              class="inline-flex items-center gap-0.5 rounded-md border border-transparent px-1 py-0.5 text-xs text-slate-500 transition-colors hover:border-slate-200 hover:bg-white focus-within:border-brand-400 focus-within:bg-white"
                              title="点击修改该小题分值"
                              @click.stop
                            >
                              <input
                                :value="getSubScore(item, sub)"
                                type="number"
                                min="0"
                                max="50"
                                step="1"
                                :aria-label="`第 ${getSubPaperNo(item, sub, subIdx)} 题分值`"
                                class="w-8 border-none bg-transparent text-right font-mono text-xs font-medium text-slate-700 tabular-nums focus:outline-none"
                                @input="handleSubScoreNativeInput(item, getSubSlotKey(sub), $event)"
                              />
                              <span class="text-[11px] text-slate-400">分</span>
                            </label>
                            <span v-else class="font-mono text-xs text-slate-500 tabular-nums">
                              {{ getSubScore(item, sub) }} 分
                            </span>

                            <!-- Hover 浮现的轻量操作：AI 精修 + 插入前置材料 + 编辑原题 + 本卷隐藏裁剪 -->
                            <div
                              class="flex items-center gap-0.5 opacity-0 transition-opacity group-focus-within/sub:opacity-100 group-hover/sub:opacity-100 [@media(hover:none)]:opacity-100"
                            >
                              <el-tooltip content="AI 精修本题" placement="top">
                                <button
                                  type="button"
                                  aria-label="AI 精修本题"
                                  class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-brand-600 hover:bg-brand-50"
                                  @click.stop="openAiRefineForSubQuestion(sec, item, sub, subIdx)"
                                >
                                  <deep-seek-icon :size="14" />
                                </button>
                              </el-tooltip>

                              <el-tooltip
                                :content="sub.localMaterial ? '编辑此题前置阶段性材料' : '在此题前插入阶段性材料 / 图表'"
                                placement="top"
                              >
                                <button
                                  type="button"
                                  aria-label="编辑前置材料"
                                  class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/70 hover:text-slate-700"
                                  @click.stop="openQuestionLocalMaterialEditor(sub, String(getSubPaperNo(item, sub, subIdx)), item)"
                                >
                                  <file-plus2 :size="13" aria-hidden="true" />
                                </button>
                              </el-tooltip>

                              <el-tooltip content="查看 / 在线编辑此题" placement="top">
                                <button
                                  type="button"
                                  aria-label="编辑原题"
                                  class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/70 hover:text-slate-700"
                                  @click.stop="openSubQuestionDetail(item, sub, 'edit')"
                                >
                                  <square-pen :size="13" aria-hidden="true" />
                                </button>
                              </el-tooltip>

                              <el-tooltip
                                v-if="!isPaperReadonly"
                                content="移出试卷"
                                placement="top"
                              >
                                <button
                                  type="button"
                                  aria-label="移出试卷"
                                  class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-red-50 hover:text-red-500"
                                  @click.stop="toggleSubHidden(item, sub, true)"
                                >
                                  <trash2 :size="13" aria-hidden="true" />
                                </button>
                              </el-tooltip>
                            </div>
                          </div>
                        </div>
                      </div>

                      <!-- 原大题未入选子问补回条（克制折叠，支持按需补回本卷） -->
                      <details
                        v-if="getHiddenSubQuestions(item).length > 0"
                        class="paper-material-details rounded-xl border border-dashed border-slate-200 bg-slate-50/50 px-3.5 py-2 text-xs text-slate-500"
                      >
                        <summary
                          class="flex cursor-pointer list-none items-center justify-between gap-2 select-none hover:text-slate-700"
                        >
                          <span class="inline-flex items-center gap-1.5">
                            <chevron-right :size="12" class="details-chevron shrink-0 transition-transform" aria-hidden="true" />
                            <span>原大题还有 {{ getHiddenSubQuestions(item).length }} 问未加入本卷</span>
                          </span>
                          <button
                            v-if="!isPaperReadonly"
                            type="button"
                            class="inline-flex cursor-pointer items-center gap-1 rounded border-none bg-transparent px-1.5 py-0.5 text-[11px] font-medium text-brand-600 hover:bg-brand-50"
                            @click.stop.prevent="restoreAllHiddenSubs(item)"
                          >
                            <rotate-ccw :size="11" aria-hidden="true" />
                            <span>全部加回</span>
                          </button>
                        </summary>
                        <div class="mt-2 space-y-1 border-t border-slate-200/70 pt-2">
                          <div
                            v-for="hSub in getHiddenSubQuestions(item)"
                            :key="hSub.id"
                            class="flex items-center justify-between gap-2 rounded-lg bg-white px-2.5 py-1.5"
                          >
                            <span class="truncate text-slate-500">
                              （原第 {{ hSub.subOrder ?? '?' }} 问）{{ toPlainSummary(hSub.stem) }}
                            </span>
                            <button
                              v-if="!isPaperReadonly"
                              type="button"
                              class="shrink-0 cursor-pointer rounded border border-slate-200 bg-white px-2 py-0.5 text-[11px] font-medium text-slate-700 hover:border-brand-300 hover:text-brand-600"
                              @click.stop="toggleSubHidden(item, hSub, false)"
                            >
                              加回本卷
                            </button>
                          </div>
                        </div>
                      </details>
                    </div>
                  </template>

                  <!-- B. 独立母题渲染 -->
                  <template v-else>
                    <div
                      class="group/q -mx-2.5 cursor-pointer rounded-xl px-2.5 py-2 transition-colors hover:bg-slate-50/90"
                      @click="handleStandaloneClick(item, $event)"
                      @contextmenu.prevent="openQuestionDetail(item.question, 'view')"
                    >
                      <!-- 独立题前置阶段性补充材料（纯白纸面无底色标签，Hover 右上角浮现编辑按钮） -->
                      <div
                        v-if="item.question?.localMaterial"
                        class="group/lmat relative mb-3"
                        @click.stop
                      >
                        <button
                          type="button"
                          title="编辑此段材料"
                          class="absolute top-0 right-0 z-10 inline-flex cursor-pointer items-center gap-0.5 rounded-lg border border-slate-200/80 bg-white/95 px-2 py-0.5 text-[11px] text-slate-500 opacity-0 shadow-2xs backdrop-blur-xs transition-opacity group-hover/lmat:opacity-100 hover:border-slate-300 hover:text-slate-800 [@media(hover:none)]:opacity-100"
                          @click.stop="openQuestionLocalMaterialEditor(item.question, String(getStandalonePaperNo(item)))"
                        >
                          <pencil :size="11" aria-hidden="true" />
                          <span>编辑</span>
                        </button>
                        <div class="paper-canvas-prose paper-material-prose">
                          <markdown-render :content="item.question.localMaterial" />
                        </div>
                      </div>
                      <div class="flex items-start gap-2.5">
                        <span class="mt-0.5 shrink-0 font-mono text-sm font-semibold text-slate-800 tabular-nums">
                          {{ getStandalonePaperNo(item) }}.
                        </span>

                        <div class="min-w-0 flex-1">
                          <div class="paper-canvas-prose">
                            <markdown-render :content="item.question?.stem || item.title" />
                          </div>

                          <div
                            v-if="parseQuestionOptions(item.question?.options).length > 0"
                            class="mt-2 flex flex-col gap-1.5"
                          >
                            <div
                              v-for="(opt, optIdx) in parseQuestionOptions(item.question?.options)"
                              :key="optIdx"
                              class="paper-option-prose pl-[1.35em] -indent-[1.35em]"
                            >
                              <markdown-render
                                :content="opt.key ? `${opt.key}. ${opt.content}` : opt.content"
                                disable-list
                              />
                            </div>
                          </div>

                          <!-- 卷面参考答案与采分点 -->
                          <div
                            v-if="
                              showAnswers &&
                                item.question &&
                                (item.question.answer ||
                                  item.question.analysis ||
                                  parseScoringRubric(item.question.scoringRubric).length > 0)
                            "
                            class="mt-3 space-y-1.5 border-l-2 border-slate-300 bg-slate-50/70 py-2 pr-3 pl-3 text-xs text-slate-700"
                          >
                            <div v-if="item.question.answer" class="flex items-start gap-1.5">
                              <span class="shrink-0 font-semibold text-slate-600">参考答案：</span>
                              <div class="paper-answer-prose min-w-0 flex-1">
                                <markdown-render :content="item.question.answer" />
                              </div>
                            </div>
                            <div
                              v-if="parseScoringRubric(item.question.scoringRubric).length > 0"
                              class="space-y-0.5"
                            >
                              <span class="font-semibold text-slate-600">采分点：</span>
                              <ul class="list-disc space-y-0.5 pl-4 text-slate-600">
                                <li
                                  v-for="(rp, rpIdx) in parseScoringRubric(item.question.scoringRubric)"
                                  :key="rpIdx"
                                >
                                  {{ rp.point }}
                                  <span v-if="rp.score != null" class="font-mono text-slate-500 tabular-nums">（{{ rp.score }} 分）</span>
                                </li>
                              </ul>
                            </div>
                            <div v-if="item.question.analysis" class="flex items-start gap-1.5">
                              <span class="shrink-0 font-semibold text-slate-600">解析：</span>
                              <div class="paper-answer-prose min-w-0 flex-1 text-slate-600">
                                <markdown-render :content="item.question.analysis" />
                              </div>
                            </div>
                          </div>
                        </div>

                        <!-- 右侧属性、内联分值与 Hover 操作条 -->
                        <div class="flex shrink-0 items-center gap-1 pt-0.5">
                          <span class="hidden rounded bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-500 sm:inline-block">
                            {{ $formatEnumLabel(QuestionType.Map, item.questionType || 'STANDALONE') }}
                          </span>

                          <label
                            v-if="!isPaperReadonly"
                            class="inline-flex items-center gap-0.5 rounded-md border border-transparent px-1 py-0.5 text-xs text-slate-500 transition-colors hover:border-slate-200 hover:bg-white focus-within:border-brand-400 focus-within:bg-white"
                            title="点击修改分值"
                            @click.stop
                          >
                            <input
                              :value="item.score"
                              type="number"
                              min="0"
                              max="100"
                              step="1"
                              :aria-label="`第 ${getStandalonePaperNo(item)} 题分值`"
                              class="w-8 border-none bg-transparent text-right font-mono text-xs font-medium text-slate-700 tabular-nums focus:outline-none"
                              @input="handleStandaloneScoreInput(item, $event)"
                            />
                            <span class="text-[11px] text-slate-400">分</span>
                          </label>
                          <span v-else class="font-mono text-xs text-slate-500 tabular-nums">
                            {{ item.score }} 分
                          </span>

                          <div
                            class="flex items-center gap-0.5 opacity-0 transition-opacity group-focus-within/q:opacity-100 group-hover/q:opacity-100 [@media(hover:none)]:opacity-100"
                          >
                            <el-tooltip content="AI 精修本题" placement="top">
                              <button
                                type="button"
                                aria-label="AI 精修本题"
                                class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-brand-600 hover:bg-brand-50"
                                @click.stop="openAiRefineForStandalone(sec, item)"
                              >
                                <deep-seek-icon :size="14" />
                              </button>
                            </el-tooltip>

                            <el-tooltip
                              :content="item.question?.localMaterial ? '编辑此题前置材料' : '在此题前插入阶段性材料 / 图表'"
                              placement="top"
                            >
                              <button
                                type="button"
                                aria-label="编辑前置材料"
                                class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/70 hover:text-slate-700"
                                @click.stop="openQuestionLocalMaterialEditor(item.question, String(getStandalonePaperNo(item)))"
                              >
                                <file-plus2 :size="13" aria-hidden="true" />
                              </button>
                            </el-tooltip>

                            <el-tooltip content="在线编辑原题" placement="top">
                              <button
                                type="button"
                                aria-label="编辑原题"
                                class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/70 hover:text-slate-700"
                                @click.stop="openQuestionDetail(item.question, 'edit')"
                              >
                                <square-pen :size="13" aria-hidden="true" />
                              </button>
                            </el-tooltip>

                            <template v-if="!isPaperReadonly">
                              <button
                                type="button"
                                title="上移"
                                aria-label="上移题目"
                                :disabled="iIdx === 0"
                                class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/70 hover:text-slate-700 disabled:opacity-30"
                                @click.stop="moveItem(sec, iIdx, -1)"
                              >
                                <arrow-up :size="13" aria-hidden="true" />
                              </button>
                              <button
                                type="button"
                                title="下移"
                                aria-label="下移题目"
                                :disabled="iIdx === sec.items.length - 1"
                                class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/70 hover:text-slate-700 disabled:opacity-30"
                                @click.stop="moveItem(sec, iIdx, 1)"
                              >
                                <arrow-down :size="13" aria-hidden="true" />
                              </button>
                              <button
                                type="button"
                                title="移出试卷"
                                aria-label="移出试卷"
                                class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-red-50 hover:text-red-500"
                                @click.stop="removeItem(sec, iIdx)"
                              >
                                <trash2 :size="13" aria-hidden="true" />
                              </button>
                            </template>
                          </div>
                        </div>
                      </div>
                    </div>
                  </template>
                </div>
              </div>

              <!-- ==================== 视图二：大纲模式（紧凑调序与快速配分） ==================== -->
              <div v-else class="space-y-2">
                <div
                  v-for="(item, iIdx) in sec.items"
                  :key="item.localKey"
                  class="rounded-xl border border-slate-200/80 bg-slate-50/40 px-3 py-2"
                >
                  <div class="flex flex-wrap items-center justify-between gap-2">
                    <div
                      class="flex min-w-0 flex-1 cursor-pointer items-center gap-2"
                      @click="item.itemType === 'STANDALONE' ? openQuestionDetail(item.question, 'view') : (item.outlineExpanded = !item.outlineExpanded)"
                      @contextmenu.prevent="item.itemType === 'STANDALONE' && openQuestionDetail(item.question, 'view')"
                    >
                      <el-input
                        v-if="!isPaperReadonly"
                        v-model="item.displayNo"
                        size="small"
                        class="w-16! shrink-0"
                        placeholder="题号"
                        @click.stop
                        @input="dirty = true"
                      />
                      <span v-else class="w-12 shrink-0 font-mono text-xs font-semibold text-slate-600 tabular-nums">
                        {{ item.displayNo }}
                      </span>

                      <span class="shrink-0 rounded bg-slate-200/70 px-1.5 py-0.5 text-[11px] font-medium text-slate-700">
                        {{
                          item.itemType === 'GROUP'
                            ? `题组 · ${getVisibleSubQuestions(item).length}问`
                            : $formatEnumLabel(QuestionType.Map, item.questionType || 'STANDALONE')
                        }}
                      </span>

                      <span class="truncate text-xs font-medium text-slate-700">
                        {{ toPlainSummary(item.itemType === 'GROUP' ? (item.group?.title || item.title) : (item.question?.stem || item.title)) }}
                      </span>
                    </div>

                    <div class="flex shrink-0 items-center gap-1.5">
                      <el-input-number
                        v-if="!isPaperReadonly"
                        v-model="item.score"
                        size="small"
                        :min="0"
                        :max="100"
                        :step="1"
                        controls-position="right"
                        class="w-20!"
                        @change="dirty = true"
                      />
                      <span v-else class="font-mono text-xs text-slate-500 tabular-nums">{{ item.score }} 分</span>

                      <button
                        v-if="item.itemType === 'GROUP' && item.group?.subQuestions?.length"
                        type="button"
                        class="inline-flex h-7 cursor-pointer items-center gap-0.5 rounded-md border-none bg-transparent px-1.5 text-xs text-slate-500 hover:bg-slate-200/60 hover:text-slate-800"
                        @click="item.outlineExpanded = !item.outlineExpanded"
                      >
                        <chevron-up v-if="item.outlineExpanded" :size="13" aria-hidden="true" />
                        <chevron-down v-else :size="13" aria-hidden="true" />
                      </button>
                      <template v-else>
                        <button
                          type="button"
                          title="AI 精修此题"
                          aria-label="AI 精修此题"
                          class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-brand-600 hover:bg-brand-50"
                          @click="openAiRefineForStandalone(sec, item)"
                        >
                          <deep-seek-icon :size="14" />
                        </button>
                        <button
                          type="button"
                          title="查看 / 编辑原题"
                          aria-label="查看或编辑原题"
                          class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/60 hover:text-slate-700"
                          @click="openQuestionDetail(item.question, 'edit')"
                        >
                          <square-pen :size="13" aria-hidden="true" />
                        </button>
                      </template>

                      <template v-if="!isPaperReadonly">
                        <button
                          type="button"
                          title="上移"
                          aria-label="上移"
                          :disabled="iIdx === 0"
                          class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/60 hover:text-slate-700 disabled:opacity-30"
                          @click="moveItem(sec, iIdx, -1)"
                        >
                          <arrow-up :size="13" aria-hidden="true" />
                        </button>
                        <button
                          type="button"
                          title="下移"
                          aria-label="下移"
                          :disabled="iIdx === sec.items.length - 1"
                          class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-200/60 hover:text-slate-700 disabled:opacity-30"
                          @click="moveItem(sec, iIdx, 1)"
                        >
                          <arrow-down :size="13" aria-hidden="true" />
                        </button>
                        <button
                          type="button"
                          title="移出试卷"
                          aria-label="移出试卷"
                          class="flex h-7 w-7 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-red-50 hover:text-red-500"
                          @click="removeItem(sec, iIdx)"
                        >
                          <trash2 :size="13" aria-hidden="true" />
                        </button>
                      </template>
                    </div>
                  </div>

                  <!-- 大纲模式下的子问紧凑分值列表 -->
                  <div
                    v-if="item.itemType === 'GROUP' && item.outlineExpanded && item.group?.subQuestions?.length"
                    class="mt-2 space-y-1 border-t border-slate-200/70 pt-2 pl-4"
                  >
                    <div
                      v-for="(sub, subIdx) in getVisibleSubQuestions(item)"
                      :key="sub.id"
                      class="flex items-center justify-between gap-2 rounded-lg bg-white px-2.5 py-1.5 text-xs transition-colors hover:bg-slate-50"
                      @click="openSubQuestionDetail(item, sub, 'view')"
                      @contextmenu.prevent="openSubQuestionDetail(item, sub, 'view')"
                    >
                      <div class="flex min-w-0 flex-1 cursor-pointer items-center gap-2">
                        <span class="shrink-0 font-mono font-semibold text-slate-600 tabular-nums">
                          {{ getSubPaperNo(item, sub, subIdx) }}.
                        </span>
                        <span class="shrink-0 rounded bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-600">
                          {{ $formatEnumLabel(QuestionType.Map, sub.questionType) }}
                        </span>
                        <span class="truncate text-slate-700">{{ toPlainSummary(sub.stem) }}</span>
                      </div>

                      <div class="flex shrink-0 items-center gap-1.5" @click.stop>
                        <el-input-number
                          v-if="!isPaperReadonly"
                          :model-value="getSubScore(item, sub)"
                          size="small"
                          :min="0"
                          :max="50"
                          controls-position="right"
                          class="w-20!"
                          @update:model-value="(val: number | undefined) => handleSubScoreChange(item, getSubSlotKey(sub), val)"
                        />
                        <span v-else class="font-mono text-slate-500 tabular-nums">{{ getSubScore(item, sub) }} 分</span>
                        <button
                          type="button"
                          title="AI 精修此题"
                          aria-label="AI 精修此题"
                          class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-brand-600 hover:bg-brand-50"
                          @click="openAiRefineForSubQuestion(sec, item, sub, subIdx)"
                        >
                          <deep-seek-icon :size="13" />
                        </button>
                        <button
                          type="button"
                          title="编辑此题"
                          aria-label="编辑此题"
                          class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-slate-100 hover:text-slate-700"
                          @click="openSubQuestionDetail(item, sub, 'edit')"
                        >
                          <square-pen :size="12" aria-hidden="true" />
                        </button>
                        <button
                          v-if="!isPaperReadonly"
                          type="button"
                          title="移出试卷"
                          aria-label="移出试卷"
                          class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 hover:bg-red-50 hover:text-red-500"
                          @click="toggleSubHidden(item, sub, true)"
                        >
                          <trash2 :size="12" aria-hidden="true" />
                        </button>
                      </div>
                    </div>

                    <div
                      v-if="getHiddenSubQuestions(item).length > 0"
                      class="flex items-center justify-between rounded-lg border border-dashed border-slate-200 px-2.5 py-1 text-[11px] text-slate-400"
                    >
                      <span>原大题还有 {{ getHiddenSubQuestions(item).length }} 问未加入本卷</span>
                      <button
                        v-if="!isPaperReadonly"
                        type="button"
                        class="cursor-pointer border-none bg-transparent text-[11px] font-medium text-brand-600 hover:underline"
                        @click="restoreAllHiddenSubs(item)"
                      >
                        全部加回
                      </button>
                    </div>
                  </div>
                </div>
              </div>

              <!-- 大题内手动编写新题入口（仅可编辑态） -->
              <div v-if="!isPaperReadonly && sec.items.length > 0" class="mt-4 pt-1">
                <button
                  type="button"
                  class="flex w-full cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-dashed border-slate-200 bg-transparent py-2 text-xs font-medium text-slate-400 transition-colors hover:border-brand-300 hover:bg-brand-50/30 hover:text-brand-600"
                  @click.stop="openManualQuestionDialog(sec)"
                >
                  <plus :size="13" aria-hidden="true" />
                  <span>在本大题中手动编写新题</span>
                </button>
              </div>
            </div>
          </div>

          <!-- 试卷底部添加大题按钮（仅可编辑态） -->
          <div v-if="!isPaperReadonly" class="border-t border-slate-200/80 bg-slate-50/40 px-5 py-3.5 sm:px-8">
            <button
              type="button"
              class="flex w-full cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-dashed border-slate-300 bg-white py-2.5 text-xs font-medium text-slate-600 transition-colors hover:border-brand-400 hover:bg-brand-50/30 hover:text-brand-600"
              @click="addSection"
            >
              <plus :size="15" aria-hidden="true" />
              <span>添加大题</span>
            </button>
          </div>
        </article>

        <!-- 未选中试卷引导空状态 -->
        <page-empty-state
          v-else
          :icon="FileText"
          title="请选择我的组卷，或新建一份试卷开始编排"
          description="历史上传原卷已归档保护，可前往试卷管理页查看并一键另存为新组卷；也可直接从左侧已选原题创建新卷"
        >
          <template #actions>
            <el-button
              v-if="paperStore.count > 0"
              type="primary"
              @click="openCreatePaperDialog(true)"
            >
              <span class="flex items-center gap-1"><plus :size="15" /> 从左侧已选原题新建试卷</span>
            </el-button>
            <el-button
              :type="paperStore.count > 0 ? 'default' : 'primary'"
              @click="openCreatePaperDialog(false)"
            >
              <span class="flex items-center gap-1"><plus :size="15" /> 新建空白试卷</span>
            </el-button>
          </template>
        </page-empty-state>
      </section>
    </div>

    <!-- 右下角悬浮 DeepSeek 命题助手圆钮（挂入全局浮动栈，与“回到顶部”中轴对齐且底部零留白） -->
    <teleport to="#floating-action-slot">
      <transition name="fade">
        <el-tooltip
          v-if="currentPaper && !chatDrawerVisible"
          content="DeepSeek 命题助手"
          placement="left"
        >
          <button
            type="button"
            aria-label="打开 DeepSeek 命题助手"
            class="flex h-11 w-11 cursor-pointer items-center justify-center rounded-full border border-[#4D6BFE]/25 bg-white/95 shadow-lg shadow-[#4D6BFE]/15 backdrop-blur-md transition-all duration-200 hover:-translate-y-0.5 hover:border-[#4D6BFE]/60 hover:bg-white hover:shadow-xl hover:shadow-[#4D6BFE]/25 active:scale-95"
            @click="chatDrawerVisible = true"
          >
            <deep-seek-icon :size="22" />
          </button>
        </el-tooltip>
      </transition>
    </teleport>

    <!-- 右侧可折叠、可拖拽宽度的 AI 命题助手抽屉 -->
    <paper-chat-drawer
      ref="chatDrawerRef"
      v-model:visible="chatDrawerVisible"
      v-model:focus-context="chatFocusContext"
      :paper-id="selectedPaperId"
      :paper-title="draftTitle || currentPaper?.title"
      :readonly="isPaperReadonly"
      :applying-proposal-ids="applyingProposalIds"
      :resolve-proposal-snapshot="resolveProposalSnapshot"
      @apply-proposal="handleApplyChatProposal"
    />

    <!-- 右侧滑出式多维细目表体检抽屉 -->
    <el-drawer
      v-model="showSpecDrawer"
      title="多维细目表实时体检"
      size="440px"
      append-to-body
    >
      <div class="space-y-4">
        <div class="flex items-center justify-between">
          <span class="flex items-center gap-1.5 text-sm font-bold text-slate-800">
            <table-properties :size="16" class="text-brand-600" />
            蓝图指标与分布校验
          </span>
          <el-button
            v-if="specTable?.rows?.length"
            size="small"
            type="primary"
            link
            @click="showSpecRowsDialog = true"
          >
            <span class="tabular-nums">查看逐题细目表 ({{ specTable.rows.length }})</span>
          </el-button>
        </div>

        <div class="grid grid-cols-3 gap-2">
          <div class="rounded-xl border border-slate-100 bg-slate-50 p-3 text-center">
            <div class="text-[11px] text-slate-500">总分闭环</div>
            <div
              class="mt-1 font-mono text-lg font-bold tabular-nums"
              :class="specTotalScore === targetFullScore ? 'text-green-600' : 'text-amber-600'"
            >
              {{ specTotalScore }}
              <span class="text-xs font-normal text-slate-500">/ {{ targetFullScore }}</span>
            </div>
          </div>
          <div class="rounded-xl border border-slate-100 bg-slate-50 p-3 text-center">
            <div class="text-[11px] text-slate-500">预估 P 值</div>
            <div class="mt-1 font-mono text-lg font-bold text-brand-600 tabular-nums">
              {{ specEstimatedP }}
            </div>
          </div>
          <div class="rounded-xl border border-slate-100 bg-slate-50 p-3 text-center">
            <div class="text-[11px] text-slate-500">编排题数</div>
            <div class="mt-1 font-mono text-lg font-bold text-slate-800 tabular-nums">
              {{ specTable?.totalQuestionCount ?? localTotalItems }}
            </div>
          </div>
        </div>

        <div
          v-if="currentPaper?.paperType || currentBlueprintConfig?.templateName"
          class="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-slate-50 px-3 py-2 text-xs text-slate-600"
        >
          <span v-if="currentPaper?.paperType">
            类型：<strong>{{ $formatEnumLabel(PaperType.Map, currentPaper.paperType) }}</strong>
          </span>
          <span
            v-if="
              currentBlueprintConfig?.targetPValueMin != null && currentBlueprintConfig?.targetPValueMax != null
            "
            class="tabular-nums"
          >
            目标 P 值：{{ currentBlueprintConfig.targetPValueMin }} ~ {{ currentBlueprintConfig.targetPValueMax }}
          </span>
        </div>

        <div v-if="specTable?.alerts && specTable.alerts.length > 0" class="space-y-2">
          <div class="flex items-center justify-between gap-2">
            <span class="text-xs font-bold text-slate-600">蓝图合规告警</span>
            <button
              type="button"
              class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-brand-200 bg-brand-50 px-2.5 py-1 text-[11px] font-semibold text-brand-700 transition-colors hover:border-brand-300 hover:bg-brand-100/70"
              @click="handleDiagnoseSpecAlertsWithAi"
            >
              <deep-seek-icon :size="13" />
              <span>交给 AI 诊断修复</span>
            </button>
          </div>
          <div
            v-for="(alert, aIdx) in specTable.alerts"
            :key="aIdx"
            class="flex items-start gap-2 rounded-xl border px-3 py-2 text-xs"
            :class="getAlertClass(alert.level)"
          >
            <alert-triangle :size="14" class="mt-0.5 shrink-0" />
            <span>{{ alert.message }}</span>
          </div>
        </div>
        <div
          v-else-if="specTable"
          class="flex items-center gap-2 rounded-xl border border-green-200 bg-green-50 px-3 py-2 text-xs text-green-700"
        >
          <check-circle2 :size="14" class="shrink-0" />
          <span>各项多维细目表指标符合蓝图目标</span>
        </div>

        <div v-if="normalizedDifficultyStats.length > 0" class="space-y-2">
          <div class="text-xs font-bold text-slate-600">难度梯度比例</div>
          <div v-for="stat in normalizedDifficultyStats" :key="stat.code || stat.label" class="space-y-1 text-xs">
            <div class="flex justify-between text-slate-600">
              <span>{{ stat.label }}</span>
              <span class="font-mono tabular-nums">
                {{ stat.score }}分 ({{ Math.round((stat.actualRatio ?? 0) * 100) / 100 }}%
                <template v-if="stat.targetRatio != null"> / 目标 {{ stat.targetRatio }}%</template>)
              </span>
            </div>
            <el-progress
              :percentage="Math.min(100, Math.round(stat.actualRatio ?? 0))"
              :show-text="false"
              :stroke-width="6"
            />
          </div>
        </div>

        <div v-if="normalizedCognitiveStats.length > 0" class="space-y-2">
          <div class="text-xs font-bold text-slate-600">认知水平分布 (A/B/C/D)</div>
          <div class="grid grid-cols-2 gap-2">
            <div
              v-for="cog in normalizedCognitiveStats"
              :key="cog.code || cog.label"
              class="rounded-lg border border-slate-100 bg-slate-50 px-2.5 py-1.5 text-xs"
            >
              <div class="truncate text-slate-500">{{ cog.label }}</div>
              <div class="mt-0.5 font-mono font-bold text-slate-800 tabular-nums">{{ cog.score }} 分</div>
            </div>
          </div>
        </div>

        <div v-if="normalizedCompetencyCoverage.length > 0" class="space-y-2">
          <div class="text-xs font-bold text-slate-600">核心素养覆盖统计</div>
          <div class="flex flex-wrap gap-1.5">
            <el-tag
              v-for="item in normalizedCompetencyCoverage"
              :key="item.name"
              size="small"
              type="info"
              effect="plain"
              class="tabular-nums"
            >
              {{ item.name }} × {{ item.count }}
            </el-tag>
          </div>
        </div>
      </div>
    </el-drawer>

    <!-- 新建组卷弹窗（含上海行政区级联选择） -->
    <create-paper-dialog
      v-model="createDialogVisible"
      :loading="creatingPaper"
      :basket-count="paperStore.count"
      :default-include-basket="includeBasketInNewPaper"
      :region-options="regionOptions"
      @submit="handleCreatePaperSubmit"
    />

    <!-- 逐题细目表预览弹窗 -->
    <el-dialog
      v-model="showSpecRowsDialog"
      class="max-h-[90vh]! w-[calc(100%-2rem)]! max-w-6xl!"
      header-class="p-0!"
      align-center
      append-to-body
      :show-close="false"
    >
      <template #header>
        <div class="flex items-center justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
          <h3 class="text-base font-bold text-slate-800">逐题命题多维细目表预览</h3>
          <button
            type="button"
            aria-label="关闭弹窗"
            class="cursor-pointer border-none bg-transparent text-slate-500 hover:text-slate-700"
            @click="showSpecRowsDialog = false"
          >
            <x :size="20" aria-hidden="true" />
          </button>
        </div>
      </template>

      <el-table :data="specTable?.rows || []" border stripe max-height="65vh" size="small">
        <el-table-column prop="displayNo" label="题号" width="56" align="center" />
        <el-table-column prop="sectionName" label="大题栏目" min-width="150" show-overflow-tooltip />
        <el-table-column prop="questionType" label="题型" width="76">
          <template #default="{ row }">
            {{ $formatEnumLabel(QuestionType.Map, row.questionType) }}
          </template>
        </el-table-column>
        <el-table-column prop="score" label="分值" width="56" align="center" />
        <el-table-column prop="difficultyValue" label="P值" width="58" align="center" />
        <el-table-column prop="difficultyLevel" label="难度" width="66">
          <template #default="{ row }">
            {{ $formatEnumLabel(DifficultyLevel.Map, row.difficultyLevel) }}
          </template>
        </el-table-column>
        <el-table-column prop="cognitiveLevel" label="认知水平" width="126">
          <template #default="{ row }">
            {{ formatCognitiveLabel(row.cognitiveLevel) }}
          </template>
        </el-table-column>
        <el-table-column label="核心素养" min-width="145">
          <template #default="{ row }">
            <div class="flex flex-wrap gap-1">
              <el-tag v-for="c in row.coreCompetencies || []" :key="c" size="small" type="info" effect="plain">
                {{ c }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="知识点" min-width="230">
          <template #default="{ row }">
            <div class="flex flex-wrap gap-1">
              <el-tag
                v-for="k in row.knowledgePoints || []"
                :key="k"
                size="small"
                type="info"
                effect="plain"
                class="h-auto! max-w-full whitespace-normal! py-0.5 leading-snug"
              >
                {{ k }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 手动编写新题弹窗（与在线编辑统一为双栏命题工作台） -->
    <manual-question-dialog
      v-model="manualDialogVisible"
      :default-subject="currentPaper?.subject"
      :default-grade="currentPaper?.grade"
      :default-region="draftRegion || currentPaper?.region"
      :default-year="currentPaper?.year"
      :default-paper-type="currentPaper?.paperType"
      :section-name="manualTargetSection?.name"
      @created="handleManualQuestionCreated"
    />

    <!-- 试题详情 / 在线编辑弹窗（支持点击或右键单题原地查看与修改，组卷页隐藏入篮按钮） -->
    <question-detail-dialog
      v-model="detailDialogVisible"
      :question="detailQuestion"
      :group="detailGroup"
      :initial-mode="detailInitialMode"
      :compose-paper-id="isPaperReadonly ? '' : selectedPaperId"
      :show-basket-actions="false"
      @updated="handleQuestionEdited"
    />

    <!-- 画布原地材料编排弹窗（开篇背景材料 / 任意题前置阶段性材料 / 自建大题材料） -->
    <material-edit-dialog
      v-model="materialDialogVisible"
      :title="materialDialogTitle"
      :subtitle="materialDialogSubtitle"
      :initial-content="materialDialogContent"
      :allow-clear="materialDialogAllowClear"
      :saving="materialDialogSaving"
      :usage="materialDialogUsage"
      :share-scope="materialEditTarget?.mode === 'group-shared' ? 'group-material' : 'question'"
      @save="handleMaterialDialogSave"
    />
    <!-- 最终成卷 A4 效果预览弹窗 -->
    <paper-detail v-model="previewDialogVisible" :paper="currentPaper" />
  </div>
</template>

<style scoped lang="scss">
.studio-toolbar-btn {
  height: 38px !important;
  padding-top: 0 !important;
  padding-bottom: 0 !important;
}

.basket-scroll-list {
  overscroll-behavior: contain;
  scrollbar-gutter: stable;
}

/* 原生 <details> 折叠指示箭头旋转 */
.paper-material-details {
  & > summary::-webkit-details-marker {
    display: none;
  }

  &[open] > summary .details-chevron {
    transform: rotate(90deg);
  }
}

/* 隐藏内联数字输入框默认的浏览器上下微调箭头，保持纸面克制 */
input[type='number']::-webkit-outer-spin-button,
input[type='number']::-webkit-inner-spin-button {
  margin: 0;
  appearance: none;
}

input[type='number'] {
  appearance: textfield;
}

/* 左侧已选原题卡片紧凑排版 */
.basket-card-prose {
  overflow-x: auto;

  :deep(.prose) {
    font-size: 0.75rem;
    line-height: 1.55;
    color: var(--color-slate-800);

    p {
      margin-top: 0;
      margin-bottom: 0.35rem;

      &:last-child {
        margin-bottom: 0;
      }
    }

    table {
      display: table;
      width: 100%;
      margin: 0.4rem 0;
      font-size: 11px;
      line-height: 1.4;
      border-collapse: collapse;
      border: 1px solid var(--color-slate-200);
    }

    th,
    td {
      padding: 0.25rem 0.45rem;
      border: 1px solid var(--color-slate-200);
    }

    th {
      background-color: var(--color-slate-50);
      font-weight: 600;
      color: var(--color-slate-700);
    }

    img {
      max-height: 120px;
      margin: 0.35rem 0;
      border-radius: 0.375rem;
    }
  }
}

.basket-option-prose {
  :deep(.prose) {
    font-size: 11px;
    line-height: 1.5;
    color: var(--color-slate-600);
  }
}

/* 右侧连续纸质画布排版（对齐真实试卷阅读体验） */
.paper-canvas-prose {
  overflow-x: auto;

  :deep(.prose) {
    max-width: none;
    font-size: 0.875rem;
    line-height: 1.75;
    color: var(--color-slate-800);

    p {
      margin-top: 0;
      margin-bottom: 0.5rem;

      &:last-child {
        margin-bottom: 0;
      }
    }

    table {
      display: table;
      width: auto;
      min-width: 60%;
      max-width: 100%;
      margin: 0.65rem 0;
      font-size: 0.8125rem;
      line-height: 1.5;
      border-collapse: collapse;
      border: 1px solid var(--color-slate-200);
    }

    th,
    td {
      padding: 0.35rem 0.65rem;
      border: 1px solid var(--color-slate-200);
    }

    th {
      background-color: var(--color-slate-50);
      font-weight: 600;
      color: var(--color-slate-700);
    }

    img {
      max-width: min(100%, 520px);
      max-height: 360px;
      margin: 0.6rem auto;
      border-radius: 0.375rem;
    }
  }
}

/* 纯白纸面可折叠材料：展开态零占位（Hover 浮现右上角操作条），折叠态显示极简展开提示 */
.paper-inline-details {
  & > summary::-webkit-details-marker {
    display: none;
  }

  &:not([open]) {
    .details-open-toolbar {
      display: none;
    }
  }

  &[open] {
    .details-collapsed-label {
      display: none;
    }

    & > .paper-inline-summary {
      position: absolute;
      top: 0;
      right: 0;
      z-index: 10;
      opacity: 0;
      transition: opacity 0.15s ease;
    }

    &:hover > .paper-inline-summary,
    &:focus-within > .paper-inline-summary {
      opacity: 1;
    }

    @media (hover: none) {
      & > .paper-inline-summary {
        opacity: 1;
      }
    }
  }
}

.paper-material-prose {
  :deep(.prose) {
    p:not(:has(img)) {
      text-indent: 2em;
    }
  }
}

.paper-option-prose {
  :deep(.prose) {
    max-width: none;
    font-size: 0.875rem;
    line-height: 1.65;
    color: var(--color-slate-700);

    p {
      margin: 0;
    }

    img {
      max-height: 180px;
      margin: 0.25rem 0;
    }
  }
}

.paper-answer-prose {
  :deep(.prose) {
    max-width: none;
    font-size: 0.75rem;
    line-height: 1.65;
    color: var(--color-slate-700);

    p {
      margin-top: 0;
      margin-bottom: 0.25rem;

      &:last-child {
        margin-bottom: 0;
      }
    }
  }
}
</style>
