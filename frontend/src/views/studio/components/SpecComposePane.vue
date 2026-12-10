<script setup lang="ts">
import { useRouter } from 'vue-router'
import {
  Activity,
  AlertTriangle,
  ArrowDown,
  ArrowRight,
  ArrowUp,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Download,
  FileCheck,
  FileSpreadsheet,
  FileText,
  Layers,
  ListPlus,
  MoreVertical,
  Plus,
  Save,
  Send,
  ShieldCheck,
  ShoppingBag,
  TableProperties,
  Trash2,
  X,
} from 'lucide-vue-next'
import {
  createPaper,
  exportPaperDocument,
  getPaper,
  getPaperItems,
  getPaperPage,
  savePaperItems,
  updatePaperStatus,
} from '@/api/paper'
import { getPaperSpecification } from '@/api/blueprint'
import { usePaperStore, type PaperBasketItem } from '@/stores/paper'
import PageEmptyState from '@/components/common/PageEmptyState.vue'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import ManualQuestionDialog from './ManualQuestionDialog.vue'
import { Grade, ReviewStatus, Subject } from '@/enums/modules/common'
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
import type { QuestionBankItem, QuestionGroup } from '@/types/question'
import { saveBlobResponse } from '@/utils/file'
import { formatCognitiveLabel, parseCoreCompetencies, parseQuestionOptions } from '@/utils/question'
import type { FormInstance, FormRules } from 'element-plus'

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
  subItemOverrides: Record<string, number>
  question?: QuestionBankItem | null
  group?: QuestionGroup | null
  expanded?: boolean
}

interface LocalComposeSection {
  localKey: string
  id?: string
  name: string
  description: string
  items: LocalComposeItem[]
}

// --- 状态定义 ---
const loadingPapers = ref(false)
const loadingWorkspace = ref(false)
const savingItems = ref(false)
const exportingType = ref<PaperExportType | null>(null)
const dirty = ref(false)

const paperList = ref<Paper[]>([])
const selectedPaperId = ref<string>('')
const currentPaper = ref<Paper | null>(null)
const sections = ref<LocalComposeSection[]>([])
const targetSectionKey = ref<string>('')

const specTable = ref<SpecificationTable | null>(null)
const showSpecDrawer = ref(false)
const showSpecRowsDialog = ref(false)

// 手动编写新题弹窗状态
const manualDialogVisible = ref(false)
const manualTargetSectionKey = ref('')
const manualTargetSection = computed(
  () => sections.value.find((s) => s.localKey === manualTargetSectionKey.value) ?? sections.value[0] ?? null,
)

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

// 新建试卷弹窗
const createDialogVisible = ref(false)
const createFormRef = ref<FormInstance>()
const creatingPaper = ref(false)
const includeBasketInNewPaper = ref(true)
const createForm = reactive<PaperForm>({
  title: '',
  subject: 'BIOLOGY',
  grade: 'GRADE_12',
  paperType: 'MOCK',
  fullScore: 100,
  duration: 60,
  year: String(new Date().getFullYear()),
  region: '上海市',
  sourceType: 'COMPOSED',
})
const createFormRules = reactive<FormRules<PaperForm>>({
  title: [{ required: true, message: '请输入试卷标题', trigger: 'blur' }],
  subject: [{ required: true, message: '请选择学科', trigger: 'change' }],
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
  return specTable.value?.targetFullScore ?? currentPaper.value?.fullScore ?? 100
})

const specTotalScore = computed(() => {
  return specTable.value?.actualTotalScore ?? localTotalScore.value
})

const specEstimatedP = computed(() => {
  const val = specTable.value?.estimatedDifficultyP
  return typeof val === 'number' ? val.toFixed(2) : '-'
})

// 规范化难易度分布列表
const normalizedDifficultyStats = computed<DimensionStatItem[]>(() => {
  return specTable.value?.difficultyStats ?? []
})

// 规范化认知水平分布列表
const normalizedCognitiveStats = computed<DimensionStatItem[]>(() => {
  return specTable.value?.cognitiveStats ?? []
})

// 规范化核心素养覆盖度列表
const normalizedCompetencyCoverage = computed<Array<{ name: string; count: number }>>(() => {
  const raw = specTable.value?.competencyStats ?? []
  return raw.map((item) => ({ name: item.label || item.code, count: item.questionCount ?? 0 }))
})

// 解析当前试卷已绑定的蓝图配置
const currentBlueprintConfig = computed<BlueprintConfig | null>(() => {
  if (specTable.value?.blueprintConfig) {
    return specTable.value.blueprintConfig
  }
  if (!currentPaper.value?.blueprintConfig) return null
  try {
    return JSON.parse(currentPaper.value.blueprintConfig) as BlueprintConfig
  } catch {
    return null
  }
})

// 实时汇总右侧当前试卷已编排的题目/题组唯一键，用于左侧原题“已在卷中”实时识别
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

// 左侧尚有未入卷的题目数量
const pendingBasketCount = computed(() => {
  if (!selectedPaperId.value) return paperStore.count
  return paperStore.items.filter((item) => !composedItemKeys.value.has(item.uid)).length
})

let uidCounter = 1
const nextKey = (prefix: string) => `${prefix}_${Date.now()}_${uidCounter++}`

/**
 * 解析子题分值覆写映射（兼容 { score, hidden } 对象与数字格式）
 */
const parseSubOverrides = (
  raw?: string | Record<string, SubItemOverride | number> | null,
): Record<string, number> => {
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
  const out: Record<string, number> = {}
  Object.entries(source).forEach(([k, v]) => {
    if (v && typeof v === 'object' && 'score' in v) {
      out[k] = Number((v as SubItemOverride).score) || 0
    } else {
      out[k] = Number(v) || 0
    }
  })
  return out
}

/**
 * 为尚未启用 ES2023 lib 的 TypeScript 环境补充原生 Array.prototype.toSorted 类型定义
 */
const withToSorted = <T>(arr: readonly T[]) =>
  arr as readonly T[] & { toSorted(compareFn?: (a: T, b: T) => number): T[] }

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
      description: sec.description || '',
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
      question: q,
      group: g,
      expanded: false,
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

/**
 * 加载试卷详情、编排项与实时细目表
 */
const loadPaperWorkspace = async (id: string) => {
  if (!id) {
    currentPaper.value = null
    sections.value = []
    targetSectionKey.value = ''
    specTable.value = null
    dirty.value = false
    return
  }

  loadingWorkspace.value = true
  try {
    const [paper, composition] = await Promise.all([getPaper(id), getPaperItems(id).catch(() => null)])
    const mergedPaper: Paper =
      composition && (!paper.sections || paper.sections.length === 0)
        ? { ...paper, sections: composition.sections }
        : paper
    currentPaper.value = mergedPaper
    buildLocalSections(mergedPaper, composition?.items ?? [])
    dirty.value = false

    await refreshSpecification(id)
  } catch {
    ElMessage.error('加载试卷编排数据失败')
  } finally {
    loadingWorkspace.value = false
  }
}

/**
 * 刷新多维细目表校验统计
 */
const refreshSpecification = async (id: string) => {
  try {
    specTable.value = await getPaperSpecification(id)
  } catch {
    specTable.value = null
  }
}

/**
 * 加载可选试卷列表
 */
const loadBaseData = async () => {
  loadingPapers.value = true
  try {
    const paperRes = await getPaperPage({ page: 0, size: 50, sort: 'createTime,desc' })
    paperList.value = paperRes.content ?? []
  } finally {
    loadingPapers.value = false
  }
}

const handleSelectPaper = async (id?: string) => {
  const nextId = id ?? ''
  selectedPaperId.value = nextId
  emit('selectPaper', nextId)
  await loadPaperWorkspace(nextId)
}

/**
 * 将试题篮条目转换为本地编排项
 */
const convertBasketItemToLocal = (basketItem: PaperBasketItem, displayNo: string): LocalComposeItem => {
  const subOverrides: Record<string, number> = {}
  if (basketItem.itemType === 'GROUP' && basketItem.group?.subQuestions) {
    for (const sub of basketItem.group.subQuestions) {
      subOverrides[sub.id] = Number(sub.recommendedScore) || 2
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
    expanded: false,
  }
}

/**
 * 获取或初始化当前目标大题
 */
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
 * 将左侧单张原题卡片加入当前选中大题
 */
const handleAddSingleBasketItem = (basketItem: PaperBasketItem) => {
  if (!selectedPaperId.value) {
    openCreatePaperDialog(true)
    return
  }
  if (isBasketItemInPaper(basketItem)) {
    ElMessage.info('该题已在当前试卷中')
    return
  }

  const targetSec = resolveTargetSection()
  const nextNo = String(targetSec.items.length + 1)
  targetSec.items.push(convertBasketItemToLocal(basketItem, nextNo))
  dirty.value = true
  ElMessage.success(`已加入「${targetSec.name}」，记得保存编排`)
}

/**
 * 一键将左侧尚未入卷的全部原题加入目标大题
 */
const handleImportBasket = () => {
  if (!selectedPaperId.value) {
    ElMessage.warning('请先选择或新建一份试卷')
    return
  }
  if (paperStore.items.length === 0) {
    ElMessage.info('已选原题为空，请先前往题库选题')
    return
  }

  const targetSec = resolveTargetSection()
  const existingKeys = new Set(composedItemKeys.value)

  let added = 0
  for (const bItem of paperStore.items) {
    if (existingKeys.has(bItem.uid)) continue
    const nextNo = String(targetSec.items.length + 1)
    targetSec.items.push(convertBasketItemToLocal(bItem, nextNo))
    existingKeys.add(bItem.uid)
    added++
  }

  if (added === 0) {
    ElMessage.info('已选原题中的题目已全部在本卷中')
    return
  }

  dirty.value = true
  ElMessage.success(`已新加入 ${added} 项到「${targetSec.name}」，请记得保存编排`)
}

/**
 * 清空左侧已选原题（带二次确认）
 */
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

/**
 * 移出左侧单条已选原题
 */
const handleRemoveFromBasket = (item: PaperBasketItem) => {
  paperStore.removeItem(item.uid)
  delete expandedBasketUids.value[item.uid]
  delete overflowBasketUids.value[item.uid]
}

/**
 * 切换左侧原题卡片题干/子问展开态
 */
const toggleBasketExpand = (uid: string) => {
  expandedBasketUids.value[uid] = !expandedBasketUids.value[uid]
}

/**
 * 解析左侧单题卡片的选项列表（单选、多选、判断、编号选填等）
 */
const getBasketOptions = (item: PaperBasketItem) => {
  if (item.itemType !== 'STANDALONE') return []
  return parseQuestionOptions(item.question?.options)
}

/**
 * 判断左侧卡片是否需要显示展开/收起切换按钮（以真实 DOM 溢出高度为准，避免字数误判）
 */
const shouldShowBasketExpand = (item: PaperBasketItem) => {
  if (item.itemType === 'GROUP' && (item.group?.sharedMaterial || item.group?.subQuestions?.length)) {
    return true
  }
  return Boolean(overflowBasketUids.value[item.uid])
}

/**
 * 跳转题库选题
 */
const goQuestionBank = () => {
  void router.push('/bank')
}

/**
 * 打开新建试卷弹窗
 */
const openCreatePaperDialog = (withBasket = paperStore.count > 0) => {
  createForm.title = `${new Date().getFullYear()}年上海高中教学质量检测卷`
  includeBasketInNewPaper.value = withBasket && paperStore.count > 0
  createDialogVisible.value = true
}

const handleCreatePaperSubmit = async () => {
  if (!createFormRef.value) return
  const valid = await createFormRef.value.validate().catch(() => false)
  if (!valid) return

  creatingPaper.value = true
  try {
    const created = await createPaper({ ...createForm, sourceType: 'COMPOSED' })
    if (includeBasketInNewPaper.value && paperStore.items.length > 0) {
      const initialSection: LocalComposeSection = {
        localKey: nextKey('sec'),
        name: '一、试题部分',
        description: '',
        items: paperStore.items.map((item, idx) => convertBasketItemToLocal(item, String(idx + 1))),
      }
      const payload = buildSavePayload([initialSection], {
        fullScore: created.fullScore ?? createForm.fullScore,
        duration: created.duration ?? createForm.duration,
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

/**
 * 大题栏目与编排项操作
 */
const addSection = () => {
  const idx = sections.value.length + 1
  const sec: LocalComposeSection = {
    localKey: nextKey('sec'),
    name: `第 ${idx} 大题`,
    description: '',
    items: [],
  }
  sections.value.push(sec)
  targetSectionKey.value = sec.localKey
  dirty.value = true
}

const removeSection = (index: number) => {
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
  const targetIdx = index + delta
  if (targetIdx < 0 || targetIdx >= sec.items.length) return
  const [moved] = sec.items.splice(index, 1)
  if (moved) {
    sec.items.splice(targetIdx, 0, moved)
    dirty.value = true
  }
}

const removeItem = (sec: LocalComposeSection, index: number) => {
  sec.items.splice(index, 1)
  dirty.value = true
}

const handleSubScoreChange = (item: LocalComposeItem, subId: string, val: number | undefined) => {
  item.subItemOverrides[subId] = Number(val ?? 0)
  if (item.group?.subQuestions) {
    item.score = item.group.subQuestions.reduce(
      (sum, sub) => sum + (item.subItemOverrides[sub.id] ?? Number(sub.recommendedScore) ?? 2),
      0,
    )
  }
  dirty.value = true
}

/**
 * 组装保存编排的请求载荷（严格匹配后端 PaperItemsSaveDTO）
 */
const buildSavePayload = (
  sourceSections: LocalComposeSection[],
  paperMeta?: { fullScore?: number; duration?: number },
): PaperItemPayload => {
  let globalOrder = 1
  const sectionTotalScore = sourceSections.reduce(
    (sum, sec) => sum + sec.items.reduce((itemSum, item) => itemSum + (Number(item.score) || 0), 0),
    0,
  )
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
        Object.entries(item.subItemOverrides).forEach(([subId, subScore]) => {
          overrides[subId] = { score: Number(subScore) || 0, hidden: false }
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
      }
    }),
  )

  return {
    fullScore: sectionTotalScore > 0 ? sectionTotalScore : (paperMeta?.fullScore ?? currentPaper.value?.fullScore),
    duration: paperMeta?.duration ?? currentPaper.value?.duration,
    sections: sectionPayloads,
    items: flatItems,
  }
}

/**
 * 保存编排并刷新多维细目表
 */
const handleSaveItems = async () => {
  if (!selectedPaperId.value) {
    ElMessage.warning('请先选择试卷')
    return
  }

  savingItems.value = true
  try {
    const payload = buildSavePayload(sections.value)
    await savePaperItems(selectedPaperId.value, payload)
    dirty.value = false
    ElMessage.success('编排已保存，正在更新细目表校验')
    await loadPaperWorkspace(selectedPaperId.value)
  } catch (error) {
    console.error('保存试卷编排失败:', error)
  } finally {
    savingItems.value = false
  }
}

/**
 * 打开指定大题的“手动编写新题”弹窗
 */
const openManualQuestionDialog = (sec: LocalComposeSection) => {
  manualTargetSectionKey.value = sec.localKey
  manualDialogVisible.value = true
}

/**
 * 新题创建并入库后追加到目标大题
 */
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
    expanded: false,
  })
  dirty.value = true
}

/**
 * 处理顶栏“更多操作”下拉命令
 */
const handleMoreCommand = (command: string) => {
  if (command === 'spec-drawer') {
    showSpecDrawer.value = true
    return
  }
  if (command === 'spec-rows') {
    showSpecRowsDialog.value = true
    return
  }
  if (command.startsWith('status:')) {
    const nextStatus = command.slice('status:'.length)
    void handlePaperStatusChange(nextStatus)
  }
}

/**
 * 试卷三审三校状态流转
 */
const handlePaperStatusChange = async (status: string) => {
  if (!selectedPaperId.value) return
  try {
    const updated = await updatePaperStatus(selectedPaperId.value, status)
    currentPaper.value = updated
    ElMessage.success(`试卷状态已更新为「${ReviewStatus.Map[status]?.label || status}」`)
  } catch (error) {
    console.error('更新试卷审核状态失败:', error)
  }
}

/**
 * 一键导出上海标准三件套
 */
const handleExport = async (type: PaperExportType) => {
  if (!selectedPaperId.value || !currentPaper.value) {
    ElMessage.warning('请先选择要导出的试卷')
    return
  }
  if (dirty.value) {
    ElMessage.warning('编排有未保存修改，请先点击“保存”后再导出最新文件')
    return
  }

  const title = currentPaper.value.title || `paper_${selectedPaperId.value}`
  const fallbackMap: Record<PaperExportType, string> = {
    paper: `${title}_规范试卷.docx`,
    answer: `${title}_参考答案与评分标准.docx`,
    'spec-table': `${title}_命题多维细目表.xlsx`,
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

onMounted(async () => {
  await loadBaseData()
  if (props.paperId) {
    selectedPaperId.value = props.paperId
    await loadPaperWorkspace(props.paperId)
  } else if (paperList.value.length > 0 && !selectedPaperId.value) {
    selectedPaperId.value = paperList.value[0]!.id
    await loadPaperWorkspace(selectedPaperId.value)
  }
})

onBeforeUnmount(() => {
  basketResizeObserver?.disconnect()
  basketResizeObserver = null
  basketInnerEls.clear()
})
</script>

<template>
  <div class="flex w-full flex-1 flex-col gap-5 lg:flex-row lg:items-start">
    <!-- 左栏：已选原题面板（宽度、吸顶与视口高度与题库页左侧知识点目录保持一致） -->
    <aside
      aria-label="已选原题"
      class="flex w-full shrink-0 flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xs lg:sticky lg:top-22 lg:h-[calc(100dvh-6.5rem)] lg:w-72 xl:w-76"
    >
      <!-- 头部（与题库页“知识点目录”保持单行等高） -->
      <div class="flex items-center justify-between gap-2 border-b border-slate-100 px-4 py-3">
        <div class="flex min-w-0 items-center gap-2 text-sm font-semibold text-slate-800">
          <shopping-bag :size="16" class="text-brand-600 shrink-0" aria-hidden="true" />
          <h3 class="truncate text-sm font-semibold text-slate-800">已选原题</h3>
        </div>

        <span class="shrink-0 text-xs text-slate-500 tabular-nums">
          {{ paperStore.count }} 项
        </span>
      </div>

      <!-- 紧凑单行工具栏：左去题库选题，右图标化全部加入与清空 -->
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
              pendingBasketCount > 0
                ? `一键全部加入当前大题（待加入 ${pendingBasketCount} 项）`
                : '已选原题均已在当前试卷中'
            "
            placement="top"
          >
            <button
              type="button"
              :disabled="pendingBasketCount === 0"
              :aria-label="
                pendingBasketCount > 0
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

      <!-- 已选原题纵向滚动列表（无彩色极简纸质卡片） -->
      <div
        v-if="paperStore.items.length > 0"
        class="basket-scroll-list max-h-80 min-h-0 flex-1 space-y-2.5 overflow-y-auto overscroll-contain p-3 lg:max-h-none"
      >
        <div
          v-for="item in paperStore.items"
          :key="item.uid"
          class="group rounded-xl border border-slate-200/90 bg-white p-3 transition-colors hover:border-slate-300"
        >
          <!-- 顶部中性灰属性行 + hover 显露的移出图标 -->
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

          <!-- 题干、表格、配图与选项（接入 MarkdownRender，按真实溢出高度决定是否折叠渐隐） -->
          <div class="relative mt-2">
            <div
              :class="!expandedBasketUids[item.uid] && overflowBasketUids[item.uid] ? 'max-h-28 overflow-hidden' : ''"
            >
              <div
                :ref="(el) => setBasketInnerRef(item.uid, el)"
                class="basket-card-prose space-y-1.5"
              >
                <markdown-render :content="item.title" />

                <!-- 单选/多选/判断/编号选填选项列表 -->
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

            <!-- 仅在真实溢出且处于收起态时显示底部柔和渐隐遮罩 -->
            <div
              v-if="!expandedBasketUids[item.uid] && overflowBasketUids[item.uid]"
              class="pointer-events-none absolute inset-x-0 bottom-0 h-7 bg-gradient-to-t from-white to-transparent"
              aria-hidden="true"
            ></div>

            <!-- 情境题组展开后的材料摘要与子问预览 -->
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

          <!-- 极简底部操作行：左按需展开，右唯一入卷动作/状态 -->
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
                class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 transition-colors hover:border-brand-300 hover:text-brand-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
                @click="openCreatePaperDialog(true)"
              >
                新建并加入
              </button>
              <button
                v-else-if="!isBasketItemInPaper(item)"
                type="button"
                class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-brand-200/80 bg-brand-50/40 px-2.5 py-1 text-xs font-medium text-brand-600 transition-colors hover:border-brand-300 hover:bg-brand-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
                @click="handleAddSingleBasketItem(item)"
              >
                <plus :size="12" aria-hidden="true" />
                <span>加入试卷</span>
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

      <!-- 试题篮空状态（垂直居中撑满左侧面板，与题库页目录引导态统一） -->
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

    <!-- 右侧主工作区：顶部操作横条 + 下方试卷编排内容 -->
    <div class="flex min-w-0 flex-1 flex-col gap-3">
      <!-- 顶部清爽单行工具栏（与题库页顶部筛选栏宽度、圆角、内边距与按钮高度对齐） -->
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
            placeholder="选择已有试卷进行编排"
            class="min-w-[200px] flex-1 sm:max-w-xs"
            :loading="loadingPapers"
            @change="handleSelectPaper"
          >
            <el-option v-for="p in paperList" :key="p.id" :label="p.title" :value="p.id">
              <div class="flex items-center justify-between gap-2">
                <span class="truncate">{{ p.title }}</span>
                <span class="text-xs text-slate-500 tabular-nums">{{ p.fullScore ?? 100 }}分</span>
              </div>
            </el-option>
          </el-select>

          <el-button plain class="studio-toolbar-btn shrink-0 px-3!" @click="openCreatePaperDialog(paperStore.count > 0)">
            <span class="flex items-center gap-1"><plus :size="15" aria-hidden="true" /> 新建试卷</span>
          </el-button>
        </div>

        <!-- 右侧：紧凑分值摘要（点击体检） + 唯一主按钮保存 + 导出下拉 + 更多操作 -->
        <div v-if="currentPaper" role="group" aria-label="保存与导出" class="flex flex-wrap items-center gap-2">
          <button
            type="button"
            :aria-label="`查看多维细目表体检（总分 ${specTotalScore}/${targetFullScore}）`"
            title="点击查看多维细目表分析"
            class="inline-flex h-[38px] cursor-pointer items-center gap-1.5 rounded-xl border border-slate-200 bg-slate-50 px-3 text-xs font-medium text-slate-700 transition-colors hover:border-brand-300 hover:bg-brand-50/60 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
            @click="showSpecDrawer = true"
          >
            <activity :size="14" class="text-brand-600" aria-hidden="true" />
            <span class="tabular-nums">
              总分
              <strong :class="specTotalScore === targetFullScore ? 'text-emerald-600' : 'text-amber-600'">
                {{ specTotalScore }}
              </strong>
              / {{ targetFullScore }}
            </span>
            <span
              v-if="specTable?.alerts?.length"
              class="rounded-full bg-amber-100 px-1.5 py-0.5 text-[11px] font-semibold text-amber-800 tabular-nums"
            >
              {{ specTable.alerts.length }} 项提示
            </span>
          </button>

          <span role="separator" aria-orientation="vertical" class="mx-0.5 hidden h-5 w-px bg-slate-200 sm:block"></span>

          <el-button type="primary" class="studio-toolbar-btn px-3.5!" :loading="savingItems" @click="handleSaveItems">
            <span class="flex items-center gap-1">
              <save :size="15" aria-hidden="true" /> {{ dirty ? '保存*' : '保存' }}
            </span>
          </el-button>

          <el-dropdown trigger="click" :disabled="localTotalItems === 0 || Boolean(exportingType)" @command="handleExport">
            <el-button
              plain
              class="studio-toolbar-btn px-3!"
              :disabled="localTotalItems === 0"
              :loading="Boolean(exportingType)"
              :title="localTotalItems === 0 ? '请先向试卷添加题目后再导出' : '导出试卷文档'"
            >
              <span class="flex items-center gap-1">
                <download :size="15" aria-hidden="true" />
                <span>导出</span>
                <chevron-down :size="14" aria-hidden="true" />
              </span>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="paper">
                  <span class="flex items-center gap-2"><file-text :size="14" /> 导出试卷 (.docx)</span>
                </el-dropdown-item>
                <el-dropdown-item command="answer">
                  <span class="flex items-center gap-2"><file-check :size="14" /> 答案与评分 (.docx)</span>
                </el-dropdown-item>
                <el-dropdown-item command="spec-table">
                  <span class="flex items-center gap-2"><file-spreadsheet :size="14" /> 命题细目表 (.xlsx)</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>

          <el-dropdown trigger="click" placement="bottom-end" @command="handleMoreCommand">
            <el-button plain aria-label="更多操作" title="更多操作" class="studio-toolbar-btn px-2.5!">
              <more-vertical :size="16" aria-hidden="true" />
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item disabled>
                  <span class="text-xs text-slate-500">
                    当前状态：{{ $formatEnumLabel(ReviewStatus.Map, currentPaper.status || 'DRAFT') }}
                  </span>
                </el-dropdown-item>
                <el-dropdown-item divided command="spec-drawer">
                  <span class="flex items-center gap-2"><activity :size="14" /> 细目表体检</span>
                </el-dropdown-item>
                <el-dropdown-item :disabled="!specTable?.rows?.length" command="spec-rows">
                  <span class="flex items-center gap-2"><table-properties :size="14" /> 逐题细目表预览</span>
                </el-dropdown-item>
                <el-dropdown-item
                  v-if="!currentPaper.status || currentPaper.status === 'DRAFT'"
                  divided
                  command="status:PENDING_REVIEW"
                >
                  <span class="flex items-center gap-2"><send :size="14" /> 提交审核</span>
                </el-dropdown-item>
                <el-dropdown-item
                  v-else-if="currentPaper.status === 'PENDING_REVIEW'"
                  divided
                  command="status:APPROVED"
                >
                  <span class="flex items-center gap-2"><shield-check :size="14" /> 审核通过</span>
                </el-dropdown-item>
                <el-dropdown-item
                  v-else-if="currentPaper.status === 'APPROVED'"
                  divided
                  command="status:PUBLISHED"
                >
                  <span class="flex items-center gap-2"><check-circle2 :size="14" /> 发布归档</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>

      <!-- 右栏下部：正在编辑的试卷题目编排区 -->
      <section class="min-w-0 flex-1">
        <div v-if="selectedPaperId" v-loading="loadingWorkspace" class="space-y-4">
          <!-- 大题栏目卡片列表（多于 1 个大题时点击可切换默认入卷目标大题） -->
          <div
            v-for="(sec, sIdx) in sections"
            :key="sec.localKey"
            class="rounded-2xl border bg-white p-4 shadow-2xs transition-colors"
            :class="
              sections.length > 1 && targetSectionKey === sec.localKey
                ? 'border-brand-300/80'
                : 'border-slate-200'
            "
            @click="targetSectionKey = sec.localKey"
          >
            <div class="mb-3 flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-3">
              <div class="flex min-w-0 flex-1 flex-wrap items-center gap-2 sm:flex-nowrap">
                <el-input
                  v-model="sec.name"
                  size="small"
                  placeholder="大题名称（如：一、选择题）"
                  class="w-48! shrink-0 font-bold sm:w-56!"
                  @input="dirty = true"
                />
                <el-input
                  v-model="sec.description"
                  size="small"
                  placeholder="作答说明（可选）"
                  class="min-w-[140px] flex-1!"
                  @input="dirty = true"
                />
              </div>

              <div class="flex shrink-0 items-center gap-2 text-xs text-slate-500 tabular-nums">
                <span>
                  {{ sec.items.length }} 题 ·
                  {{ sec.items.reduce((sum, item) => sum + (Number(item.score) || 0), 0) }} 分
                </span>
                <el-button size="small" text type="danger" aria-label="删除大题" @click="removeSection(sIdx)">
                  <trash2 :size="14" aria-hidden="true" />
                </el-button>
              </div>
            </div>

            <div
              v-if="sec.items.length === 0"
              class="flex flex-col items-center justify-center gap-2.5 rounded-xl border border-dashed border-slate-200 px-4 py-8 text-center text-xs text-slate-500"
            >
              <p>该大题暂无题目，可从左侧“已选原题”点击加入，或直接手动编写新题</p>
              <el-button size="small" plain @click="openManualQuestionDialog(sec)">
                <span class="flex items-center gap-1"><plus :size="14" aria-hidden="true" /> 手动编写新题</span>
              </el-button>
            </div>

            <div v-else class="space-y-2.5">
              <div
                v-for="(item, iIdx) in sec.items"
                :key="item.localKey"
                class="rounded-xl border border-slate-200 bg-slate-50/50 p-3"
              >
                <div class="flex flex-wrap items-center justify-between gap-2">
                  <div class="flex min-w-0 flex-1 items-center gap-2">
                    <el-input
                      v-model="item.displayNo"
                      size="small"
                      class="w-16!"
                      placeholder="题号"
                      @input="dirty = true"
                    />
                    <el-tag v-if="item.itemType === 'GROUP'" size="small" type="primary" effect="dark">
                      <span class="flex items-center gap-1"><layers :size="11" /> 情境题组</span>
                    </el-tag>
                    <el-tag v-else size="small" effect="plain">
                      {{ $formatEnumLabel(QuestionType.Map, item.questionType || 'STANDALONE') }}
                    </el-tag>

                    <span class="truncate text-sm font-medium text-slate-800" :title="item.title">
                      {{ item.title }}
                    </span>
                  </div>

                  <div class="flex items-center gap-2">
                    <div class="flex items-center gap-1 text-xs text-slate-600">
                      <span>分值</span>
                      <el-input-number
                        v-model="item.score"
                        size="small"
                        :min="0"
                        :max="100"
                        :step="1"
                        controls-position="right"
                        class="w-20!"
                        @change="dirty = true"
                      />
                    </div>

                    <el-button
                      v-if="item.itemType === 'GROUP' && item.group?.subQuestions?.length"
                      size="small"
                      text
                      @click="item.expanded = !item.expanded"
                    >
                      <span class="flex items-center gap-0.5 text-xs">
                        子题({{ item.group.subQuestions.length }})
                        <chevron-up v-if="item.expanded" :size="13" />
                        <chevron-down v-else :size="13" />
                      </span>
                    </el-button>

                    <el-button size="small" text :disabled="iIdx === 0" @click="moveItem(sec, iIdx, -1)">
                      <arrow-up :size="14" />
                    </el-button>
                    <el-button
                      size="small"
                      text
                      :disabled="iIdx === sec.items.length - 1"
                      @click="moveItem(sec, iIdx, 1)"
                    >
                      <arrow-down :size="14" />
                    </el-button>
                    <el-button size="small" text type="danger" @click="removeItem(sec, iIdx)">
                      <trash2 :size="14" />
                    </el-button>
                  </div>
                </div>

                <div class="mt-2 flex flex-wrap items-center gap-1.5 text-[11px]">
                  <span
                    v-if="item.difficultyLevel"
                    class="rounded border border-slate-200 bg-white px-1.5 py-0.5 text-slate-600"
                  >
                    {{ $formatEnumLabel(DifficultyLevel.Map, item.difficultyLevel) }}
                  </span>
                  <span
                    v-if="item.cognitiveLevel"
                    class="rounded border border-slate-200 bg-white px-1.5 py-0.5 text-slate-600"
                  >
                    {{ formatCognitiveLabel(item.cognitiveLevel) }}
                  </span>
                  <el-tag v-for="comp in item.coreCompetencies" :key="comp" size="small" type="success" effect="plain">
                    {{ comp }}
                  </el-tag>
                  <el-tag v-for="kp in item.knowledgePointNames" :key="kp" size="small" type="info" effect="plain">
                    {{ kp }}
                  </el-tag>
                </div>

                <!-- 情境题组子题分值微调区 -->
                <div
                  v-if="item.itemType === 'GROUP' && item.expanded && item.group?.subQuestions?.length"
                  class="mt-3 space-y-1.5 border-t border-slate-200 pt-2.5 pl-4"
                >
                  <div
                    v-for="(sub, subIdx) in item.group.subQuestions"
                    :key="sub.id"
                    class="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-white px-3 py-1.5 text-xs"
                  >
                    <div class="flex min-w-0 flex-1 items-center gap-2">
                      <span class="font-mono font-bold text-brand-600 tabular-nums">（{{ sub.subOrder ?? subIdx + 1 }}）</span>
                      <el-tag size="small">{{ $formatEnumLabel(QuestionType.Map, sub.questionType) }}</el-tag>
                      <span class="truncate text-slate-700">{{ sub.stem }}</span>
                    </div>
                    <div class="flex items-center gap-1.5">
                      <span class="text-slate-500">子问分值:</span>
                      <el-input-number
                        :model-value="item.subItemOverrides[sub.id] ?? sub.recommendedScore ?? 2"
                        size="small"
                        :min="0"
                        :max="50"
                        controls-position="right"
                        class="w-20!"
                        @update:model-value="(val: number | undefined) => handleSubScoreChange(item, sub.id, val)"
                      />
                    </div>
                  </div>
                </div>
              </div>
              <!-- 大题内手动编写新题入口 -->
              <div class="pt-1">
                <button
                  type="button"
                  class="flex w-full cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-dashed border-slate-200 bg-transparent py-2 text-xs font-medium text-slate-500 transition-colors hover:border-brand-300 hover:bg-brand-50/40 hover:text-brand-600 focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:outline-none"
                  @click="openManualQuestionDialog(sec)"
                >
                  <plus :size="14" aria-hidden="true" />
                  <span>在本大题中手动编写新题</span>
                </button>
              </div>
            </div>
          </div>

          <!-- 试卷底部添加大题按钮 -->
          <button
            type="button"
            class="flex w-full cursor-pointer items-center justify-center gap-1.5 rounded-2xl border border-dashed border-slate-300 bg-white/70 py-3 text-sm font-medium text-slate-600 transition-colors hover:border-brand-400 hover:bg-brand-50/40 hover:text-brand-600 focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:outline-none"
            @click="addSection"
          >
            <plus :size="16" aria-hidden="true" />
            <span>添加大题</span>
          </button>
        </div>

        <!-- 未选中试卷引导空状态 -->
        <page-empty-state
          v-else
          :icon="Download"
          title="请选择已有试卷，或新建一份试卷开始编排"
          description="可从左侧已选原题直接组建新卷，或在新建空白试卷后手动编写题目"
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

        <!-- 核心统计指标卡片 -->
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

        <!-- 合规告警列表 -->
        <div v-if="specTable?.alerts && specTable.alerts.length > 0" class="space-y-2">
          <div class="text-xs font-bold text-slate-600">蓝图合规告警</div>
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

        <!-- 难度梯度分布 -->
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

        <!-- 认知水平分布 -->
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

        <!-- 核心素养覆盖 -->
        <div v-if="normalizedCompetencyCoverage.length > 0" class="space-y-2">
          <div class="text-xs font-bold text-slate-600">核心素养覆盖统计</div>
          <div class="flex flex-wrap gap-1.5">
            <el-tag
              v-for="item in normalizedCompetencyCoverage"
              :key="item.name"
              size="small"
              type="success"
              effect="plain"
              class="tabular-nums"
            >
              {{ item.name }} × {{ item.count }}
            </el-tag>
          </div>
        </div>
      </div>
    </el-drawer>

    <!-- 新建组卷弹窗 -->
    <el-dialog v-model="createDialogVisible" title="新建组卷" width="520px" align-center append-to-body>
      <el-form ref="createFormRef" :model="createForm" :rules="createFormRules" label-position="top">
        <el-form-item prop="title" label="试卷标题">
          <el-input v-model="createForm.title" placeholder="请输入试卷标题" />
        </el-form-item>
        <div class="grid grid-cols-2 gap-3">
          <el-form-item prop="subject" label="学科">
            <el-select v-model="createForm.subject" class="w-full">
              <el-option v-for="item in Subject.Options" :key="item.uid" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item prop="grade" label="年级">
            <el-select v-model="createForm.grade" class="w-full">
              <el-option v-for="item in Grade.Options" :key="item.uid" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item prop="paperType" label="试卷类型">
            <el-select v-model="createForm.paperType" class="w-full" clearable>
              <el-option v-for="item in PaperType.Options" :key="item.uid" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item prop="fullScore" label="满分">
            <el-input-number v-model="createForm.fullScore" :min="10" :max="300" class="w-full!" />
          </el-form-item>
          <el-form-item prop="duration" label="考试时长 (分钟)">
            <el-input-number v-model="createForm.duration" :min="15" :max="240" class="w-full!" />
          </el-form-item>
          <el-form-item prop="region" label="适用地区">
            <el-input v-model="createForm.region" placeholder="如：上海市" />
          </el-form-item>
        </div>
        <div v-if="paperStore.count > 0" class="mt-1">
          <el-checkbox v-model="includeBasketInNewPaper">
            同时导入左侧已选的 {{ paperStore.count }} 项原题到新试卷
          </el-checkbox>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="createDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="creatingPaper" @click="handleCreatePaperSubmit">
          创建并编排{{ includeBasketInNewPaper && paperStore.count > 0 ? ` (${paperStore.count} 项入卷)` : '' }}
        </el-button>
      </template>
    </el-dialog>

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
        <el-table-column prop="displayNo" label="题号" width="80" align="center" />
        <el-table-column prop="sectionName" label="大题栏目" min-width="120" show-overflow-tooltip />
        <el-table-column prop="questionType" label="题型" width="100">
          <template #default="{ row }">
            {{ $formatEnumLabel(QuestionType.Map, row.questionType) }}
          </template>
        </el-table-column>
        <el-table-column prop="score" label="分值" width="70" align="center" />
        <el-table-column prop="difficultyValue" label="P值" width="70" align="center" />
        <el-table-column prop="difficultyLevel" label="难度" width="85">
          <template #default="{ row }">
            {{ $formatEnumLabel(DifficultyLevel.Map, row.difficultyLevel) }}
          </template>
        </el-table-column>
        <el-table-column prop="cognitiveLevel" label="认知水平" width="130">
          <template #default="{ row }">
            {{ formatCognitiveLabel(row.cognitiveLevel) }}
          </template>
        </el-table-column>
        <el-table-column label="核心素养" min-width="150">
          <template #default="{ row }">
            <div class="flex flex-wrap gap-1">
              <el-tag v-for="c in row.coreCompetencies || []" :key="c" size="small" type="success" effect="plain">
                {{ c }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="知识点" min-width="160">
          <template #default="{ row }">
            <div class="flex flex-wrap gap-1">
              <el-tag v-for="k in row.knowledgePoints || []" :key="k" size="small" type="info" effect="plain">
                {{ k }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 手动编写新题弹窗 -->
    <manual-question-dialog
      v-model="manualDialogVisible"
      :default-subject="currentPaper?.subject"
      :default-grade="currentPaper?.grade"
      :section-name="manualTargetSection?.name"
      @created="handleManualQuestionCreated"
    />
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
</style>
