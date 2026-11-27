<script setup lang="ts">
import {
  Search as SearchIcon,
  Filter as FilterIcon,
  Trash2,
  Loader2,
  RotateCcw,
  Check,
  ArrowUpDown,
  ShoppingBag,
  CheckCircle2,
  Layers,
  BookOpen,
  ChevronDown,
  ChevronUp,
  Award,
  Send,
  ShieldCheck,
  Sparkles,
} from 'lucide-vue-next'
import {
  deleteQuestionGroup,
  deleteQuestionV2,
  getKnowledgePointTree,
  queryQuestionGroups,
  queryQuestionsV2,
  updateQuestionGroupStatus,
  updateQuestionStatusV2,
} from '@/api/question-bank'
import type { KnowledgePointNode, QuestionBankItem, QuestionGroup, QuestionQuery } from '@/types/question'
import type { PageParams } from '@/types/api'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import QuestionDetailDialog from './QuestionDetailDialog.vue'
import { useInfiniteScroll } from '@vueuse/core'
import { Grade, ReviewStatus, Subject } from '@/enums/modules/common'
import {
  CognitiveLevel,
  ContextType,
  DifficultyLevel,
  QuestionType,
  ThinkingLevel,
} from '@/enums/modules/question'
import { PaperType } from '@/enums/modules/paper'
import type { FormInstance } from 'element-plus'
import { usePaperStore } from '@/stores/paper'
import {
  formatCognitiveLabel,
  getCognitiveBadgeClass,
  getDifficultyBadgeClass,
  parseCoreCompetencies,
  parseQuestionOptions,
} from '@/utils/question'

defineOptions({
  name: 'QuestionManagement',
})

type ViewMode = 'questions' | 'groups'

const paperStore = usePaperStore()

// --- 视图模式与列表状态 ---
const viewMode = ref<ViewMode>('questions')
const loading = ref(false)
const questions = ref<QuestionBankItem[]>([])
const groups = ref<QuestionGroup[]>([])
const total = ref(0)
const hasMore = ref(true)
const pageParams = reactive<PageParams>({
  page: 0,
  size: 20,
  sort: 'createTime,desc',
})

// 折叠展开状态（记录展开了共享材料或子题的卡片 ID）
const expandedMaterialIds = ref<Set<string>>(new Set())
const expandedGroupIds = ref<Set<string>>(new Set())

// 详情弹窗
const detailVisible = ref(false)
const detailQuestion = ref<QuestionBankItem | null>(null)
const detailGroup = ref<QuestionGroup | null>(null)

// 批量选择状态（母题视图）
const selectedQuestionIds = ref<Set<string>>(new Set())
const isAllSelected = computed(() => {
  return questions.value.length > 0 && selectedQuestionIds.value.size === questions.value.length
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
  status: '',
  knowledgePointId: '',
  sourceYear: '',
  sourceRegion: '',
})

// 知识点树数据（随学科切换刷新）
const knowledgeTree = ref<KnowledgePointNode[]>([])
const loadingKp = ref(false)

const sortOptions = [
  { label: '最新创建', value: 'createTime,desc' },
  { label: '最早创建', value: 'createTime,asc' },
]

const currentListLength = computed(() =>
  viewMode.value === 'questions' ? questions.value.length : groups.value.length,
)

/**
 * 加载知识点树（按所选学科筛选）
 */
const loadKnowledgePoints = async (subject?: string) => {
  loadingKp.value = true
  try {
    knowledgeTree.value = await getKnowledgePointTree(subject || undefined)
  } catch {
    knowledgeTree.value = []
  } finally {
    loadingKp.value = false
  }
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
    questionType: viewMode.value === 'questions' ? queryForm.questionType || undefined : undefined,
    difficultyLevel: viewMode.value === 'questions' ? queryForm.difficultyLevel || undefined : undefined,
    cognitiveLevel: viewMode.value === 'questions' ? queryForm.cognitiveLevel || undefined : undefined,
    thinkingLevel: viewMode.value === 'questions' ? queryForm.thinkingLevel || undefined : undefined,
    contextType: queryForm.contextType || undefined,
    status: queryForm.status || undefined,
    knowledgePointId: queryForm.knowledgePointId || undefined,
    sourceYear: queryForm.sourceYear || undefined,
    sourceRegion: queryForm.sourceRegion?.trim() || undefined,
  }
}

/**
 * 加载题库列表（母题或情境题组）
 */
const loadBankList = async (reset = false) => {
  if (reset) {
    pageParams.page = 0
    hasMore.value = true
    questions.value = []
    groups.value = []
    selectedQuestionIds.value.clear()
  }

  if (loading.value || !hasMore.value) return

  loading.value = true
  try {
    const params = buildQueryParams()
    if (viewMode.value === 'questions') {
      const res = await queryQuestionsV2(params)
      if (res.content && res.content.length > 0) {
        questions.value.push(...res.content)
        pageParams.page++
      }
      total.value = res.totalElements ?? questions.value.length
      hasMore.value = !res.last
    } else {
      const res = await queryQuestionGroups(params)
      if (res.content && res.content.length > 0) {
        groups.value.push(...res.content)
        pageParams.page++
      }
      total.value = res.totalElements ?? groups.value.length
      hasMore.value = !res.last
    }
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
  await Promise.all([loadKnowledgePoints(queryForm.subject), handleSearch()])
}

const handleViewModeChange = async (mode: ViewMode) => {
  if (viewMode.value === mode) return
  viewMode.value = mode
  await loadBankList(true)
}

const handleReset = async () => {
  queryFormRef.value?.resetFields()
  queryForm.knowledgePointId = ''
  queryForm.contextType = ''
  queryForm.status = ''
  await loadKnowledgePoints()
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

const toggleGroupSubExpand = (groupId: string) => {
  const next = new Set(expandedGroupIds.value)
  if (next.has(groupId)) {
    next.delete(groupId)
  } else {
    next.add(groupId)
  }
  expandedGroupIds.value = next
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
 * 打开母题或题组详情弹窗
 */
const openQuestionDetail = (q: QuestionBankItem) => {
  detailGroup.value = null
  detailQuestion.value = q
  detailVisible.value = true
}

const openGroupDetail = (g: QuestionGroup) => {
  detailQuestion.value = null
  detailGroup.value = g
  detailVisible.value = true
}

/**
 * 三审三校状态流转（母题）
 */
const handleQuestionStatusChange = async (question: QuestionBankItem, targetStatus: string) => {
  try {
    const updated = await updateQuestionStatusV2(question.id, targetStatus)
    const idx = questions.value.findIndex((item) => item.id === question.id)
    if (idx > -1) {
      questions.value[idx] = updated
    }
    if (detailQuestion.value?.id === question.id) {
      detailQuestion.value = updated
    }
    ElMessage.success(`状态已流转为「${ReviewStatus.Map[targetStatus]?.label || targetStatus}」`)
  } catch (error) {
    console.error('更新母题状态失败:', error)
  }
}

/**
 * 三审三校状态流转（情境题组）
 */
const handleGroupStatusChange = async (group: QuestionGroup, targetStatus: string) => {
  try {
    const updated = await updateQuestionGroupStatus(group.id, targetStatus)
    const idx = groups.value.findIndex((item) => item.id === group.id)
    if (idx > -1) {
      groups.value[idx] = updated
    }
    if (detailGroup.value?.id === group.id) {
      detailGroup.value = updated
    }
    ElMessage.success(`情境题组状态已流转为「${ReviewStatus.Map[targetStatus]?.label || targetStatus}」`)
  } catch (error) {
    console.error('更新情境题组状态失败:', error)
  }
}

const handleDetailStatusChange = async (payload: { kind: 'question' | 'group'; id: string; status: string }) => {
  if (payload.kind === 'question' && detailQuestion.value) {
    await handleQuestionStatusChange(detailQuestion.value, payload.status)
  } else if (payload.kind === 'group' && detailGroup.value) {
    await handleGroupStatusChange(detailGroup.value, payload.status)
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

/**
 * 删除情境题组
 */
const handleDeleteGroup = (group: QuestionGroup) => {
  ElMessageBox.confirm(`确定要删除情境题组「${group.title}」及其全部子题吗？`, '确认删除情境题组', {
    type: 'warning',
    confirmButtonText: '确认删除',
    cancelButtonText: '取消',
    confirmButtonClass: 'el-button--danger',
    cancelButtonClass: 'is-text',
  })
    .then(async () => {
      await deleteQuestionGroup(group.id)
      ElMessage.success('已删除情境题组')
      await loadBankList(true)
    })
    .catch(() => {})
}

const getStatusTagType = (status?: string | null) => {
  const color = status ? ReviewStatus.Map[status]?.color : undefined
  if (color === 'info' || color === 'warning' || color === 'success' || color === 'primary') {
    return color
  }
  return 'info'
}

const getContextTagType = (contextType?: string | null) => {
  const color = contextType ? ContextType.Map[contextType]?.color : undefined
  if (color === 'info' || color === 'success' || color === 'warning' || color === 'primary') {
    return color
  }
  return 'info'
}

// 汇总情境题组下所有子题去重的核心素养与知识点
const collectGroupCompetencies = (group: QuestionGroup): string[] => {
  const set = new Set<string>()
  for (const sub of group.subQuestions || []) {
    for (const comp of parseCoreCompetencies(sub.coreCompetencies)) {
      set.add(comp)
    }
  }
  return Array.from(set)
}

const collectGroupKnowledgePoints = (group: QuestionGroup): string[] => {
  const set = new Set<string>()
  for (const sub of group.subQuestions || []) {
    for (const kp of sub.knowledgePointNames || []) {
      set.add(kp)
    }
  }
  return Array.from(set)
}

// 监听滚动加载更多
const scrollContainer = inject<Ref<HTMLElement | null>>('SCROLL_CONTAINER')
useInfiniteScroll(
  scrollContainer,
  async () => {
    await loadBankList()
  },
  { distance: 50 },
)

onMounted(async () => {
  await Promise.all([loadBankList(true), loadKnowledgePoints()])
})
</script>

<template>
  <div class="animate-slide-up mx-auto flex max-w-full flex-col gap-4 py-6">
    <!-- 顶部视图切换与概况 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="flex items-center gap-3">
        <div class="inline-flex rounded-xl border border-slate-200 bg-white p-1 shadow-2xs">
          <button
            type="button"
            :aria-pressed="viewMode === 'questions'"
            class="flex cursor-pointer items-center gap-1.5 rounded-lg border-none px-4 py-2 text-sm font-medium transition-colors"
            :class="
              viewMode === 'questions'
                ? 'bg-brand-600 text-white shadow-sm'
                : 'bg-transparent text-slate-600 hover:bg-slate-50'
            "
            @click="handleViewModeChange('questions')"
          >
            <book-open :size="15" aria-hidden="true" />
            <span>全部母题</span>
          </button>
          <button
            type="button"
            :aria-pressed="viewMode === 'groups'"
            class="flex cursor-pointer items-center gap-1.5 rounded-lg border-none px-4 py-2 text-sm font-medium transition-colors"
            :class="
              viewMode === 'groups'
                ? 'bg-brand-600 text-white shadow-sm'
                : 'bg-transparent text-slate-600 hover:bg-slate-50'
            "
            @click="handleViewModeChange('groups')"
          >
            <layers :size="15" aria-hidden="true" />
            <span>情境题组</span>
          </button>
        </div>

        <span class="hidden text-xs text-slate-500 sm:inline">
          {{
            viewMode === 'questions'
              ? '展示独立母题与题组子问，支持多维细目表筛选与三审三校'
              : '以上海真实情境综合大题为单元展示，支持整组预览与加入试题篮'
          }}
        </span>
      </div>

      <div class="flex items-center gap-2 text-xs text-slate-500">
        <span class="rounded-lg border border-slate-200 bg-white px-3 py-1.5">
          试题篮已选 <span class="text-brand-600 font-mono font-bold tabular-nums">{{ paperStore.count }}</span> 项
          <span v-if="paperStore.totalScore > 0" class="tabular-nums">（约 {{ paperStore.totalScore }} 分）</span>
        </span>
      </div>
    </div>

    <!-- 多维筛选栏 -->
    <search aria-label="题库多维筛选">
      <el-form
        ref="queryFormRef"
        :model="queryForm"
        class="flex flex-col gap-3 rounded-2xl border border-slate-100 bg-white p-4 shadow-sm"
        @submit.prevent
      >
        <div class="flex flex-wrap items-center gap-3">
          <div class="min-w-[220px] flex-1">
            <el-form-item prop="keyword" class="mb-0!">
              <el-input
                v-model="queryForm.keyword"
                placeholder="搜索题干、解析或情境背景材料关键词..."
                clearable
                @keydown.enter="handleSearchKeydown"
                @clear="handleSearch"
              >
                <template #prefix>
                  <search-icon :size="17" class="text-slate-500" aria-hidden="true" />
                </template>
              </el-input>
            </el-form-item>
          </div>

        <el-form-item prop="subject" class="mb-0! w-32">
          <el-select
            v-model="queryForm.subject"
            placeholder="学科"
            clearable
            :empty-values="[null, undefined]"
            :value-on-clear="''"
            @change="handleSubjectChange"
          >
            <el-option label="全部学科" value="" />
            <el-option v-for="item in Subject.Options" :key="item.uid" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>

        <el-form-item prop="knowledgePointId" class="mb-0! w-52">
          <el-tree-select
            v-model="queryForm.knowledgePointId"
            :data="knowledgeTree"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            :loading="loadingKp"
            placeholder="按知识点树过滤"
            check-strictly
            clearable
            filterable
            @change="handleSearch"
          />
        </el-form-item>

        <el-form-item prop="status" class="mb-0! w-32">
          <el-select
            v-model="queryForm.status"
            placeholder="审核状态"
            clearable
            :empty-values="[null, undefined]"
            :value-on-clear="''"
            @change="handleSearch"
          >
            <el-option label="全部状态" value="" />
            <el-option v-for="item in ReviewStatus.Options" :key="item.uid" :label="item.label" :value="item.value" />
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
            <el-option v-for="item in ContextType.Options" :key="item.uid" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>

        <el-button type="primary" @click="handleSearch">查询</el-button>
        <el-button plain @click="handleReset">
          <div class="flex items-center gap-1">
            <rotate-ccw :size="15" />
            <span>重置</span>
          </div>
        </el-button>
      </div>

      <!-- 第二行扩展细目表属性筛选 -->
      <div class="flex flex-wrap items-center gap-2.5 border-t border-slate-100 pt-2.5">
        <div class="flex items-center gap-1.5 text-xs text-slate-500">
          <filter-icon :size="13" />
          <span>细目维度:</span>
        </div>

        <el-form-item prop="grade" class="mb-0! w-28">
          <el-select
            v-model="queryForm.grade"
            size="small"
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

        <template v-if="viewMode === 'questions'">
          <el-form-item prop="questionType" class="mb-0! w-32">
            <el-select
              v-model="queryForm.questionType"
              size="small"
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
              size="small"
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
              size="small"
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

          <el-form-item prop="thinkingLevel" class="mb-0! w-44">
            <el-select
              v-model="queryForm.thinkingLevel"
              size="small"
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
        </template>

        <el-form-item prop="sourceYear" class="mb-0! w-28">
          <el-date-picker
            v-model="queryForm.sourceYear"
            size="small"
            type="year"
            placeholder="来源年份"
            class="w-full!"
            value-format="YYYY"
            format="YYYY年"
            :disabled-date="(time: Date) => time.getTime() > Date.now()"
            @change="handleSearch"
          />
        </el-form-item>
      </div>
      </el-form>
    </search>

    <!-- 操作栏 -->
    <div class="flex items-center justify-between">
      <div class="flex items-center gap-2">
        <template v-if="viewMode === 'questions'">
          <button
            type="button"
            :aria-pressed="isAllSelected"
            class="group flex cursor-pointer items-center gap-2 rounded-lg border-none bg-transparent p-1.5 transition-colors hover:bg-black/5 active:scale-95"
            @click="handleSelectAll(!(isAllSelected || selectedQuestionIds.size > 0))"
          >
            <div
              class="relative flex h-5 w-5 items-center justify-center rounded transition-colors"
              :class="
                isAllSelected || (selectedQuestionIds.size > 0 && selectedQuestionIds.size < questions.length)
                  ? 'bg-brand-600 text-white'
                  : 'group-hover:border-brand-400 border-2 border-slate-300 bg-white'
              "
            >
              <check v-if="isAllSelected" :size="14" :stroke-width="3" aria-hidden="true" />
              <div
                v-else-if="selectedQuestionIds.size > 0 && selectedQuestionIds.size < questions.length"
                class="h-0.5 w-3 bg-white"
              ></div>
            </div>
            <span
              class="text-sm font-medium transition-colors"
              :class="selectedQuestionIds.size > 0 ? 'text-brand-600' : 'text-slate-600 group-hover:text-slate-900'"
            >
              全选
            </span>
          </button>

          <div class="h-4 w-px bg-slate-200"></div>
        </template>

        <div class="flex items-center gap-2 text-sm font-medium">
          <span v-if="viewMode === 'questions' && selectedQuestionIds.size > 0" class="text-brand-600">
            已选择 <span class="font-mono font-bold tabular-nums">{{ selectedQuestionIds.size }}</span> 项
          </span>
          <span v-else class="text-slate-500">
            共 <span class="text-brand-600 font-mono font-bold tabular-nums">{{ total }}</span>
            {{ viewMode === 'questions' ? '道母题' : '个情境题组' }}
          </span>
        </div>

        <el-button
          v-if="viewMode === 'questions' && selectedQuestionIds.size > 0"
          type="danger"
          size="small"
          plain
          class="ml-2"
          @click="handleBatchDelete"
        >
          <div class="flex items-center gap-1">
            <trash2 :size="14" />
            <span>删除 ({{ selectedQuestionIds.size }})</span>
          </div>
        </el-button>
      </div>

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

    <!-- 母题列表视图 -->
    <div v-if="viewMode === 'questions' && questions.length > 0" class="grid grid-cols-1 gap-5 lg:grid-cols-2">
      <el-card
        v-for="(question, questionIndex) in questions"
        :key="question.id"
        shadow="hover"
        class="bank-card group hover:border-brand-200! cursor-pointer"
        :class="selectedQuestionIds.has(question.id) ? 'border-brand-500! ring-brand-500! ring-2!' : ''"
        body-class="p-4! flex flex-col h-full"
        @click="openQuestionDetail(question)"
      >
        <!-- 卡片头部 -->
        <div class="flex items-start justify-between gap-2">
          <div class="flex items-start gap-2">
            <button
              type="button"
              :aria-label="selectedQuestionIds.has(question.id) ? `取消选择第 ${questionIndex + 1} 题` : `选择第 ${questionIndex + 1} 题`"
              :aria-pressed="selectedQuestionIds.has(question.id)"
              class="mt-0.5 flex h-6 w-6 shrink-0 cursor-pointer items-center justify-center rounded border transition-colors"
              :class="
                selectedQuestionIds.has(question.id)
                  ? 'border-brand-500 bg-brand-500 text-white'
                  : 'hover:border-brand-300 border-slate-300 bg-white/80 text-transparent'
              "
              @click.stop="toggleSelectQuestion(question.id)"
            >
              <check :size="14" :stroke-width="3" aria-hidden="true" />
            </button>

            <div class="flex flex-wrap items-center gap-1.5">
              <span class="font-mono text-sm font-bold text-slate-500 tabular-nums select-none">{{ questionIndex + 1 }}.</span>
              <el-tag size="small" round disable-transitions>
                {{ $formatEnumLabel(QuestionType.Map, question.questionType) }}
              </el-tag>
              <el-tag size="small" :type="getStatusTagType(question.status)" effect="light" disable-transitions>
                {{ $formatEnumLabel(ReviewStatus.Map, question.status) }}
              </el-tag>
              <el-tag
                v-if="question.contextType"
                size="small"
                :type="getContextTagType(question.contextType)"
                effect="plain"
                disable-transitions
              >
                {{ $formatEnumLabel(ContextType.Map, question.contextType) }}
              </el-tag>
              <span
                v-if="question.difficultyLevel"
                class="rounded-md border px-2 py-0.5 text-[10px] font-bold uppercase"
                :class="getDifficultyBadgeClass(question.difficultyLevel)"
              >
                {{ $formatEnumLabel(DifficultyLevel.Map, question.difficultyLevel) }}
              </span>
              <span
                v-if="question.cognitiveLevel"
                class="rounded-md border px-2 py-0.5 text-[10px] font-bold"
                :class="getCognitiveBadgeClass(question.cognitiveLevel)"
              >
                {{ formatCognitiveLabel(question.cognitiveLevel) }}
              </span>
              <span
                v-if="question.aiAnnotated"
                class="inline-flex items-center gap-0.5 rounded bg-indigo-50 px-1.5 py-0.5 text-[10px] font-medium text-indigo-600"
              >
                <sparkles :size="10" /> AI标注
              </span>
            </div>
          </div>

          <button
            type="button"
            title="删除母题"
            aria-label="删除母题"
            class="cursor-pointer border-none bg-transparent p-1 text-slate-500 opacity-0 transition-[color,opacity] group-focus-within:opacity-100 group-hover:opacity-100 hover:text-red-500 focus-visible:opacity-100 [@media(hover:none)]:opacity-100"
            @click.stop="handleDeleteQuestion(question)"
          >
            <trash2 :size="16" aria-hidden="true" />
          </button>
        </div>

        <!-- 所属情境折叠材料 -->
        <div
          v-if="question.groupId || question.groupTitle || question.sharedMaterial"
          class="mt-3 rounded-xl border border-slate-200 bg-slate-50/70 px-3 py-2 text-xs"
          @click.stop="toggleMaterialExpand(question.id)"
        >
          <div class="flex items-center justify-between gap-2 font-medium text-slate-700">
            <span class="flex items-center gap-1.5 truncate">
              <layers :size="13" class="text-brand-600 shrink-0" aria-hidden="true" />
              <span class="truncate">所属情境：{{ question.groupTitle || '综合大题' }}</span>
              <span v-if="question.subOrder" class="font-mono text-slate-500 tabular-nums">第({{ question.subOrder }})问</span>
            </span>
            <span class="flex shrink-0 items-center gap-0.5 text-brand-600">
              <span>{{ expandedMaterialIds.has(question.id) ? '收起材料' : '预览材料' }}</span>
              <chevron-up v-if="expandedMaterialIds.has(question.id)" :size="13" />
              <chevron-down v-else :size="13" />
            </span>
          </div>
          <div v-if="expandedMaterialIds.has(question.id) && question.sharedMaterial" class="mt-2 border-t border-slate-200 pt-2">
            <markdown-render :content="question.sharedMaterial" class="text-xs text-slate-600" />
          </div>
        </div>

        <!-- 题干与选项 -->
        <div class="flex flex-1 flex-col gap-3 py-3">
          <div v-if="question.localMaterial" class="rounded-lg border border-amber-100 bg-amber-50/60 px-3 py-2 text-xs">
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
            class="grid grid-cols-1 gap-2 sm:grid-cols-2"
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

        <!-- 标签区：学科、核心素养、知识点 -->
        <div class="mb-3 flex flex-wrap gap-1.5">
          <span
            v-if="question.subject"
            class="rounded border border-slate-200 bg-slate-100 px-1.5 py-0.5 text-xs text-slate-600"
          >
            {{ $formatEnumLabel(Subject.Map, question.subject) }}
          </span>
          <span
            v-for="comp in parseCoreCompetencies(question.coreCompetencies)"
            :key="comp"
            class="inline-flex items-center gap-1 rounded border border-emerald-200 bg-emerald-50 px-1.5 py-0.5 text-xs text-emerald-700"
          >
            <award :size="11" /> {{ comp }}
          </span>
          <span
            v-for="kp in question.knowledgePointNames || []"
            :key="kp"
            class="rounded border border-blue-100 bg-blue-50 px-1.5 py-0.5 text-xs text-blue-700"
          >
            {{ kp }}
          </span>
        </div>

        <!-- 底部三审三校流转与试题篮操作 -->
        <div class="mt-auto flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-2.5">
          <div class="flex flex-wrap items-center gap-1.5" @click.stop>
            <el-button
              v-if="question.status === 'DRAFT'"
              size="small"
              type="warning"
              plain
              @click="handleQuestionStatusChange(question, 'PENDING_REVIEW')"
            >
              <span class="flex items-center gap-1"><send :size="12" /> 提交审核</span>
            </el-button>
            <el-button
              v-if="question.status === 'DRAFT' || question.status === 'PENDING_REVIEW'"
              size="small"
              type="success"
              plain
              @click="handleQuestionStatusChange(question, 'APPROVED')"
            >
              <span class="flex items-center gap-1"><shield-check :size="12" /> 通过入库</span>
            </el-button>
            <span
              v-if="[question.sourceYear, question.sourceRegion, question.sourcePaperType].some(Boolean)"
              class="text-xs text-slate-500 tabular-nums"
            >
              {{
                [question.sourceYear, question.sourceRegion, $formatEnumLabel(PaperType.Map, question.sourcePaperType)]
                  .filter((v) => v && v !== '-')
                  .join(' · ')
              }}
            </span>
          </div>

          <el-button
            size="small"
            :type="paperStore.hasQuestion(question.id) ? 'success' : 'primary'"
            :plain="!paperStore.hasQuestion(question.id)"
            @click.stop="paperStore.toggleQuestion(question)"
          >
            <div v-if="paperStore.hasQuestion(question.id)" class="flex items-center gap-1">
              <check-circle2 :size="14" />
              <span>已入篮</span>
            </div>
            <div v-else class="flex items-center gap-1">
              <shopping-bag :size="14" />
              <span>加入试题篮</span>
            </div>
          </el-button>
        </div>
      </el-card>
    </div>

    <!-- 情境题组列表视图 -->
    <div v-if="viewMode === 'groups' && groups.length > 0" class="flex flex-col gap-5">
      <el-card
        v-for="(group, groupIndex) in groups"
        :key="group.id"
        shadow="hover"
        class="bank-card group hover:border-brand-200! cursor-pointer"
        body-class="p-5! flex flex-col gap-4"
        @click="openGroupDetail(group)"
      >
        <!-- 题组头部 -->
        <div class="flex flex-wrap items-start justify-between gap-3">
          <div class="space-y-1.5">
            <div class="flex flex-wrap items-center gap-2">
              <span class="font-mono text-sm font-bold text-slate-500 tabular-nums">#{{ groupIndex + 1 }}</span>
              <el-tag size="small" type="primary" effect="dark" disable-transitions class="tabular-nums">
                情境题组 · {{ group.subQuestions?.length || 0 }} 小题
              </el-tag>
              <h3 class="text-base font-bold text-slate-900">{{ group.title }}</h3>
              <el-tag size="small" :type="getStatusTagType(group.status)" effect="light" disable-transitions>
                {{ $formatEnumLabel(ReviewStatus.Map, group.status) }}
              </el-tag>
              <el-tag
                v-if="group.contextType"
                size="small"
                :type="getContextTagType(group.contextType)"
                effect="plain"
                disable-transitions
              >
                {{ $formatEnumLabel(ContextType.Map, group.contextType) }}
              </el-tag>
            </div>
            <div class="flex flex-wrap items-center gap-2 text-xs text-slate-500">
              <span v-if="group.subject">{{ $formatEnumLabel(Subject.Map, group.subject) }}</span>
              <span v-if="group.grade">· {{ $formatEnumLabel(Grade.Map, group.grade) }}</span>
              <span v-if="[group.sourceYear, group.sourceRegion, group.sourcePaperType].some(Boolean)" class="tabular-nums">
                · 来源：{{
                  [group.sourceYear, group.sourceRegion, $formatEnumLabel(PaperType.Map, group.sourcePaperType)]
                    .filter((v) => v && v !== '-')
                    .join(' · ')
                }}
              </span>
            </div>
          </div>

          <button
            type="button"
            title="删除情境题组"
            aria-label="删除情境题组"
            class="cursor-pointer border-none bg-transparent p-1 text-slate-500 opacity-0 transition-[color,opacity] group-focus-within:opacity-100 group-hover:opacity-100 hover:text-red-500 focus-visible:opacity-100 [@media(hover:none)]:opacity-100"
            @click.stop="handleDeleteGroup(group)"
          >
            <trash2 :size="16" aria-hidden="true" />
          </button>
        </div>

        <!-- 共享背景材料预览（可折叠） -->
        <div class="rounded-xl border border-slate-200 bg-slate-50/70 p-4" @click.stop>
          <div class="mb-2 flex items-center justify-between text-xs">
            <span class="font-semibold text-slate-600">共享情境材料</span>
            <button
              type="button"
              class="text-brand-600 flex cursor-pointer items-center gap-1 border-none bg-transparent font-medium"
              @click="toggleMaterialExpand(`g_${group.id}`)"
            >
              <span>{{ expandedMaterialIds.has(`g_${group.id}`) ? '收起全文' : '展开全文' }}</span>
              <chevron-up v-if="expandedMaterialIds.has(`g_${group.id}`)" :size="14" aria-hidden="true" />
              <chevron-down v-else :size="14" aria-hidden="true" />
            </button>
          </div>
          <div
            class="overflow-hidden transition-all"
            :class="expandedMaterialIds.has(`g_${group.id}`) ? '' : 'max-h-28'"
          >
            <markdown-render :content="group.sharedMaterial" class="text-sm text-slate-700" />
          </div>
        </div>

        <!-- 子题折叠预览 -->
        <div v-if="group.subQuestions && group.subQuestions.length > 0" class="space-y-2" @click.stop>
          <div class="flex items-center justify-between">
            <button
              type="button"
              class="text-brand-600 flex cursor-pointer items-center gap-1 border-none bg-transparent p-0 text-xs font-semibold tabular-nums"
              @click="toggleGroupSubExpand(group.id)"
            >
              <span>{{
                expandedGroupIds.has(group.id)
                  ? `收起全部 ${group.subQuestions.length} 道子题`
                  : `展开查看 ${group.subQuestions.length} 道递进子题`
              }}</span>
              <chevron-up v-if="expandedGroupIds.has(group.id)" :size="14" aria-hidden="true" />
              <chevron-down v-else :size="14" aria-hidden="true" />
            </button>
          </div>

          <div v-if="expandedGroupIds.has(group.id)" class="space-y-2.5 border-l-2 border-brand-200 pl-4">
            <div
              v-for="(sub, sIdx) in group.subQuestions"
              :key="sub.id"
              class="rounded-lg border border-slate-100 bg-white p-3 text-sm"
            >
              <div class="mb-1.5 flex flex-wrap items-center gap-1.5">
                <span class="text-brand-600 font-mono text-xs font-bold tabular-nums">（{{ sub.subOrder ?? sIdx + 1 }}）</span>
                <el-tag size="small">{{ $formatEnumLabel(QuestionType.Map, sub.questionType) }}</el-tag>
                <span v-if="sub.recommendedScore" class="text-xs text-slate-500 tabular-nums">({{ sub.recommendedScore }}分)</span>
                <span
                  v-if="sub.difficultyLevel"
                  class="rounded border px-1.5 py-0.5 text-[10px] font-bold"
                  :class="getDifficultyBadgeClass(sub.difficultyLevel)"
                >
                  {{ $formatEnumLabel(DifficultyLevel.Map, sub.difficultyLevel) }}
                </span>
                <span
                  v-if="sub.cognitiveLevel"
                  class="rounded border px-1.5 py-0.5 text-[10px] font-bold"
                  :class="getCognitiveBadgeClass(sub.cognitiveLevel)"
                >
                  {{ formatCognitiveLabel(sub.cognitiveLevel) }}
                </span>
              </div>
              <div v-if="sub.localMaterial" class="mb-2 rounded bg-amber-50/60 p-2 text-xs">
                <markdown-render :content="sub.localMaterial" />
              </div>
              <markdown-render :content="sub.stem" class="text-sm text-slate-800" />
            </div>
          </div>
        </div>

        <!-- 汇总核心素养与知识点标签 -->
        <div class="flex flex-wrap gap-1.5">
          <span
            v-for="comp in collectGroupCompetencies(group)"
            :key="comp"
            class="inline-flex items-center gap-1 rounded border border-emerald-200 bg-emerald-50 px-1.5 py-0.5 text-xs text-emerald-700"
          >
            <award :size="11" /> {{ comp }}
          </span>
          <span
            v-for="kp in collectGroupKnowledgePoints(group)"
            :key="kp"
            class="rounded border border-blue-100 bg-blue-50 px-1.5 py-0.5 text-xs text-blue-700"
          >
            {{ kp }}
          </span>
        </div>

        <!-- 底部三审三校流转与整组加入试题篮 -->
        <div class="flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-3" @click.stop>
          <div class="flex flex-wrap items-center gap-2">
            <el-button
              v-if="group.status === 'DRAFT'"
              size="small"
              type="warning"
              plain
              @click="handleGroupStatusChange(group, 'PENDING_REVIEW')"
            >
              <span class="flex items-center gap-1"><send :size="12" /> 提交审核</span>
            </el-button>
            <el-button
              v-if="group.status === 'DRAFT' || group.status === 'PENDING_REVIEW'"
              size="small"
              type="success"
              plain
              @click="handleGroupStatusChange(group, 'APPROVED')"
            >
              <span class="flex items-center gap-1"><shield-check :size="12" /> 通过入库</span>
            </el-button>
          </div>

          <el-button
            size="small"
            :type="paperStore.hasGroup(group.id) ? 'success' : 'primary'"
            :plain="!paperStore.hasGroup(group.id)"
            @click="paperStore.toggleGroup(group)"
          >
            <div v-if="paperStore.hasGroup(group.id)" class="flex items-center gap-1">
              <check-circle2 :size="14" />
              <span>整组已入篮</span>
            </div>
            <div v-else class="flex items-center gap-1">
              <shopping-bag :size="14" />
              <span>整组加入试题篮</span>
            </div>
          </el-button>
        </div>
      </el-card>
    </div>

    <!-- 加载中 / 结束状态 -->
    <div
      v-if="loading && currentListLength > 0"
      class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-500"
    >
      <loader2 :size="24" class="animate-spin" aria-hidden="true" />
      <span>正在加载更多...</span>
    </div>
    <div
      v-if="!hasMore && currentListLength > 0"
      class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-500"
    >
      没有更多数据了
    </div>

    <!-- 空状态 -->
    <div
      v-if="!loading && currentListLength === 0"
      class="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 bg-white py-24 text-slate-500"
    >
      <div class="mb-4 rounded-full bg-slate-50 p-4">
        <search-icon :size="32" class="opacity-40" aria-hidden="true" />
      </div>
      <p class="text-lg font-medium text-slate-600">未找到匹配数据</p>
      <p class="mt-1 text-sm">请尝试调整搜索关键词或多维细目表筛选条件</p>
    </div>

    <!-- 详情弹窗 -->
    <question-detail-dialog
      v-model="detailVisible"
      :question="detailQuestion"
      :group="detailGroup"
      @status-change="handleDetailStatusChange"
    />
  </div>
</template>

<style lang="scss">
.bank-card {
  content-visibility: auto;
  contain-intrinsic-size: auto 260px;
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
