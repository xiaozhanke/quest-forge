<script setup lang="ts">
import {
  Search,
  Plus,
  Filter as FilterIcon,
  Trash2,
  Loader2,
  Pencil,
  RotateCcw,
  Check,
  ArrowUpDown,
  ShoppingBag,
  CheckCircle2,
} from 'lucide-vue-next'
import { getQuestionPage, deleteQuestion, deleteQuestions } from '@/api/question'
import type { Question, QuestionQuery } from '@/types/question'
import type { PageParams } from '@/types/api'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import QuestionDetailModal from '@/components/QuestionDetailModal.vue'
import { useInfiniteScroll } from '@vueuse/core'
import { Grade, Subject } from '@/enums/modules/common'
import { getRegionTree } from '@/api/system'
import type { RegionOption } from '@/types/region'
import { QuestionType, DifficultyLevel, CognitiveLevel, ThinkingLevel } from '@/enums/modules/question'
import type { FormInstance, CascaderInstance } from 'element-plus'
import { usePaperStore } from '@/stores/paper'

defineOptions({
  name: 'QuestionManagement',
})

const paperStore = usePaperStore()

// --- 状态定义 ---
const loading = ref(false)
const questions = ref<Question[]>([])
const total = ref(0)
const hasMore = ref(true)
const pageParams = reactive<PageParams>({
  page: 0,
  size: 20,
  sort: 'createTime,desc',
})

// 选择状态
const selectedQuestionIds = ref<Set<string>>(new Set())
const isAllSelected = computed(() => {
  return questions.value.length > 0 && selectedQuestionIds.value.size === questions.value.length
})

// 模态框状态
const showDetailModal = ref(false)
const currentQuestion = ref<Question | null>(null)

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
  paperRegion: '',
  paperYear: '',
})

// 地区级联选择器数据
const regionOptions = ref<RegionOption[]>([])
const selectedRegion = ref<number[]>([])
const regionCascaderRef = ref<CascaderInstance>()

const sortOptions = [
  { label: '最新创建', value: 'createTime,desc' },
  { label: '最早创建', value: 'createTime,asc' },
]

/**
 * 加载试题列表
 * @param reset 是否重置
 */
const loadQuestionList = async (reset = false) => {
  if (reset) {
    pageParams.page = 0
    hasMore.value = true
    questions.value = []
    selectedQuestionIds.value.clear()
  }

  if (loading.value || !hasMore.value) return

  loading.value = true
  try {
    const res = await getQuestionPage({ ...pageParams, ...queryForm })

    if (res.content && res.content.length > 0) {
      questions.value.push(...res.content)
      pageParams.page++
      total.value = res.totalElements
    }

    hasMore.value = !res.last
  } catch (error) {
    console.error(error)
    ElMessage.error('加载题库失败')
    hasMore.value = false
  } finally {
    loading.value = false
  }
}

/**
 * 搜索
 */
const handleSearch = async () => {
  await loadQuestionList(true)
}

/**
 * 重置搜索
 */
const handleReset = async () => {
  queryFormRef.value?.resetFields()
  selectedRegion.value = []
  await loadQuestionList(true)
}

/**
 * 地区选择变化
 * 将选中的地区 label 拼接为字符串，如 "上海市·黄浦区"
 */
const handleRegionChange = async () => {
  const [firstNode] = regionCascaderRef.value?.getCheckedNodes(false) ?? []
  if (firstNode) {
    // 使用中文间隔号拼接完整路径 label
    queryForm.paperRegion = firstNode.pathLabels.join('·')
  } else {
    queryForm.paperRegion = ''
  }
  await handleSearch()
}

/**
 * 全选
 */
const handleSelectAll = (val: boolean) => {
  if (val) {
    questions.value.forEach((question) => selectedQuestionIds.value.add(question.id))
  } else {
    selectedQuestionIds.value.clear()
  }
}

/**
 * 切换选中状态
 */
const toggleSelectQuestion = (id: string) => {
  const newSet = new Set(selectedQuestionIds.value)
  if (newSet.has(id)) {
    newSet.delete(id)
  } else {
    newSet.add(id)
  }
  selectedQuestionIds.value = newSet
}

/**
 * 删除试题
 */
const handleDelete = (question: Question) => {
  ElMessageBox.confirm('您确定要删除这道试题吗？', '确认删除试题', {
    type: 'warning',
    confirmButtonText: '确认删除',
    cancelButtonText: '取消',
    confirmButtonClass: 'el-button--danger',
    cancelButtonClass: 'is-text',
    beforeClose: (action, instance, done) => {
      if (action === 'confirm') {
        instance.confirmButtonLoading = true
        instance.confirmButtonText = '删除中...'
        deleteQuestion(question.id)
          .then(() => {
            ElMessage.success('删除成功')
            done()
            void loadQuestionList(true)
          })
          .catch(() => {
            ElMessage.error('删除失败')
            instance.confirmButtonLoading = false
            instance.confirmButtonText = '确认删除'
          })
      } else {
        done()
      }
    },
  }).catch(() => {})
}

/**
 * 批量删除试题
 */
const handleBatchDelete = async () => {
  if (selectedQuestionIds.value.size === 0) return
  await ElMessageBox.confirm(`您确定要删除选中的 ${selectedQuestionIds.value.size} 道试题吗？`, '确认删除试题', {
    type: 'warning',
    confirmButtonText: '确认删除',
    cancelButtonText: '取消',
    confirmButtonClass: 'el-button--danger',
    cancelButtonClass: 'is-text',
    beforeClose: (action, instance, done) => {
      if (action === 'confirm') {
        instance.confirmButtonLoading = true
        instance.confirmButtonText = '删除中...'
        deleteQuestions(Array.from(selectedQuestionIds.value))
          .then(() => {
            ElMessage.success('删除成功')
            done()
            void loadQuestionList(true)
          })
          .catch(() => {
            ElMessage.error('删除失败')
            instance.confirmButtonLoading = false
            instance.confirmButtonText = '确认删除'
          })
      } else {
        done()
      }
    },
  }).catch(() => {})
}

const openDetail = (q: Question) => {
  currentQuestion.value = q
  showDetailModal.value = true
}

// --- 样式辅助 ---
const getDifficultyColor = (level?: string) => {
  switch (level) {
    case 'EASY':
      return 'bg-green-100 text-green-800 border-green-200'
    case 'MEDIUM':
      return 'bg-yellow-100 text-yellow-800 border-yellow-200'
    case 'HARD':
      return 'bg-red-100 text-red-800 border-red-200'
    default:
      return 'bg-slate-100 text-slate-800 border-slate-200'
  }
}

const getCognitiveColor = (level?: string) => {
  // 假设后端返回的是枚举 Value (A, B, C, D)
  if (level === 'D' || level === 'ANALYZE' || level === 'C' || level === 'APPLY')
    return 'bg-brand-100 text-brand-800 border-brand-200'
  return 'bg-slate-100 text-slate-800 border-slate-200'
}

const parseOptions = (optionsJson?: string) => {
  if (!optionsJson) return []
  try {
    const opts = JSON.parse(optionsJson)
    if (Array.isArray(opts)) {
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      return opts.map((opt: any) => {
        if (typeof opt === 'string') {
          return { content: opt }
        }
        return opt
      })
    }
    return []
  } catch {
    return []
  }
}

// 监听滚动
const scrollContainer = inject<Ref<HTMLElement | null>>('SCROLL_CONTAINER')
useInfiniteScroll(
  scrollContainer,
  async () => {
    await loadQuestionList()
  },
  { distance: 50 },
)

onMounted(async () => {
  // 并行加载试题列表和地区数据
  const [, regions] = await Promise.all([loadQuestionList(true), getRegionTree()])
  regionOptions.value = regions
})
</script>

<template>
  <div class="animate-slide-up mx-auto flex max-w-full flex-col gap-3 py-6">
    <!-- 筛选栏 -->
    <el-form
      ref="queryFormRef"
      :model="queryForm"
      class="flex flex-wrap items-center gap-3 rounded-2xl border border-slate-100 bg-white p-4 shadow-sm"
      @submit.prevent
    >
      <div class="order-1 min-w-[140px] flex-1 transition-all duration-300 ease-in-out lg:w-56 lg:flex-none">
        <el-form-item prop="keyword">
          <el-input
            v-model="queryForm.keyword"
            placeholder="搜索知识点、题干内容..."
            class="w-full"
            clearable
            @keyup.enter="handleSearch"
            @clear="handleSearch"
            @blur="handleSearch"
          >
            <template #prefix>
              <search :size="18" class="text-slate-400" />
            </template>
          </el-input>
        </el-form-item>
      </div>

      <div class="order-2 flex flex-none gap-2 lg:order-3">
        <transition name="el-fade-in-linear">
          <el-button plain class="px-3! sm:px-4!" @click="handleReset">
            <div class="flex items-center gap-1">
              <rotate-ccw :size="16" />
              <span class="hidden sm:inline">重置</span>
            </div>
          </el-button>
        </transition>

        <el-button type="primary" class="px-3! sm:px-4!">
          <div class="flex items-center">
            <plus :size="16" />
            <span class="ml-1 hidden sm:inline">添加试题</span>
          </div>
        </el-button>
      </div>

      <div
        class="order-3 grid w-full grid-cols-2 gap-2 border-t border-slate-100 pt-2 lg:order-2 lg:flex lg:w-auto lg:flex-1 lg:flex-wrap lg:items-center lg:gap-3 lg:border-t-0 lg:border-none lg:pt-0"
      >
        <div class="mx-1 hidden h-6 w-px bg-slate-200 lg:block"></div>

        <div class="mr-1 hidden shrink-0 items-center gap-2 text-sm whitespace-nowrap text-slate-500 lg:flex">
          <filter-icon :size="14" />
          <span>筛选:</span>
        </div>

        <div
          class="col-span-2 grid grid-cols-2 gap-2 sm:grid-cols-4 lg:flex lg:w-auto lg:flex-1 lg:flex-wrap lg:items-center lg:gap-3"
        >
          <el-form-item prop="subject" class="w-full lg:w-32">
            <el-select
              v-model="queryForm.subject"
              placeholder="学科"
              :empty-values="[null, undefined]"
              :value-on-clear="null"
              @change="handleSearch"
            >
              <el-option label="所有学科" value="" />
              <el-option
                v-for="item in Subject.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
                :disabled="item.disabled"
              />
            </el-select>
          </el-form-item>

          <el-form-item prop="grade" class="w-full lg:w-32">
            <el-select
              v-model="queryForm.grade"
              placeholder="年级"
              :empty-values="[null, undefined]"
              :value-on-clear="null"
              @change="handleSearch"
            >
              <el-option label="所有年级" value="" />
              <el-option
                v-for="item in Grade.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
                :disabled="item.disabled"
              />
            </el-select>
          </el-form-item>

          <el-form-item prop="questionType" class="w-full lg:w-32">
            <el-select
              v-model="queryForm.questionType"
              placeholder="题型"
              :empty-values="[null, undefined]"
              :value-on-clear="null"
              @change="handleSearch"
            >
              <el-option label="所有题型" value="" />
              <el-option
                v-for="item in QuestionType.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
                :disabled="item.disabled"
              />
            </el-select>
          </el-form-item>

          <el-form-item prop="difficultyLevel" class="w-full lg:w-32">
            <el-select
              v-model="queryForm.difficultyLevel"
              placeholder="难度"
              :empty-values="[null, undefined]"
              :value-on-clear="null"
              @change="handleSearch"
            >
              <el-option label="所有难度" value="" />
              <el-option
                v-for="item in DifficultyLevel.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
                :disabled="item.disabled"
              />
            </el-select>
          </el-form-item>

          <el-form-item prop="cognitiveLevel" class="w-full lg:w-32">
            <el-select
              v-model="queryForm.cognitiveLevel"
              placeholder="认知水平"
              :empty-values="[null, undefined]"
              :value-on-clear="null"
              @change="handleSearch"
            >
              <el-option label="所有认知水平" value="" />
              <el-option
                v-for="item in CognitiveLevel.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
                :disabled="item.disabled"
              />
            </el-select>
          </el-form-item>

          <el-form-item prop="thinkingLevel" class="w-full lg:w-32">
            <el-select
              v-model="queryForm.thinkingLevel"
              placeholder="思维层级"
              :empty-values="[null, undefined]"
              :value-on-clear="null"
              @change="handleSearch"
            >
              <el-option label="所有思维层级" value="" />
              <el-option
                v-for="item in ThinkingLevel.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
                :disabled="item.disabled"
              />
            </el-select>
          </el-form-item>

          <el-form-item prop="paperYear" class="w-full lg:w-32">
            <el-date-picker
              v-model="queryForm.paperYear"
              type="year"
              placeholder="年份"
              class="w-full!"
              value-format="YYYY"
              format="YYYY年"
              placement="bottom-start"
              :disabled-date="(time: Date) => time.getTime() > Date.now()"
              @change="handleSearch"
            />
          </el-form-item>

          <el-form-item prop="paperRegion" class="w-full lg:w-32">
            <el-cascader
              ref="regionCascaderRef"
              v-model="selectedRegion"
              placeholder="地区"
              separator="·"
              clearable
              class="w-full"
              :options="regionOptions"
              :props="{ expandTrigger: 'hover' }"
              @change="handleRegionChange"
            />
          </el-form-item>
        </div>
      </div>
    </el-form>

    <!-- 操作栏 -->
    <div class="flex items-center justify-between transition-all duration-300 ease-in-out">
      <div class="flex items-center gap-2">
        <button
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
            <check v-if="isAllSelected" :size="14" :stroke-width="3" />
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
            已选择 <span class="font-mono font-bold">{{ selectedQuestionIds.size }}</span> 项
          </span>
          <span v-else class="text-slate-500">
            共 <span class="text-brand-600 font-mono font-bold">{{ total }}</span> 道试题
          </span>
        </div>

        <template v-if="selectedQuestionIds.size > 0">
          <el-button type="danger" size="small" plain class="ml-2" @click="handleBatchDelete">
            <div class="flex items-center gap-1">
              <trash2 :size="14" />
              <span>
                <span class="hidden sm:inline">删除 </span>
                <span>({{ selectedQuestionIds.size }})</span>
              </span>
            </div>
          </el-button>
        </template>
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

    <div v-if="questions.length > 0" class="grid grid-cols-1 gap-6 lg:grid-cols-2">
      <el-card
        v-for="(question, index) in questions"
        :key="question.id"
        shadow="hover"
        class="group hover:border-brand-200! cursor-pointer"
        :class="selectedQuestionIds.has(question.id) ? 'border-brand-500! ring-brand-500! ring-2!' : ''"
        body-class="p-4! flex flex-col h-full"
        @click="openDetail(question)"
      >
        <!-- 选择复选框 -->
        <div class="absolute top-4 left-4 z-30">
          <button
            class="flex h-5 w-5 cursor-pointer items-center justify-center rounded border transition-colors"
            :class="
              selectedQuestionIds.has(question.id)
                ? 'border-brand-500 bg-brand-500 text-white'
                : 'hover:border-brand-300 border-slate-300 bg-white/80 text-transparent backdrop-blur'
            "
            @click.stop="toggleSelectQuestion(question.id)"
          >
            <check :size="14" :stroke-width="3" />
          </button>
        </div>

        <!-- 操作按钮 -->
        <div class="absolute top-3 right-3 z-30 flex gap-1 opacity-0 transition-opacity group-hover:opacity-100">
          <button
            title="编辑"
            class="hover:text-brand-600 cursor-pointer border-none bg-transparent p-1 text-slate-400 transition-colors"
            @click.stop
          >
            <pencil :size="18" />
          </button>
          <button
            title="删除"
            class="cursor-pointer border-none bg-transparent p-1 text-slate-400 transition-colors hover:text-red-500"
            @click.stop="handleDelete(question)"
          >
            <trash2 :size="18" />
          </button>
        </div>

        <!-- 头部信息 -->
        <div class="relative z-10 px-0 pt-0 pl-7">
          <div class="flex items-start justify-between">
            <div class="flex flex-wrap items-center gap-2">
              <span class="mr-1 font-mono text-sm font-bold text-slate-500 select-none">{{ index + 1 }}.</span>

              <span
                class="rounded-md border border-blue-200 bg-blue-100 px-2.5 py-0.5 text-[10px] font-bold tracking-wider text-blue-800 uppercase"
              >
                {{ $formatEnumLabel(QuestionType.Map, question.questionType) }}
              </span>

              <span
                v-if="[question.paperYear, question.paperRegion, question.paperTitle].some(Boolean)"
                class="text-xs text-slate-500"
              >
                ({{ [question.paperYear, question.paperRegion, question.paperTitle].filter(Boolean).join(' · ') }})
              </span>

              <span
                v-if="question.difficultyLevel"
                class="rounded-md border px-2.5 py-0.5 text-[10px] font-bold tracking-wider uppercase"
                :class="getDifficultyColor(question.difficultyLevel)"
              >
                {{ $formatEnumLabel(DifficultyLevel.Map, question.difficultyLevel) }}
              </span>
              <span
                v-if="question.cognitiveLevel"
                class="rounded-md border px-2.5 py-0.5 text-[10px] font-bold tracking-wider uppercase"
                :class="getCognitiveColor(question.cognitiveLevel)"
              >
                {{ $formatEnumLabel(CognitiveLevel.Map, question.cognitiveLevel) }}
              </span>
            </div>
          </div>
        </div>

        <!-- 主要内容 -->
        <div class="relative z-10 flex-1 px-0 py-2">
          <div class="text-sm leading-relaxed font-medium text-slate-800">
            <markdown-render :content="question.stem" />
          </div>

          <!-- 选项预览 -->
          <div
            v-if="
              ['SINGLE_CHOICE', 'MULTIPLE_CHOICE', 'TRUE_FALSE', 'NUMBER_SELECTION'].includes(question.questionType) &&
              question.options
            "
            class="mt-4 grid grid-cols-2 gap-x-4 gap-y-2"
          >
            <div
              v-for="(option, optionIndex) in parseOptions(question.options)"
              :key="optionIndex"
              class="flex items-start gap-2 rounded p-1 text-sm text-slate-600 transition-colors"
            >
              <div class="block w-full pl-[2em] -indent-[2em] leading-relaxed wrap-break-word">
                <markdown-render :content="option.content" />
              </div>
            </div>
          </div>
        </div>

        <!-- 底部标签与操作 -->
        <div class="relative z-10 flex items-center justify-between border-t border-slate-50 pt-2">
          <div class="flex max-w-[60%] flex-wrap gap-1.5">
            <span
              v-if="question.subject"
              class="rounded border border-slate-200 bg-slate-100 px-1.5 py-0.5 text-xs text-slate-500"
            >
              {{ $formatEnumLabel(Subject.Map, question.subject) }}
            </span>
            <span
              v-if="question.thinkingLevel"
              class="rounded border border-slate-200 bg-slate-100 px-1.5 py-0.5 text-xs text-slate-500"
            >
              {{ question.thinkingLevel }}
            </span>
          </div>

          <el-button
            size="small"
            :type="paperStore.hasQuestion(question.id) ? 'success' : 'primary'"
            :plain="!paperStore.hasQuestion(question.id)"
            @click.stop="paperStore.toggleQuestion(question)"
          >
            <transition mode="out-in" enter-active-class="animate-switch-in" leave-active-class="animate-switch-out">
              <div v-if="paperStore.hasQuestion(question.id)" class="flex items-center">
                <check-circle2 :size="14" />
                <span class="ml-1 hidden sm:inline">已加入</span>
              </div>
              <div v-else class="flex items-center">
                <shopping-bag :size="14" />
                <span class="ml-1 hidden sm:inline">加入试题篮</span>
              </div>
            </transition>
          </el-button>
        </div>
      </el-card>
    </div>

    <!-- 加载中 / 结束状态 -->
    <div
      v-if="loading && questions.length > 0"
      class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-400"
    >
      <loader2 :size="24" class="animate-spin" />
      <span>正在加载更多...</span>
    </div>
    <div
      v-if="!hasMore && questions.length > 0"
      class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-400"
    >
      没有更多数据了
    </div>

    <!-- 空状态 -->
    <div
      v-if="!loading && questions.length === 0"
      class="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 bg-white py-24 text-slate-400"
    >
      <div class="mb-4 rounded-full bg-slate-50 p-4">
        <search :size="32" class="opacity-40" />
      </div>
      <p class="text-lg font-medium text-slate-600">未找到匹配数据</p>
      <p class="mt-1 text-sm">请尝试调整搜索关键字或筛选条件</p>
    </div>

    <QuestionDetailModal v-model="showDetailModal" :question="currentQuestion" />
  </div>
</template>

<style lang="scss">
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
