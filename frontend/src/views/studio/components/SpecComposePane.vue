<script setup lang="ts">
import {
  Plus,
  Trash2,
  ArrowUp,
  ArrowDown,
  Save,
  Sparkles,
  Download,
  FileText,
  FileSpreadsheet,
  FileCheck,
  AlertTriangle,
  CheckCircle2,
  ShoppingBag,
  Layers,
  ChevronDown,
  ChevronUp,
  TableProperties,
  Send,
  ShieldCheck,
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
import { bindPaperBlueprint, getBlueprintTemplates, getPaperSpecification } from '@/api/blueprint'
import { usePaperStore, type PaperBasketItem } from '@/stores/paper'
import { Grade, ReviewStatus, Subject } from '@/enums/modules/common'
import { ExamSpec } from '@/enums/modules/paper'
import { DifficultyLevel, QuestionType } from '@/enums/modules/question'
import type {
  BlueprintConfig,
  BlueprintTemplate,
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
import { formatCognitiveLabel, parseCoreCompetencies } from '@/utils/question'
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
const bindingBlueprint = ref(false)
const exportingType = ref<PaperExportType | null>(null)
const dirty = ref(false)

const paperList = ref<Paper[]>([])
const selectedPaperId = ref<string>('')
const currentPaper = ref<Paper | null>(null)
const sections = ref<LocalComposeSection[]>([])
const targetSectionKey = ref<string>('')

const templates = ref<BlueprintTemplate[]>([])
const selectedTemplateCode = ref<string>('')
const specTable = ref<SpecificationTable | null>(null)
const showSpecRowsDialog = ref(false)

// 新建试卷弹窗
const createDialogVisible = ref(false)
const createFormRef = ref<FormInstance>()
const creatingPaper = ref(false)
const createForm = reactive<PaperForm>({
  title: '',
  subject: 'BIOLOGY',
  grade: 'GRADE_12',
  examSpec: 'GRADING_EXAM',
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

const selectedTemplate = computed(
  () => templates.value.find((tpl) => tpl.code === selectedTemplateCode.value) ?? null,
)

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
  return (
    specTable.value?.targetFullScore ??
    currentPaper.value?.fullScore ??
    selectedTemplate.value?.config?.targetFullScore ??
    100
  )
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
    specTable.value = null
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

    // 同步当前绑定的模板代码（若有）
    if (currentBlueprintConfig.value?.templateCode) {
      selectedTemplateCode.value = currentBlueprintConfig.value.templateCode
    }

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
 * 加载试卷下拉列表与蓝图模板列表
 */
const loadBaseData = async () => {
  loadingPapers.value = true
  try {
    const [paperRes, tplRes] = await Promise.all([
      getPaperPage({ page: 0, size: 50, sort: 'createTime,desc' }),
      getBlueprintTemplates().catch(() => [] as BlueprintTemplate[]),
    ])
    paperList.value = paperRes.content ?? []
    templates.value = tplRes
    if (!selectedTemplateCode.value && tplRes.length > 0) {
      selectedTemplateCode.value = tplRes[0]!.code
    }
  } finally {
    loadingPapers.value = false
  }
}

const handleSelectPaper = async (id: string) => {
  selectedPaperId.value = id
  emit('selectPaper', id)
  await loadPaperWorkspace(id)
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
    question: q && 'aiAnnotated' in q ? (q) : null,
    group: basketItem.group ?? null,
    expanded: false,
  }
}

/**
 * 将试题篮中的全部题目/题组导入目标大题栏目
 */
const handleImportBasket = () => {
  if (!selectedPaperId.value) {
    ElMessage.warning('请先选择或新建一份试卷')
    return
  }
  if (paperStore.items.length === 0) {
    ElMessage.info('试题篮暂无题目，请先前往资源题库添加')
    return
  }

  let targetSec = sections.value.find((s) => s.localKey === targetSectionKey.value) ?? sections.value[0]
  if (!targetSec) {
    targetSec = { localKey: nextKey('sec'), name: '一、综合试题', description: '', items: [] }
    sections.value.push(targetSec)
    targetSectionKey.value = targetSec.localKey
  }

  const existingKeys = new Set<string>()
  for (const sec of sections.value) {
    for (const item of sec.items) {
      existingKeys.add(`${item.itemType}:${item.itemType === 'GROUP' ? item.groupId : item.questionId}`)
    }
  }

  let added = 0
  for (const bItem of paperStore.items) {
    const key = `${bItem.itemType}:${bItem.id}`
    if (existingKeys.has(key)) continue
    const nextNo = String(targetSec.items.length + 1)
    targetSec.items.push(convertBasketItemToLocal(bItem, nextNo))
    existingKeys.add(key)
    added++
  }

  if (added === 0) {
    ElMessage.info('试题篮中的题目已全部在本卷中')
    return
  }

  dirty.value = true
  ElMessage.success(`已导入 ${added} 项到「${targetSec.name}」，请记得保存编排`)
}

/**
 * 从试题篮直接新建试卷并进入编排
 */
const openCreatePaperDialog = () => {
  createForm.title = `${new Date().getFullYear()}年上海高中教学质量检测卷`
  createDialogVisible.value = true
}

const handleCreatePaperSubmit = async () => {
  if (!createFormRef.value) return
  const valid = await createFormRef.value.validate().catch(() => false)
  if (!valid) return

  creatingPaper.value = true
  try {
    const created = await createPaper({ ...createForm, sourceType: 'COMPOSED' })
    if (paperStore.items.length > 0) {
      const initialSection: LocalComposeSection = {
        localKey: nextKey('sec'),
        name: '一、试题部分',
        description: '',
        items: paperStore.items.map((item, idx) => convertBasketItemToLocal(item, String(idx + 1))),
      }
      const payload = buildSavePayload([initialSection])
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
const buildSavePayload = (sourceSections: LocalComposeSection[]): PaperItemPayload => {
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
    fullScore: localTotalScore.value > 0 ? localTotalScore.value : currentPaper.value?.fullScore,
    duration: currentPaper.value?.duration,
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
 * 套用上海预设蓝图模板
 */
const handleApplyTemplate = async () => {
  if (!selectedPaperId.value) {
    ElMessage.warning('请先选择一份试卷再套用蓝图模板')
    return
  }
  const tpl = selectedTemplate.value
  if (!tpl) {
    ElMessage.warning('请选择预设蓝图模板')
    return
  }

  bindingBlueprint.value = true
  try {
    const baseConfig: BlueprintConfig = tpl.config || {
      templateCode: tpl.code,
      templateName: tpl.name,
      examSpec: tpl.examSpec,
    }

    await bindPaperBlueprint(selectedPaperId.value, {
      ...baseConfig,
      templateCode: tpl.code,
      templateName: baseConfig.templateName || tpl.name,
      examSpec: tpl.examSpec,
    })
    ElMessage.success(`已绑定蓝图模板「${tpl.name}」`)
    await loadPaperWorkspace(selectedPaperId.value)
  } catch (error) {
    console.error('绑定蓝图失败:', error)
  } finally {
    bindingBlueprint.value = false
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
    ElMessage.warning('编排有未保存修改，请先点击“保存编排”后再导出最新文件')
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

const getStatusTagType = (status?: string) => {
  const color = status ? ReviewStatus.Map[status]?.color : undefined
  if (color === 'info' || color === 'warning' || color === 'success' || color === 'primary') {
    return color
  }
  return 'info'
}

const getAlertClass = (level?: string) => {
  if (level === 'ERROR') return 'border-red-200 bg-red-50 text-red-700'
  if (level === 'WARNING') return 'border-amber-200 bg-amber-50 text-amber-800'
  return 'border-blue-200 bg-blue-50 text-blue-700'
}

watch(
  () => props.paperId,
  (val) => {
    if (val && val !== selectedPaperId.value) {
      selectedPaperId.value = val
      void loadPaperWorkspace(val)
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
</script>

<template>
  <div class="flex flex-col gap-4">
    <!-- 顶部试卷选择与操作栏 -->
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-2xs">
      <div class="flex flex-wrap items-center gap-2.5">
        <el-select
          v-model="selectedPaperId"
          filterable
          placeholder="选择已有试卷进行编排"
          class="w-72"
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

        <el-button type="primary" plain @click="openCreatePaperDialog">
          <span class="flex items-center gap-1"><plus :size="15" /> 从试题篮新建试卷</span>
        </el-button>

        <el-button
          type="success"
          plain
          :disabled="!selectedPaperId || paperStore.count === 0"
          @click="handleImportBasket"
        >
          <span class="flex items-center gap-1">
            <shopping-bag :size="15" /> 导入试题篮 ({{ paperStore.count }})
          </span>
        </el-button>
      </div>

      <!-- 审核流转与三件套一键导出 -->
      <div v-if="currentPaper" class="flex flex-wrap items-center gap-2">
        <el-tag :type="getStatusTagType(currentPaper.status)" effect="light">
          {{ $formatEnumLabel(ReviewStatus.Map, currentPaper.status || 'DRAFT') }}
        </el-tag>

        <el-button
          v-if="!currentPaper.status || currentPaper.status === 'DRAFT'"
          size="small"
          type="warning"
          plain
          @click="handlePaperStatusChange('PENDING_REVIEW')"
        >
          <span class="flex items-center gap-1"><send :size="13" /> 提交审核</span>
        </el-button>
        <el-button
          v-if="currentPaper.status === 'DRAFT' || currentPaper.status === 'PENDING_REVIEW'"
          size="small"
          type="success"
          plain
          @click="handlePaperStatusChange('APPROVED')"
        >
          <span class="flex items-center gap-1"><shield-check :size="13" /> 审核通过</span>
        </el-button>
        <el-button
          v-if="currentPaper.status === 'APPROVED'"
          size="small"
          type="primary"
          plain
          @click="handlePaperStatusChange('PUBLISHED')"
        >
          <span class="flex items-center gap-1"><check-circle2 :size="13" /> 发布归档</span>
        </el-button>

        <div class="mx-1 hidden h-5 w-px bg-slate-200 sm:block"></div>

        <el-button
          size="small"
          type="primary"
          :loading="exportingType === 'paper'"
          @click="handleExport('paper')"
        >
          <span class="flex items-center gap-1"><file-text :size="14" /> 导出试卷 (.docx)</span>
        </el-button>
        <el-button
          size="small"
          plain
          :loading="exportingType === 'answer'"
          @click="handleExport('answer')"
        >
          <span class="flex items-center gap-1"><file-check :size="14" /> 答案与评分 (.docx)</span>
        </el-button>
        <el-button
          size="small"
          plain
          :loading="exportingType === 'spec-table'"
          @click="handleExport('spec-table')"
        >
          <span class="flex items-center gap-1"><file-spreadsheet :size="14" /> 细目表 (.xlsx)</span>
        </el-button>
      </div>
    </div>

    <!-- 主工作区：左编排 + 右细目表校验 -->
    <div v-if="selectedPaperId" v-loading="loadingWorkspace" class="grid grid-cols-1 gap-4 xl:grid-cols-12">
      <!-- 左侧大题栏目与编排编辑器 -->
      <div class="space-y-4 xl:col-span-8">
        <!-- 上海标准蓝图模板选择栏 -->
        <div class="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-2xs">
          <div class="flex min-w-0 flex-1 flex-wrap items-center gap-3">
            <span class="flex items-center gap-1.5 text-sm font-bold text-slate-700">
              <sparkles :size="16" class="text-brand-600" />
              考试蓝图模板:
            </span>
            <el-select v-model="selectedTemplateCode" placeholder="选择上海标准蓝图模板" class="w-72">
              <el-option v-for="tpl in templates" :key="tpl.code" :label="tpl.name" :value="tpl.code" />
            </el-select>
            <span v-if="selectedTemplate?.description" class="text-xs text-slate-500">
              {{ selectedTemplate.description }}
            </span>
          </div>

          <div class="flex items-center gap-2">
            <el-button
              size="small"
              type="primary"
              plain
              :loading="bindingBlueprint"
              :disabled="!selectedTemplateCode"
              @click="handleApplyTemplate"
            >
              套用蓝图模板
            </el-button>
            <el-button size="small" plain @click="addSection">
              <span class="flex items-center gap-1"><plus :size="14" /> 新增大题</span>
            </el-button>
            <el-button size="small" type="primary" :loading="savingItems" @click="handleSaveItems">
              <span class="flex items-center gap-1">
                <save :size="14" /> {{ dirty ? '保存编排*' : '保存编排并校验' }}
              </span>
            </el-button>
          </div>
        </div>

        <!-- 导入试题篮到指定大题 -->
        <div
          v-if="paperStore.count > 0 && sections.length > 0"
          class="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-brand-200 bg-brand-50/50 px-4 py-2.5 text-xs"
        >
          <div class="flex items-center gap-2 text-brand-800">
            <shopping-bag :size="15" />
            <span>
              当前试题篮有 <strong class="tabular-nums">{{ paperStore.count }}</strong> 项待编排试题（共约
              <strong class="tabular-nums">{{ paperStore.totalScore }}</strong> 分），可一键导入到：
            </span>
            <el-select v-model="targetSectionKey" size="small" class="w-48">
              <el-option v-for="sec in sections" :key="sec.localKey" :label="sec.name" :value="sec.localKey" />
            </el-select>
          </div>
          <el-button size="small" type="primary" @click="handleImportBasket">立即导入当前大题</el-button>
        </div>

        <!-- 大题栏目卡片列表 -->
        <div
          v-for="(sec, sIdx) in sections"
          :key="sec.localKey"
          class="rounded-2xl border border-slate-200 bg-white p-4 shadow-2xs"
        >
          <div class="mb-3 flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-3">
            <div class="flex min-w-0 flex-1 flex-wrap items-center gap-2">
              <el-input
                v-model="sec.name"
                size="small"
                placeholder="大题栏目名称（如：一、选择题）"
                class="w-60 font-bold"
                @input="dirty = true"
              />
              <el-input
                v-model="sec.description"
                size="small"
                placeholder="大题作答说明或分值提示（可选）"
                class="min-w-[180px] flex-1"
                @input="dirty = true"
              />
            </div>

            <div class="flex items-center gap-2 text-xs text-slate-500 tabular-nums">
              <span>
                {{ sec.items.length }} 项 ·
                {{ sec.items.reduce((sum, item) => sum + (Number(item.score) || 0), 0) }} 分
              </span>
              <el-button size="small" text type="danger" @click="removeSection(sIdx)">
                <trash2 :size="14" />
              </el-button>
            </div>
          </div>

          <div v-if="sec.items.length === 0" class="rounded-xl border border-dashed border-slate-200 py-8 text-center text-xs text-slate-500">
            该大题暂无编排题目，可点击上方“导入试题篮”批量加入独立题或情境题组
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
          </div>
        </div>
      </div>

      <!-- 右侧多维细目表实时统计与合规告警面板 -->
      <aside class="space-y-4 xl:col-span-4">
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-2xs">
          <div class="mb-3 flex items-center justify-between">
            <h3 class="flex items-center gap-1.5 text-sm font-bold text-slate-800">
              <table-properties :size="16" class="text-brand-600" />
              多维细目表实时校验
            </h3>
            <el-button
              v-if="specTable?.rows?.length"
              size="small"
              type="primary"
              link
              @click="showSpecRowsDialog = true"
            >
              <span class="tabular-nums">逐题细目表 ({{ specTable.rows.length }})</span>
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
            v-if="currentPaper?.examSpec || currentBlueprintConfig?.templateName"
            class="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-lg bg-slate-50 px-3 py-2 text-xs text-slate-600"
          >
            <span>
              规格：<strong>{{ $formatEnumLabel(ExamSpec.Map, currentPaper?.examSpec || 'CUSTOM') }}</strong>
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
          <div v-if="specTable?.alerts && specTable.alerts.length > 0" class="mt-4 space-y-2">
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
            class="mt-4 flex items-center gap-2 rounded-xl border border-green-200 bg-green-50 px-3 py-2 text-xs text-green-700"
          >
            <check-circle2 :size="14" class="shrink-0" />
            <span>各项多维细目表指标符合蓝图目标</span>
          </div>

          <!-- 难度梯度分布 -->
          <div v-if="normalizedDifficultyStats.length > 0" class="mt-4 space-y-2">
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
          <div v-if="normalizedCognitiveStats.length > 0" class="mt-4 space-y-2">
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
          <div v-if="normalizedCompetencyCoverage.length > 0" class="mt-4 space-y-2">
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
      </aside>
    </div>

    <!-- 空试卷提示 -->
    <div
      v-else
      class="flex flex-col items-center justify-center rounded-2xl border border-dashed border-slate-200 bg-white py-20 text-center text-slate-500"
    >
      <download :size="36" class="mb-3 opacity-30" />
      <p class="text-base font-medium text-slate-600">请选择已有试卷，或从试题篮新建一份组卷</p>
      <p class="mt-1 text-xs">支持套用上海生物学等级考 (7:2:1) / 合格考 (8:1:1) 蓝图并实时校验</p>
      <el-button type="primary" class="mt-4" @click="openCreatePaperDialog">
        <span class="flex items-center gap-1"><plus :size="15" /> 新建组卷</span>
      </el-button>
    </div>

    <!-- 新建组卷弹窗 -->
    <el-dialog v-model="createDialogVisible" title="从试题篮新建试卷" width="520px" align-center>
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
          <el-form-item prop="examSpec" label="考试规格">
            <el-select v-model="createForm.examSpec" class="w-full">
              <el-option v-for="item in ExamSpec.Options" :key="item.uid" :label="item.label" :value="item.value" />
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
      </el-form>
      <template #footer>
        <el-button @click="createDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="creatingPaper" @click="handleCreatePaperSubmit">
          创建并编排{{ paperStore.count > 0 ? ` (${paperStore.count} 项入卷)` : '' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 逐题细目表预览弹窗 -->
    <el-dialog
      v-model="showSpecRowsDialog"
      class="max-h-[90vh]! w-[calc(100%-2rem)]! max-w-6xl!"
      header-class="p-0!"
      align-center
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
  </div>
</template>
