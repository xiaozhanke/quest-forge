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
  ChevronDown,
  ChevronUp,
  Award,
  Send,
  ShieldCheck,
  Sparkles,
  UploadCloud,
} from 'lucide-vue-next'
import {
  deleteQuestionV2,
  getKnowledgePointTree,
  queryQuestionsV2,
  updateQuestionStatusV2,
} from '@/api/question-bank'
import type { KnowledgePointNode, QuestionBankItem, QuestionQuery } from '@/types/question'
import type { PageParams } from '@/types/api'
import PageEmptyState from '@/components/common/PageEmptyState.vue'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import PaperUpload from '@/views/paper/PaperUpload.vue'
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

// 批量选择状态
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
      queryForm.status ||
      queryForm.knowledgePointId ||
      queryForm.sourceYear ||
      queryForm.sourceRegion?.trim(),
  )
})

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
    questionType: queryForm.questionType || undefined,
    difficultyLevel: queryForm.difficultyLevel || undefined,
    cognitiveLevel: queryForm.cognitiveLevel || undefined,
    thinkingLevel: queryForm.thinkingLevel || undefined,
    contextType: queryForm.contextType || undefined,
    status: queryForm.status || undefined,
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
  await Promise.all([loadKnowledgePoints(queryForm.subject), handleSearch()])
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
 * 打开母题详情弹窗
 */
const openQuestionDetail = (q: QuestionBankItem) => {
  detailQuestion.value = q
  detailVisible.value = true
}

/**
 * 三审三校状态流转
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

const handleDetailStatusChange = async (payload: { kind: 'question' | 'group'; id: string; status: string }) => {
  if (payload.kind === 'question' && detailQuestion.value) {
    await handleQuestionStatusChange(detailQuestion.value, payload.status)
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

// 监听滚动加载更多
useInfiniteScroll(
  window,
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
  <div class="animate-slide-up mx-auto flex w-full flex-1 flex-col gap-3 pt-6 pb-4">
    <!-- 多维筛选栏 -->
    <search aria-label="题库多维筛选">
      <el-form
        ref="queryFormRef"
        :model="queryForm"
        class="flex flex-col gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-2xs"
        @submit.prevent
      >
        <div class="flex flex-wrap items-center gap-3">
          <div class="order-1 min-w-[160px] flex-1 transition-all duration-300 ease-in-out lg:w-64 lg:flex-none">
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
                  <search-icon :size="18" class="text-slate-500" aria-hidden="true" />
                </template>
              </el-input>
            </el-form-item>
          </div>

          <div class="order-2 flex flex-none gap-3 lg:order-3">
            <el-button plain class="px-3! sm:px-4!" @click="handleReset">
              <div class="flex items-center gap-1">
                <rotate-ccw :size="16" aria-hidden="true" />
                <span class="hidden sm:inline">重置</span>
              </div>
            </el-button>
            <el-button type="primary" class="px-3! sm:px-4!" @click="handleSearch">
              <div class="flex items-center gap-1">
                <search-icon :size="16" aria-hidden="true" />
                <span class="hidden sm:inline">查询</span>
              </div>
            </el-button>
          </div>

          <div
            class="order-3 flex w-full flex-wrap items-center gap-3 border-t border-slate-100 pt-2 lg:order-2 lg:w-auto lg:flex-1 lg:border-t-0 lg:pt-0"
          >
            <div class="mx-1 hidden h-6 w-px bg-slate-200 lg:block"></div>

            <div class="mr-1 hidden shrink-0 items-center gap-2 text-sm whitespace-nowrap text-slate-500 lg:flex">
              <filter-icon :size="14" aria-hidden="true" />
              <span>筛选:</span>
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

            <el-form-item prop="contextType" class="mb-0! w-36">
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
          </div>
        </div>

        <!-- 第二行扩展细目表属性筛选 -->
        <div class="flex flex-wrap items-center gap-3 border-t border-slate-100 pt-3">
          <div class="mr-1 flex shrink-0 items-center gap-2 text-sm whitespace-nowrap text-slate-500">
            <filter-icon :size="14" aria-hidden="true" />
            <span>细目维度:</span>
          </div>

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

          <el-form-item prop="questionType" class="mb-0! w-32">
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

          <el-form-item prop="difficultyLevel" class="mb-0! w-32">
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
        </div>
      </el-form>
    </search>

    <!-- 操作栏 -->
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div class="flex items-center gap-2">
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

        <div class="flex items-center gap-2 text-sm font-medium">
          <span v-if="selectedQuestionIds.size > 0" class="text-brand-600">
            已选择 <span class="font-mono font-bold tabular-nums">{{ selectedQuestionIds.size }}</span> 项
          </span>
          <span v-else class="text-slate-500">
            共 <span class="text-brand-600 font-mono font-bold tabular-nums">{{ total }}</span> 道试题
          </span>
        </div>

        <el-button
          v-if="selectedQuestionIds.size > 0"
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

      <div class="flex items-center gap-3">
        <span
          v-if="paperStore.count > 0"
          class="rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs text-slate-600 shadow-2xs"
        >
          试题篮已选 <span class="text-brand-600 font-mono font-bold tabular-nums">{{ paperStore.count }}</span> 项
          <span v-if="paperStore.totalScore > 0" class="tabular-nums">（约 {{ paperStore.totalScore }} 分）</span>
        </span>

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

    <!-- 试题列表视图 -->
    <div v-if="questions.length > 0" class="grid grid-cols-1 gap-5 lg:grid-cols-2">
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

    <!-- 详情弹窗 -->
    <question-detail-dialog
      v-model="detailVisible"
      :question="detailQuestion"
      @status-change="handleDetailStatusChange"
    />

    <!-- 原地导入试卷弹窗 -->
    <paper-upload v-model="uploadVisible" @success="handleImportSuccess" />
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
