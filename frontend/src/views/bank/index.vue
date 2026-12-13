<script setup lang="ts">
import {
  Search as SearchIcon,
  SlidersHorizontal,
  Trash2,
  Loader2,
  RotateCcw,
  ArrowUpDown,
  ShoppingBag,
  Check,
  CheckCircle2,
  Layers,
  ChevronDown,
  ChevronUp,
  UploadCloud,
  BookOpen,
  SquarePen,
  X,
} from 'lucide-vue-next'
import { deleteQuestionV2, getKnowledgePointTree, getQuestionGroup, queryQuestionsV2 } from '@/api/question-bank'
import { getRegionTree } from '@/api/system'
import type { KnowledgePointNode, QuestionBankItem, QuestionEditSaveResult, QuestionQuery } from '@/types/question'
import type { RegionOption } from '@/types/region'
import type { PageParams } from '@/types/api'
import PageEmptyState from '@/components/common/PageEmptyState.vue'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import PaperUpload from '@/views/paper/PaperUpload.vue'
import QuestionDetailDialog from './QuestionDetailDialog.vue'
import { useRouter } from 'vue-router'
import { useInfiniteScroll } from '@vueuse/core'
import { Grade, Subject } from '@/enums/modules/common'
import {
  CognitiveLevel,
  ContextType,
  DifficultyLevel,
  QuestionType,
  ThinkingLevel,
} from '@/enums/modules/question'
import { PaperType } from '@/enums/modules/paper'
import type { CascaderInstance, FormInstance, TreeInstance } from 'element-plus'
import { usePaperStore } from '@/stores/paper'
import { formatCognitiveLabel, parseQuestionOptions } from '@/utils/question'

defineOptions({
  name: 'QuestionManagement',
})

const router = useRouter()
const paperStore = usePaperStore()

// 原地导入试卷弹窗状态
const uploadVisible = ref(false)

/**
 * 导入试卷成功后刷新题库列表
 */
const handleImportSuccess = async () => {
  await loadBankList(true)
}

// --- 列表与筛选状态 ---
const loading = ref(false)
const questions = ref<QuestionBankItem[]>([])
const total = ref(0)
const hasMore = ref(true)
const pageParams = reactive<PageParams>({
  page: 0,
  size: 20,
  sort: 'createTime,desc',
})

// 折叠展开状态（记录展开了共享材料的卡片 ID）
const expandedMaterialIds = ref<Set<string>>(new Set())

// 详情弹窗
const detailVisible = ref(false)
const detailQuestion = ref<QuestionBankItem | null>(null)
const detailInitialMode = ref<'view' | 'edit'>('view')

// 批量选择状态
const selectedQuestionIds = ref<Set<string>>(new Set())
const isAllSelected = computed(() => {
  return questions.value.length > 0 && selectedQuestionIds.value.size === questions.value.length
})
const isIndeterminate = computed(() => {
  return selectedQuestionIds.value.size > 0 && selectedQuestionIds.value.size < questions.value.length
})

// 筛选条件
const queryFormRef = ref<FormInstance>()
const queryForm = reactive<QuestionQuery>({
  keyword: '',
  subject: '',
  grade: '',
  questionType: '',
  difficultyLevel: '',
  cognitiveLevel: '',
  thinkingLevel: '',
  contextType: '',
  knowledgePointId: '',
  sourceYear: '',
  sourceRegion: '',
})

// 知识点树数据与侧边栏状态（随学科切换刷新）
const kpTreeRef = ref<TreeInstance>()
const knowledgeTree = ref<KnowledgePointNode[]>([])
const loadingKp = ref(false)
const kpFilterText = ref('')
const kpTreeVersion = ref(0)
const mobileSidebarOpen = ref(false)

// 地区级联选择器数据
const regionOptions = ref<RegionOption[]>([])
const selectedRegion = ref<number[]>([])
const regionCascaderRef = ref<CascaderInstance>()

// 右侧高级细目筛选折叠态
const advancedFilterVisible = ref(false)

const defaultExpandedKpIds = computed(() => knowledgeTree.value.map((node) => node.id))

const activeAdvancedFilterCount = computed(() => {
  return [
    queryForm.grade,
    queryForm.contextType,
    queryForm.thinkingLevel,
    queryForm.sourceYear,
    queryForm.sourceRegion,
  ].filter(Boolean).length
})

const findKnowledgePointName = (nodes: KnowledgePointNode[], targetId: string): string => {
  for (const node of nodes) {
    if (String(node.id) === targetId) return node.name
    if (node.children?.length) {
      const found = findKnowledgePointName(node.children, targetId)
      if (found) return found
    }
  }
  return ''
}

const selectedKnowledgePointName = computed(() => {
  if (!queryForm.knowledgePointId) return ''
  return findKnowledgePointName(knowledgeTree.value, String(queryForm.knowledgePointId))
})

watch(kpFilterText, (val) => {
  kpTreeRef.value?.filter(val)
})

const filterKnowledgeNode = (value: string, data: Record<string, unknown>) => {
  if (!value.trim()) return true
  const name = typeof data.name === 'string' ? data.name : ''
  return name.toLowerCase().includes(value.trim().toLowerCase())
}

const sortOptions = [
  { label: '最新创建', value: 'createTime,desc' },
  { label: '最早创建', value: 'createTime,asc' },
]

const hasActiveFilters = computed(() => {
  return Boolean(
    queryForm.keyword?.trim() ||
      queryForm.subject ||
      queryForm.grade ||
      queryForm.questionType ||
      queryForm.difficultyLevel ||
      queryForm.cognitiveLevel ||
      queryForm.thinkingLevel ||
      queryForm.contextType ||
      queryForm.knowledgePointId ||
      queryForm.sourceYear ||
      queryForm.sourceRegion?.trim(),
  )
})

/**
 * 加载知识点树（仅在选定学科后加载，避免跨学科知识树混杂）
 */
const loadKnowledgePoints = async (subject?: string) => {
  if (!subject) {
    knowledgeTree.value = []
    loadingKp.value = false
    return
  }
  loadingKp.value = true
  try {
    knowledgeTree.value = await getKnowledgePointTree(subject)
    kpTreeVersion.value++
    if (kpFilterText.value.trim()) {
      await nextTick()
      kpTreeRef.value?.filter(kpFilterText.value)
    }
  } catch {
    knowledgeTree.value = []
  } finally {
    loadingKp.value = false
  }
}

/**
 * 选中或取消选中左侧知识点节点
 */
const handleKnowledgeNodeClick = async (node: KnowledgePointNode) => {
  const clickedId = String(node.id)
  if (String(queryForm.knowledgePointId || '') === clickedId) {
    queryForm.knowledgePointId = ''
    kpTreeRef.value?.setCurrentKey(undefined)
  } else {
    queryForm.knowledgePointId = clickedId
  }
  await handleSearch()
}

/**
 * 清除当前知识点筛选，回到全部知识点
 */
const handleClearKnowledgePoint = async () => {
  if (!queryForm.knowledgePointId) return
  queryForm.knowledgePointId = ''
  kpTreeRef.value?.setCurrentKey(undefined)
  await handleSearch()
}

/**
 * 构建提交给后端 v2 接口的查询参数
 */
const buildQueryParams = (): Partial<PageParams> & QuestionQuery => {
  const trimmedKeyword = queryForm.keyword?.trim() || undefined
  return {
    ...pageParams,
    keyword: trimmedKeyword,
    subject: queryForm.subject || undefined,
    grade: queryForm.grade || undefined,
    questionType: queryForm.questionType || undefined,
    difficultyLevel: queryForm.difficultyLevel || undefined,
    cognitiveLevel: queryForm.cognitiveLevel || undefined,
    thinkingLevel: queryForm.thinkingLevel || undefined,
    contextType: queryForm.contextType || undefined,
    knowledgePointId: queryForm.knowledgePointId || undefined,
    sourceYear: queryForm.sourceYear || undefined,
    sourceRegion: queryForm.sourceRegion?.trim() || undefined,
  }
}

/**
 * 加载题库列表
 */
const loadBankList = async (reset = false) => {
  if (reset) {
    pageParams.page = 0
    hasMore.value = true
    questions.value = []
    selectedQuestionIds.value.clear()
  }

  if (loading.value || !hasMore.value) return

  loading.value = true
  try {
    const params = buildQueryParams()
    const res = await queryQuestionsV2(params)
    if (res.content && res.content.length > 0) {
      questions.value.push(...res.content)
      pageParams.page++
    }
    total.value = res.totalElements ?? questions.value.length
    hasMore.value = !res.last
  } catch {
    ElMessage.error('加载题库失败，请稍后重试')
    hasMore.value = false
  } finally {
    loading.value = false
  }
}

const handleSearch = async () => {
  await loadBankList(true)
}

/**
 * IME 输入法组合态安全的回车搜索处理
 */
const handleSearchKeydown = (e: KeyboardEvent | Event) => {
  const keyEvent = e as KeyboardEvent
  if (keyEvent.isComposing || keyEvent.keyCode === 229) return
  void handleSearch()
}

const handleSubjectChange = async () => {
  queryForm.knowledgePointId = ''
  kpFilterText.value = ''
  kpTreeRef.value?.setCurrentKey(undefined)
  await Promise.all([loadKnowledgePoints(queryForm.subject), handleSearch()])
}

const handleRegionChange = () => {
  const [firstNode] = regionCascaderRef.value?.getCheckedNodes(false) ?? []
  queryForm.sourceRegion = firstNode ? firstNode.pathLabels.join('·') : ''
  void handleSearch()
}

const handleReset = async () => {
  queryFormRef.value?.resetFields()
  queryForm.subject = ''
  queryForm.knowledgePointId = ''
  queryForm.contextType = ''
  queryForm.grade = ''
  queryForm.thinkingLevel = ''
  queryForm.sourceYear = ''
  queryForm.sourceRegion = ''
  selectedRegion.value = []
  kpFilterText.value = ''
  knowledgeTree.value = []
  kpTreeRef.value?.setCurrentKey(undefined)
  await loadBankList(true)
}

const toggleMaterialExpand = (id: string) => {
  const next = new Set(expandedMaterialIds.value)
  if (next.has(id)) {
    next.delete(id)
  } else {
    next.add(id)
  }
  expandedMaterialIds.value = next
}

const handleSelectAll = (val: boolean) => {
  if (val) {
    questions.value.forEach((question) => selectedQuestionIds.value.add(question.id))
  } else {
    selectedQuestionIds.value.clear()
  }
}

const toggleSelectQuestion = (id: string) => {
  const next = new Set(selectedQuestionIds.value)
  if (next.has(id)) {
    next.delete(id)
  } else {
    next.add(id)
  }
  selectedQuestionIds.value = next
}

/**
 * 打开母题详情或编辑弹窗
 */
const openQuestionDetail = (q: QuestionBankItem, mode: 'view' | 'edit' = 'view') => {
  detailQuestion.value = q
  detailInitialMode.value = mode
  detailVisible.value = true
}

/**
 * 试题在线编辑保存后原地同步当前详情、列表卡片（含同大题其他子问）与试题篮缓存
 */
const handleQuestionUpdated = (result: QuestionEditSaveResult) => {
  const { question: updated, groupPatch } = result
  detailQuestion.value = updated

  questions.value = questions.value.map((item) => {
    if (item.id === updated.id) {
      return updated
    }
    if (groupPatch && item.groupId != null && String(item.groupId) === String(groupPatch.groupId)) {
      return {
        ...item,
        groupTitle: groupPatch.groupTitle,
        sharedMaterial: groupPatch.sharedMaterial,
      }
    }
    return item
  })

  paperStore.syncUpdatedQuestion(updated, groupPatch)
}

/**
 * 组装卡片底部纯净来源摘要（学科 · 学年 · 地区 · 试卷类型）
 */
const formatQuestionSource = (question: QuestionBankItem) => {
  return [
    question.subject ? Subject.Map[question.subject]?.label : '',
    question.sourceYear,
    question.sourceRegion,
    question.sourcePaperType ? PaperType.Map[question.sourcePaperType]?.label : '',
  ]
    .filter((v): v is string => Boolean(v && v !== '-'))
    .join(' · ')
}

/**
 * 列表卡片最多外显的知识点数量（其余折叠为 +N）
 */
const MAX_VISIBLE_KNOWLEDGE_POINTS = 3

/**
 * 按所属大题一键整组加入/移出试题篮（拉取完整开篇材料、阶段性材料与全部递进子问）
 */
const addingGroupIds = ref<Set<string>>(new Set())

const handleToggleGroupBasket = async (question: QuestionBankItem) => {
  const groupId = question.groupId
  if (!groupId) return
  if (paperStore.hasGroup(groupId)) {
    paperStore.removeGroup(groupId)
    ElMessage.info('已将整道情境大题移出试题篮')
    return
  }
  if (addingGroupIds.value.has(groupId)) return
  const nextLoading = new Set(addingGroupIds.value)
  nextLoading.add(groupId)
  addingGroupIds.value = nextLoading
  try {
    const group = await getQuestionGroup(groupId)
    paperStore.addGroup(group)
  } catch {
    ElMessage.error('加载完整大题信息失败')
  } finally {
    const after = new Set(addingGroupIds.value)
    after.delete(groupId)
    addingGroupIds.value = after
  }
}

/**
 * 删除单题
 */
const handleDeleteQuestion = (question: QuestionBankItem) => {
  ElMessageBox.confirm('确定要删除这道母题吗？删除后可在回收策略中恢复或彻底清理。', '确认删除母题', {
    type: 'warning',
    confirmButtonText: '确认删除',
    cancelButtonText: '取消',
    confirmButtonClass: 'el-button--danger',
    cancelButtonClass: 'is-text',
  })
    .then(async () => {
      await deleteQuestionV2(question.id)
      ElMessage.success('已删除母题')
      await loadBankList(true)
    })
    .catch(() => {})
}

/**
 * 批量删除选中母题
 */
/**
 * 将当前多选的试题批量加入试题篮（自动去重并清空勾选，防止误删）
 */
const handleBatchAddToBasket = () => {
  if (selectedQuestionIds.value.size === 0) return
  const selected = questions.value.filter((q) => selectedQuestionIds.value.has(q.id))
  if (selected.length === 0) return

  const { added, skipped } = paperStore.addQuestionsBatch(selected)
  if (added === 0) {
    ElMessage.info('所选试题均已在试题篮中')
  } else if (skipped > 0) {
    ElMessage.success(`已将 ${added} 道试题加入试题篮（${skipped} 道已在篮中已跳过）`)
  } else {
    ElMessage.success(`已将 ${added} 道试题加入试题篮`)
  }
  selectedQuestionIds.value.clear()
}

const handleBatchDelete = async () => {
  if (selectedQuestionIds.value.size === 0) return
  try {
    await ElMessageBox.confirm(`确定要删除选中的 ${selectedQuestionIds.value.size} 道母题吗？`, '批量删除', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger',
      cancelButtonClass: 'is-text',
    })
    await Promise.all(Array.from(selectedQuestionIds.value).map((id) => deleteQuestionV2(id)))
    ElMessage.success('批量删除完成')
    await loadBankList(true)
  } catch {
    // 用户取消
  }
}

// 监听滚动加载更多
useInfiniteScroll(
  window,
  async () => {
    await loadBankList()
  },
  { distance: 50 },
)

onMounted(async () => {
  const [, regions] = await Promise.all([loadBankList(true), getRegionTree().catch(() => [])])
  regionOptions.value = regions
})
</script>

<template>
  <div class="animate-slide-up mx-auto flex w-full flex-1 flex-col gap-5 py-4 lg:flex-row">
    <!-- 左侧常驻学科与知识点目录栏 -->
    <aside
      aria-label="学科与知识点目录"
      class="flex w-full shrink-0 flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xs lg:sticky lg:top-22 lg:h-[calc(100dvh-6.5rem)] lg:w-72 lg:self-start xl:w-76"
    >
      <div class="flex items-center justify-between gap-2 border-b border-slate-100 px-4 py-3">
        <div class="flex items-center gap-2 text-sm font-semibold text-slate-800">
          <book-open :size="16" class="text-brand-600 shrink-0" aria-hidden="true" />
          <span>知识点目录</span>
        </div>

        <div class="flex items-center gap-1">
          <button
            v-if="queryForm.knowledgePointId"
            type="button"
            class="cursor-pointer rounded-md border-none bg-transparent px-1.5 py-0.5 text-xs text-slate-500 transition-colors hover:bg-slate-100 hover:text-brand-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
            @click="handleClearKnowledgePoint"
          >
            清除
          </button>
          <button
            type="button"
            :aria-expanded="mobileSidebarOpen"
            class="flex items-center gap-1 rounded-md border-none bg-transparent px-1.5 py-0.5 text-xs text-slate-500 transition-colors hover:bg-slate-100 lg:hidden"
            @click="mobileSidebarOpen = !mobileSidebarOpen"
          >
            <span>{{ mobileSidebarOpen ? '收起' : '展开' }}</span>
            <chevron-up v-if="mobileSidebarOpen" :size="14" aria-hidden="true" />
            <chevron-down v-else :size="14" aria-hidden="true" />
          </button>
        </div>
      </div>

      <div :class="mobileSidebarOpen ? 'flex' : 'hidden lg:flex'" class="min-h-0 flex-1 flex-col">
        <!-- 学科选择 + 知识点搜索 -->
        <div class="space-y-2 border-b border-slate-100 p-3">
          <el-select
            v-model="queryForm.subject"
            placeholder="请选择学科"
            clearable
            size="small"
            class="w-full"
            :empty-values="[null, undefined]"
            :value-on-clear="''"
            @change="handleSubjectChange"
          >
            <el-option label="全部学科" value="" />
            <el-option v-for="item in Subject.Options" :key="item.uid" :label="item.label" :value="item.value" />
          </el-select>

          <el-input
            v-model="kpFilterText"
            size="small"
            :disabled="!queryForm.subject"
            :placeholder="queryForm.subject ? '筛选知识点名称...' : '选择学科后可筛选知识点'"
            clearable
          >
            <template #prefix>
              <search-icon :size="14" class="text-slate-400" aria-hidden="true" />
            </template>
          </el-input>
        </div>

        <!-- 未选学科引导态 / 已选学科知识点目录树 -->
        <div class="max-h-72 flex-1 overflow-y-auto p-2 lg:max-h-none">
          <div
            v-if="!queryForm.subject"
            class="flex h-full min-h-40 flex-col items-center justify-center gap-2 px-4 text-center"
          >
            <div class="flex h-10 w-10 items-center justify-center rounded-xl bg-slate-100 text-slate-400">
              <book-open :size="18" aria-hidden="true" />
            </div>
            <p class="text-xs font-medium text-slate-600">请先选择学科</p>
            <p class="text-xs leading-relaxed text-slate-400">选定学科后将加载对应课标知识点目录树</p>
          </div>

          <template v-else>
            <button
              type="button"
              class="mb-1 flex w-full cursor-pointer items-center justify-between rounded-lg border-none px-2.5 py-1.5 text-left text-xs transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              :class="
                !queryForm.knowledgePointId
                  ? 'bg-brand-50 font-medium text-brand-700'
                  : 'bg-transparent text-slate-600 hover:bg-slate-100'
              "
              @click="handleClearKnowledgePoint"
            >
              <span>全部知识点</span>
              <span
                v-if="!queryForm.knowledgePointId"
                class="h-1.5 w-1.5 rounded-full bg-brand-600"
                aria-hidden="true"
              ></span>
            </button>

            <div v-if="loadingKp" class="flex items-center justify-center gap-2 py-8 text-xs text-slate-400">
              <loader2 :size="16" class="animate-spin" aria-hidden="true" />
              <span>加载知识点目录...</span>
            </div>

            <el-tree
              v-else-if="knowledgeTree.length > 0"
              :key="kpTreeVersion"
              ref="kpTreeRef"
              class="kp-tree"
              :data="knowledgeTree"
              :props="{ label: 'name', children: 'children' }"
              node-key="id"
              highlight-current
              :current-node-key="queryForm.knowledgePointId || undefined"
              :default-expanded-keys="defaultExpandedKpIds"
              :expand-on-click-node="false"
              :filter-node-method="filterKnowledgeNode"
              @node-click="handleKnowledgeNodeClick"
            >
              <template #default="{ data }">
                <span :title="data.name" class="truncate text-xs">
                  {{ data.name }}
                </span>
              </template>
            </el-tree>

            <div v-else class="py-8 text-center text-xs text-slate-400">该学科暂无知识点目录</div>
          </template>
        </div>
      </div>
    </aside>

    <!-- 右侧主内容区：精简筛选 + 操作栏 + 单列试题流 -->
    <div class="flex min-w-0 flex-1 flex-col gap-3">
      <!-- 多维筛选栏（默认单行，次要细目维度平滑折叠收纳） -->
      <search aria-label="题库多维筛选">
        <el-form
          ref="queryFormRef"
          :model="queryForm"
          class="flex flex-col rounded-2xl border border-slate-200 bg-white p-3.5 shadow-2xs"
          @submit.prevent
        >
          <div class="flex flex-wrap items-center gap-2.5">
            <div class="min-w-[180px] flex-1">
              <el-form-item prop="keyword" class="mb-0!">
                <el-input
                  v-model="queryForm.keyword"
                  placeholder="搜索题干、解析或情境关键词..."
                  clearable
                  @keydown.enter="handleSearchKeydown"
                  @clear="handleSearch"
                  @blur="handleSearch"
                >
                  <template #prefix>
                    <search-icon :size="16" class="text-slate-400" aria-hidden="true" />
                  </template>
                </el-input>
              </el-form-item>
            </div>

            <el-form-item prop="questionType" class="mb-0! w-28">
              <el-select
                v-model="queryForm.questionType"
                placeholder="题型"
                clearable
                :empty-values="[null, undefined]"
                :value-on-clear="''"
                @change="handleSearch"
              >
                <el-option label="全部题型" value="" />
                <el-option v-for="item in QuestionType.Options" :key="item.uid" :label="item.label" :value="item.value" />
              </el-select>
            </el-form-item>

            <el-form-item prop="difficultyLevel" class="mb-0! w-28">
              <el-select
                v-model="queryForm.difficultyLevel"
                placeholder="难度"
                clearable
                :empty-values="[null, undefined]"
                :value-on-clear="''"
                @change="handleSearch"
              >
                <el-option label="全部难度" value="" />
                <el-option
                  v-for="item in DifficultyLevel.Options"
                  :key="item.uid"
                  :label="item.label"
                  :value="item.value"
                />
              </el-select>
            </el-form-item>

            <el-form-item prop="cognitiveLevel" class="mb-0! w-40">
              <el-select
                v-model="queryForm.cognitiveLevel"
                placeholder="认知水平"
                clearable
                :empty-values="[null, undefined]"
                :value-on-clear="''"
                @change="handleSearch"
              >
                <el-option label="全部认知水平" value="" />
                <el-option
                  v-for="item in CognitiveLevel.Options"
                  :key="item.uid"
                  :label="item.label"
                  :value="item.value"
                />
              </el-select>
            </el-form-item>

            <el-button
              plain
              class="bank-filter-btn px-3!"
              :class="
                advancedFilterVisible || activeAdvancedFilterCount > 0
                  ? 'border-brand-200! bg-brand-50! text-brand-700! hover:border-brand-300! hover:bg-brand-100/70!'
                  : ''
              "
              :aria-expanded="advancedFilterVisible"
              aria-controls="bank-advanced-filters"
              @click="advancedFilterVisible = !advancedFilterVisible"
            >
              <div class="flex items-center gap-1.5">
                <sliders-horizontal :size="14" aria-hidden="true" />
                <span>更多筛选</span>
                <span
                  v-if="activeAdvancedFilterCount > 0"
                  class="inline-flex h-4 min-w-4 items-center justify-center rounded-full bg-brand-600 px-1 text-[10px] font-semibold text-white tabular-nums"
                >
                  {{ activeAdvancedFilterCount }}
                </span>
                <chevron-down
                  :size="14"
                  aria-hidden="true"
                  class="transition-transform duration-200 motion-reduce:transition-none"
                  :class="advancedFilterVisible ? 'rotate-180' : ''"
                />
              </div>
            </el-button>

            <div class="flex flex-none items-center gap-2">
              <el-button plain class="bank-filter-btn px-3!" @click="handleReset">
                <div class="flex items-center gap-1">
                  <rotate-ccw :size="15" aria-hidden="true" />
                  <span class="hidden sm:inline">重置</span>
                </div>
              </el-button>
              <el-button type="primary" class="bank-filter-btn px-3.5!" @click="handleSearch">
                <div class="flex items-center gap-1">
                  <search-icon :size="15" aria-hidden="true" />
                  <span class="hidden sm:inline">查询</span>
                </div>
              </el-button>
            </div>
          </div>

          <!-- 平滑展开/收起的高级细目表属性筛选 -->
          <div
            id="bank-advanced-filters"
            class="advanced-filter-panel -mx-0.5"
            :class="{ 'is-open': advancedFilterVisible }"
            :inert="!advancedFilterVisible"
          >
            <div class="advanced-filter-inner">
              <div class="mt-3 flex flex-wrap items-center gap-2.5 border-t border-slate-100 px-0.5 pt-3 pb-0.5">
                <el-form-item prop="grade" class="mb-0! w-32">
                  <el-select
                    v-model="queryForm.grade"
                    placeholder="年级"
                    clearable
                    :empty-values="[null, undefined]"
                    :value-on-clear="''"
                    @change="handleSearch"
                  >
                    <el-option label="全部年级" value="" />
                    <el-option v-for="item in Grade.Options" :key="item.uid" :label="item.label" :value="item.value" />
                  </el-select>
                </el-form-item>

                <el-form-item prop="contextType" class="mb-0! w-40">
                  <el-select
                    v-model="queryForm.contextType"
                    placeholder="情境类型"
                    clearable
                    :empty-values="[null, undefined]"
                    :value-on-clear="''"
                    @change="handleSearch"
                  >
                    <el-option label="全部情境" value="" />
                    <el-option
                      v-for="item in ContextType.Options"
                      :key="item.uid"
                      :label="item.label"
                      :value="item.value"
                    />
                  </el-select>
                </el-form-item>

                <el-form-item prop="thinkingLevel" class="mb-0! w-44">
                  <el-select
                    v-model="queryForm.thinkingLevel"
                    placeholder="思维层级"
                    clearable
                    :empty-values="[null, undefined]"
                    :value-on-clear="''"
                    @change="handleSearch"
                  >
                    <el-option label="全部思维层级" value="" />
                    <el-option
                      v-for="item in ThinkingLevel.Options"
                      :key="item.uid"
                      :label="item.label"
                      :value="item.value"
                    />
                  </el-select>
                </el-form-item>

                <el-form-item prop="sourceYear" class="mb-0! w-32">
                  <el-date-picker
                    v-model="queryForm.sourceYear"
                    type="year"
                    placeholder="来源年份"
                    class="w-full!"
                    value-format="YYYY"
                    format="YYYY年"
                    :disabled-date="(time: Date) => time.getTime() > Date.now()"
                    @change="handleSearch"
                  />
                </el-form-item>

                <el-form-item prop="sourceRegion" class="mb-0! w-44">
                  <el-cascader
                    ref="regionCascaderRef"
                    v-model="selectedRegion"
                    placeholder="来源地区"
                    separator="·"
                    clearable
                    class="w-full"
                    :options="regionOptions"
                    :props="{ expandTrigger: 'hover', checkStrictly: true }"
                    @change="handleRegionChange"
                  />
                </el-form-item>
              </div>
            </div>
          </div>
        </el-form>
      </search>

      <!-- 操作栏 -->
      <div class="flex flex-wrap items-center justify-between gap-2 transition-all duration-300 ease-in-out">
        <div class="flex flex-wrap items-center gap-2">
          <button
            type="button"
            :aria-pressed="isAllSelected"
            :disabled="questions.length === 0"
            class="group flex cursor-pointer items-center gap-2 rounded-lg border-none bg-transparent p-1.5 transition-colors hover:bg-black/5 active:scale-95 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 disabled:cursor-not-allowed disabled:opacity-50"
            @click="handleSelectAll(!(isAllSelected || selectedQuestionIds.size > 0))"
          >
            <div
              class="relative flex h-5 w-5 items-center justify-center rounded transition-colors"
              :class="
                isAllSelected || isIndeterminate
                  ? 'bg-brand-600 text-white'
                  : 'group-hover:border-brand-400 border-2 border-slate-300 bg-white'
              "
            >
              <check v-if="isAllSelected" :size="14" :stroke-width="3" aria-hidden="true" />
              <div v-else-if="isIndeterminate" class="h-0.5 w-3 bg-white"></div>
            </div>
            <span
              class="text-sm font-medium transition-colors"
              :class="selectedQuestionIds.size > 0 ? 'text-brand-600' : 'text-slate-600 group-hover:text-slate-900'"
            >
              全选
            </span>
          </button>

          <div class="h-4 w-px bg-slate-200"></div>

          <div class="flex items-center gap-2 text-sm font-medium">
            <span v-if="selectedQuestionIds.size > 0" class="text-brand-600">
              已选择 <span class="font-mono font-bold tabular-nums">{{ selectedQuestionIds.size }}</span> 项
            </span>
            <span v-else class="text-slate-500">
              共 <span class="text-brand-600 font-mono font-bold tabular-nums">{{ total }}</span> 道试题
            </span>
          </div>

          <span
            v-if="selectedKnowledgePointName"
            class="inline-flex max-w-[260px] items-center gap-1 rounded-full border border-brand-200 bg-brand-50 px-2.5 py-0.5 text-xs text-brand-700"
          >
            <span class="truncate">{{ selectedKnowledgePointName }}</span>
            <button
              type="button"
              aria-label="清除当前知识点筛选"
              class="flex shrink-0 cursor-pointer items-center justify-center rounded-full border-none bg-transparent p-0.5 text-brand-500 transition-colors hover:bg-brand-100 hover:text-brand-800 focus-visible:outline-2 focus-visible:outline-brand-600"
              @click="handleClearKnowledgePoint"
            >
              <x :size="12" aria-hidden="true" />
            </button>
          </span>

          <template v-if="selectedQuestionIds.size > 0">
            <el-button
              type="primary"
              size="small"
              plain
              class="ml-2"
              @click="handleBatchAddToBasket"
            >
              <div class="flex items-center gap-1">
                <shopping-bag :size="14" aria-hidden="true" />
                <span>加入组卷 ({{ selectedQuestionIds.size }})</span>
              </div>
            </el-button>

            <el-button
              type="danger"
              size="small"
              plain
              @click="handleBatchDelete"
            >
              <div class="flex items-center gap-1">
                <trash2 :size="14" aria-hidden="true" />
                <span>删除 ({{ selectedQuestionIds.size }})</span>
              </div>
            </el-button>
          </template>
        </div>

      <div class="flex items-center gap-2.5">
        <el-button
          v-if="paperStore.count > 0"
          plain
          size="small"
          class="px-3!"
          @click="router.push('/studio')"
        >
          <span class="flex items-center gap-1.5">
            <shopping-bag :size="14" aria-hidden="true" />
            <span>
              试题篮已选 <span class="text-brand-600 font-mono font-bold tabular-nums">{{ paperStore.count }}</span> 项
            </span>
          </span>
        </el-button>

        <el-select
          v-model="pageParams.sort"
          placeholder="排序"
          size="small"
          class="order-select"
          placement="bottom-end"
          :suffix-icon="''"
          @change="handleSearch"
        >
          <template #prefix>
            <arrow-up-down :size="14" />
          </template>
          <el-option v-for="item in sortOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </div>
    </div>

    <!-- 试题列表视图（单列纵向卡片流，每题自适应内容高度） -->
    <div v-if="questions.length > 0" class="flex flex-col gap-4">
      <el-card
        v-for="(question, questionIndex) in questions"
        :key="question.id"
        shadow="hover"
        class="bank-card group hover:border-brand-200! cursor-pointer"
        body-class="px-5! py-4!"
      >
        <article class="flex flex-col">
          <!-- 卡片头部：原生精致勾选框 + 序号详情触发器 + 核心属性（题型 / 难度 / 认知水平标签） -->
          <header class="flex items-center justify-between gap-2">
            <div class="flex min-w-0 items-center gap-2">
              <label
                :for="`select-question-${question.id}`"
                class="qf-checkbox-hit -m-1 flex shrink-0 cursor-pointer items-center justify-center rounded-md transition-colors hover:bg-slate-100"
              >
                <input
                  :id="`select-question-${question.id}`"
                  type="checkbox"
                  class="qf-checkbox bank-card-checkbox"
                  :checked="selectedQuestionIds.has(question.id)"
                  :aria-label="`选择第 ${questionIndex + 1} 题`"
                  @change="toggleSelectQuestion(question.id)"
                />
              </label>

              <div class="flex flex-wrap items-center gap-1.5">
                <button
                  type="button"
                  class="bank-card-trigger cursor-pointer border-none bg-transparent p-0 font-mono text-sm font-semibold text-slate-500 tabular-nums select-none"
                  :aria-label="`查看第 ${questionIndex + 1} 题详情`"
                  @click="openQuestionDetail(question)"
                >
                  {{ questionIndex + 1 }}.
                </button>
                <span
                  class="inline-flex items-center rounded-md border border-slate-200/80 bg-slate-100/90 px-2 py-0.5 text-xs font-semibold text-slate-700"
                >
                  {{ $formatEnumLabel(QuestionType.Map, question.questionType) }}
                </span>
                <span
                  v-if="question.difficultyLevel"
                  class="inline-flex items-center rounded-md border border-slate-200/80 bg-white px-2 py-0.5 text-xs font-normal text-slate-600"
                >
                  {{ $formatEnumLabel(DifficultyLevel.Map, question.difficultyLevel) }}
                </span>
                <span
                  v-if="question.cognitiveLevel"
                  class="inline-flex items-center rounded-md border border-slate-200/80 bg-white px-2 py-0.5 text-xs font-normal text-slate-600"
                >
                  {{ formatCognitiveLabel(question.cognitiveLevel) }}
                </span>
              </div>
            </div>

            <div class="flex shrink-0 items-center gap-1">
              <button
                type="button"
                :aria-label="`编辑第 ${questionIndex + 1} 题`"
                title="编辑试题"
                class="flex min-h-6 min-w-6 shrink-0 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 opacity-0 transition-[color,opacity] group-focus-within:opacity-100 group-hover:opacity-100 hover:text-brand-600 focus-visible:opacity-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 [@media(hover:none)]:opacity-100"
                @click="openQuestionDetail(question, 'edit')"
              >
                <square-pen :size="15" aria-hidden="true" />
              </button>
              <button
                type="button"
                :aria-label="`删除第 ${questionIndex + 1} 题`"
                title="删除试题"
                class="flex min-h-6 min-w-6 shrink-0 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 opacity-0 transition-[color,opacity] group-focus-within:opacity-100 group-hover:opacity-100 hover:text-red-500 focus-visible:opacity-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 [@media(hover:none)]:opacity-100"
                @click="handleDeleteQuestion(question)"
              >
                <trash2 :size="15" aria-hidden="true" />
              </button>
            </div>
          </header>

          <!-- 所属大题折叠材料（原生按钮触发，支持键盘展开与无障碍状态宣告） -->
          <div
            v-if="question.groupId || question.groupTitle || question.sharedMaterial"
            class="mt-2.5 rounded-lg border border-slate-200/70 bg-slate-50/60 text-xs"
          >
            <button
              type="button"
              :aria-expanded="expandedMaterialIds.has(question.id)"
              class="group/mat flex w-full cursor-pointer items-center justify-between gap-2 rounded-lg border-none bg-transparent px-3 py-1.5 text-left font-medium text-slate-700 transition-colors hover:bg-slate-100/70 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              @click="toggleMaterialExpand(question.id)"
            >
              <span class="flex min-w-0 items-center gap-1.5 truncate">
                <layers :size="13" class="shrink-0 text-slate-400" aria-hidden="true" />
                <span class="truncate">所属大题：{{ question.groupTitle || '综合大题' }}</span>
                <span v-if="question.subOrder" class="font-mono text-slate-500 tabular-nums">第({{ question.subOrder }})问</span>
              </span>
              <span class="flex shrink-0 items-center gap-0.5 text-slate-500 transition-colors group-hover/mat:text-brand-600">
                <span>{{ expandedMaterialIds.has(question.id) ? '收起材料' : '预览材料' }}</span>
                <chevron-up v-if="expandedMaterialIds.has(question.id)" :size="13" aria-hidden="true" />
                <chevron-down v-else :size="13" aria-hidden="true" />
              </span>
            </button>
            <div
              v-if="expandedMaterialIds.has(question.id) && question.sharedMaterial"
              class="border-t border-slate-200/70 px-3 py-2"
            >
              <markdown-render :content="question.sharedMaterial" class="text-xs text-slate-600" />
            </div>
          </div>

          <!-- 题干与选项 -->
          <div class="flex flex-1 flex-col gap-3 py-3">
            <div v-if="question.localMaterial" class="text-sm text-slate-800">
              <markdown-render :content="question.localMaterial" />
            </div>

            <div class="text-sm text-slate-800">
              <markdown-render :content="question.stem" />
            </div>

            <div
              v-if="
                ['SINGLE_CHOICE', 'MULTIPLE_CHOICE', 'TRUE_FALSE', 'NUMBER_SELECTION'].includes(question.questionType) &&
                question.options
              "
              class="flex flex-col gap-1.5"
            >
              <div v-for="(option, optionIndex) in parseQuestionOptions(question.options)" :key="optionIndex">
                <div class="block w-full pl-[1.25em] -indent-[1.25em] text-sm wrap-break-word">
                  <markdown-render
                    :content="option.key ? `${option.key}. ${option.content}` : option.content"
                    disable-list
                  />
                </div>
              </div>
            </div>
          </div>

          <!-- 核心知识点区（最多展示 3 个，超出以 +N 折叠，完整多维标注在详情弹窗查看） -->
          <div v-if="(question.knowledgePointNames?.length ?? 0) > 0" class="mb-2.5 flex flex-wrap items-center gap-1.5">
            <span
              v-for="kp in (question.knowledgePointNames || []).slice(0, MAX_VISIBLE_KNOWLEDGE_POINTS)"
              :key="kp"
              :title="kp"
              class="max-w-[320px] truncate rounded-md bg-slate-100/90 px-2 py-0.5 text-xs text-slate-600"
            >
              {{ kp }}
            </span>
            <span
              v-if="(question.knowledgePointNames?.length ?? 0) > MAX_VISIBLE_KNOWLEDGE_POINTS"
              :title="(question.knowledgePointNames || []).slice(MAX_VISIBLE_KNOWLEDGE_POINTS).join('、')"
              class="rounded-md bg-slate-100/90 px-1.5 py-0.5 text-xs font-medium text-slate-500 tabular-nums"
            >
              +{{ (question.knowledgePointNames?.length ?? 0) - MAX_VISIBLE_KNOWLEDGE_POINTS }}
            </span>
          </div>

          <!-- 底部：纯净来源元信息 + 试题篮操作 -->
          <footer class="mt-auto flex items-center justify-between gap-3 border-t border-slate-100 pt-2.5">
            <span
              v-if="formatQuestionSource(question)"
              :title="formatQuestionSource(question)"
              class="min-w-0 truncate text-xs text-slate-400 tabular-nums"
            >
              {{ formatQuestionSource(question) }}
            </span>
            <span v-else></span>

            <div class="flex shrink-0 items-center gap-2">
              <el-button
                v-if="question.groupId"
                size="small"
                class="shrink-0"
                :type="paperStore.hasGroup(question.groupId) ? 'success' : 'primary'"
                :plain="!paperStore.hasGroup(question.groupId)"
                :loading="addingGroupIds.has(question.groupId)"
                @click="handleToggleGroupBasket(question)"
              >
                <div v-if="paperStore.hasGroup(question.groupId)" class="flex items-center gap-1">
                  <check-circle2 :size="14" aria-hidden="true" />
                  <span>整组已入篮</span>
                </div>
                <div v-else class="flex items-center gap-1">
                  <layers :size="14" aria-hidden="true" />
                  <span>整组入篮</span>
                </div>
              </el-button>

              <el-button
                size="small"
                class="shrink-0"
                :type="paperStore.hasQuestion(question.id) ? 'success' : question.groupId ? 'default' : 'primary'"
                :plain="!paperStore.hasQuestion(question.id)"
                @click="paperStore.toggleQuestion(question)"
              >
                <div v-if="paperStore.hasQuestion(question.id)" class="flex items-center gap-1">
                  <check-circle2 :size="14" aria-hidden="true" />
                  <span>{{ question.groupId ? '单题已入篮' : '已入篮' }}</span>
                </div>
                <div v-else class="flex items-center gap-1">
                  <shopping-bag :size="14" aria-hidden="true" />
                  <span>{{ question.groupId ? '仅加此题' : '加入试题篮' }}</span>
                </div>
              </el-button>
            </div>
          </footer>
        </article>
      </el-card>
    </div>

    <!-- 加载中 / 结束状态 -->
    <div
      v-if="loading && questions.length > 0"
      class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-500"
    >
      <loader2 :size="24" class="animate-spin" aria-hidden="true" />
      <span>正在加载更多...</span>
    </div>
    <div
      v-if="!hasMore && questions.length > 0"
      class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-500"
    >
      没有更多数据了
    </div>

      <!-- 空状态 -->
      <page-empty-state
        v-if="!loading && questions.length === 0"
        :icon="SearchIcon"
        :title="hasActiveFilters ? '未找到匹配的试题' : '题库中还没有试题'"
        :description="
          hasActiveFilters
            ? '请尝试调整搜索关键词或多维细目表筛选条件'
            : '可点击下方按钮上传并解析试卷，校对后 AI 将自动拆题入库'
        "
      >
        <template #actions>
          <el-button v-if="hasActiveFilters" plain @click="handleReset">清空筛选条件</el-button>
          <el-button v-else type="primary" @click="uploadVisible = true">
            <span class="flex items-center gap-1"><upload-cloud :size="15" /> 导入试卷</span>
          </el-button>
        </template>
      </page-empty-state>
    </div>

    <!-- 详情 / 在线编辑弹窗 -->
    <question-detail-dialog
      v-model="detailVisible"
      :question="detailQuestion"
      :initial-mode="detailInitialMode"
      @updated="handleQuestionUpdated"
    />

    <!-- 原地导入试卷弹窗 -->
    <paper-upload v-model="uploadVisible" @success="handleImportSuccess" />
  </div>
</template>

<style lang="scss">
.bank-filter-btn {
  height: 38px !important;
  padding-top: 0 !important;
  padding-bottom: 0 !important;
}

.advanced-filter-panel {
  display: grid;
  grid-template-rows: 0fr;
  opacity: 0;
  transition:
    grid-template-rows 240ms cubic-bezier(0.22, 1, 0.36, 1),
    opacity 200ms ease;

  &.is-open {
    grid-template-rows: 1fr;
    opacity: 1;
  }

  @supports (interpolate-size: allow-keywords) {
    interpolate-size: allow-keywords;
    display: block;
    block-size: 0;
    overflow: hidden;
    transition:
      block-size 240ms cubic-bezier(0.22, 1, 0.36, 1),
      opacity 200ms ease;

    &.is-open {
      block-size: auto;
    }
  }

  @media (prefers-reduced-motion: reduce) {
    transition: none !important;
  }
}

.advanced-filter-inner {
  min-block-size: 0;
  overflow: hidden;
}

.kp-tree {
  --el-tree-node-hover-bg-color: var(--color-slate-100);
  --el-tree-text-color: var(--color-slate-700);
  --el-tree-expand-icon-color: var(--color-slate-400);
  background-color: transparent;

  .el-tree-node__content {
    height: 32px;
    border-radius: 0.5rem;
    padding-right: 0.5rem;
    margin-bottom: 1px;
  }

  .el-tree-node.is-current > .el-tree-node__content {
    background-color: var(--color-brand-50);
    color: var(--color-brand-700);
    font-weight: 500;
  }
}
.qf-checkbox-hit {
  min-inline-size: 24px;
  min-block-size: 24px;

  @media (pointer: coarse) {
    min-inline-size: 44px;
    min-block-size: 44px;
    margin: -0.875rem;
  }
}

.qf-checkbox {
  --checkbox-size: 1rem;
  --checkbox-icon-size: 0.6875rem;
  --icon-check: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='black' stroke-width='3.5' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpolyline points='20 6 9 17 4 12'/%3E%3C/svg%3E");
  --icon-dash: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='black' stroke-width='4' stroke-linecap='round' stroke-linejoin='round'%3E%3Cline x1='5' y1='12' x2='19' y2='12'/%3E%3C/svg%3E");

  appearance: none;
  display: inline-grid;
  place-content: center;
  inline-size: var(--checkbox-size);
  aspect-ratio: 1;
  margin: 0;
  border: 1.5px solid var(--color-slate-300);
  border-radius: 0.25rem;
  background-color: #fff;
  cursor: pointer;
  flex-shrink: 0;
  transition:
    border-color 150ms ease,
    background-color 150ms ease;

  &:hover:not(:disabled) {
    border-color: var(--color-brand-400);
  }

  &::before {
    content: '';
    inline-size: var(--checkbox-icon-size);
    aspect-ratio: 1;
    background-color: #fff;
    mask: var(--checkbox-icon) no-repeat center / contain;
    scale: 0;

    @media (prefers-reduced-motion: no-preference) {
      transition: scale 150ms ease;
    }

    @media (forced-colors: active) {
      background-color: CanvasText;
    }
  }

  &:checked {
    border-color: var(--color-brand-600);
    background-color: var(--color-brand-600);
    --checkbox-icon: var(--icon-check);
  }

  &:indeterminate {
    border-color: var(--color-brand-600);
    background-color: var(--color-brand-600);
    --checkbox-icon: var(--icon-dash);
  }

  &:is(:checked, :indeterminate)::before {
    scale: 1;
  }

  &:focus-visible {
    outline: 2px solid var(--color-brand-600);
    outline-offset: 2px;
  }

  &:disabled {
    cursor: not-allowed;
    opacity: 0.5;
  }
}

.bank-card {
  position: relative;
  isolation: isolate;
  content-visibility: auto;
  contain-intrinsic-size: auto 200px;

  .bank-card-trigger {
    &:focus-visible {
      outline: none;
    }

    &::after {
      content: '';
      position: absolute;
      inset: 0;
      z-index: 1;
    }
  }

  &:has(.bank-card-trigger:focus-visible) {
    outline: 2px solid var(--color-brand-600);
    outline-offset: 2px;
  }

  &:has(.bank-card-checkbox:checked) {
    border-color: var(--color-brand-500) !important;
    box-shadow: 0 0 0 2px var(--color-brand-500);
  }

  :is(button:not(.bank-card-trigger), a, input, label) {
    position: relative;
    z-index: 2;
  }
}

.order-select {
  --el-input-icon-color: var(--color-gray-900);
  --el-input-text-color: var(--color-gray-900);
  --el-text-color-placeholder: var(--color-gray-900);
  width: auto;

  .el-select__wrapper {
    box-shadow: none;
    color: var(--color-gray-900);
    min-width: 38px;
    justify-content: center;
    &:hover {
      background-color: var(--color-slate-200);
      box-shadow: none;
    }
    &.is-focused {
      color: var(--color-gray-900) !important;
      box-shadow: none;
    }
    .el-select__selection,
    .el-select__suffix {
      display: none;
    }
  }

  @media (min-width: 640px) {
    .el-select__wrapper {
      min-width: 5.4rem;
      .el-select__selection,
      .el-select__suffix {
        display: flex;
      }
    }
  }
}
</style>
