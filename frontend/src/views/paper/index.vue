<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import {
  Trash2,
  Check,
  Pencil,
  FileCheck,
  Eye,
  Loader2,
  Search as SearchIcon,
  FileText,
  Download,
  RotateCcw,
  ArrowUpDown,
  UploadCloud,
  TableProperties,
  History as HistoryIcon,
  AlertTriangle,
} from 'lucide-vue-next'
import { getPaperPage, deletePaper, deletePapers } from '@/api/paper'
import { listImportJobs } from '@/api/import-job'
import { getRegionTree } from '@/api/system'
import type { Paper, PaperDeleteResult, PaperForm } from '@/types/paper'
import type { ImportJobStatus } from '@/types/import-job'
import type { PageParams } from '@/types/api'
import type { RegionOption } from '@/types/region'
import { useInfiniteScroll } from '@vueuse/core'
import PageEmptyState from '@/components/common/PageEmptyState.vue'
import PaperFormDialog from './PaperFormDialog.vue'
import PaperDetail from './PaperDetail.vue'
import { downloadFile } from '@/utils/file'
import PaperUpload from './PaperUpload.vue'
import ImportJobDrawer from './ImportJobDrawer.vue'
import { PaperSourceType, PaperType, ReviewStatus } from '@/enums/modules/paper'
import { Grade, Subject } from '@/enums/modules/common'
import type { FormInstance, CascaderInstance } from 'element-plus'

defineOptions({
  name: 'PaperManagement',
})

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const paperList = ref<Paper[]>([])
const total = ref(0)
const pageParams = reactive<PageParams>({
  page: 0,
  size: 12,
  sort: 'createTime,desc',
})
const hasMore = ref(true)
const initialLoadDone = ref(false)
const selectedPaperIds = ref<Set<string>>(new Set())

const queryFormRef = ref<FormInstance>()
const queryForm = reactive<Partial<PaperForm>>({
  title: '',
  sourceType: '',
  paperType: '',
  year: '',
  subject: '',
  grade: '',
  region: '',
})

// 地区级联选择器数据
const regionOptions = ref<RegionOption[]>([])
const selectedRegion = ref<number[]>([])
const regionCascaderRef = ref<CascaderInstance>()

const sortOptions = [
  { label: '最新创建', value: 'createTime,desc' },
  { label: '最早创建', value: 'createTime,asc' },
  { label: '标题 A-Z', value: 'title,asc' },
  { label: '标题 Z-A', value: 'title,desc' },
]

const currentPaper = ref<Paper | null>(null)
const editVisible = ref(false)
const detailVisible = ref(false)

const hasActiveFilters = computed(() => {
  return Boolean(
    queryForm.title?.trim() ||
      queryForm.sourceType ||
      queryForm.paperType ||
      queryForm.year ||
      queryForm.subject ||
      queryForm.grade ||
      queryForm.region,
  )
})

/**
 * 加载试卷列表
 * @param reset 是否重置
 */
const loadPaperList = async (reset = false) => {
  if (reset) {
    pageParams.page = 0
    hasMore.value = true
    paperList.value = []
    selectedPaperIds.value.clear()
  }

  if (loading.value || !hasMore.value) return

  loading.value = true
  try {
    const response = await getPaperPage({ ...pageParams, ...queryForm })

    if (response.content) {
      paperList.value.push(...response.content)
      pageParams.page++
      total.value = response.totalElements
    }
    hasMore.value = response.hasNext
  } catch {
    ElMessage.error('加载试卷列表失败')
    hasMore.value = false
  } finally {
    loading.value = false
    initialLoadDone.value = true
  }
}

/**
 * 搜索
 */
const handleSearch = async () => {
  await loadPaperList(true)
}

/**
 * IME 输入法组合态安全的回车搜索处理
 */
const handleSearchKeydown = (e: KeyboardEvent | Event) => {
  const keyEvent = e as KeyboardEvent
  if (keyEvent.isComposing || keyEvent.keyCode === 229) return
  void handleSearch()
}

/**
 * 重置搜索
 */
const handleReset = async () => {
  queryFormRef.value?.resetFields()
  selectedRegion.value = []
  pageParams.sort = 'createTime,desc'
  await handleSearch()
}

/**
 * 地区选择变化
 * 将选中的地区 label 拼接为字符串，如 "上海市·黄浦区"
 */
const handleRegionChange = async () => {
  const [firstNode] = regionCascaderRef.value?.getCheckedNodes(false) ?? []
  if (firstNode) {
    // 使用中文间隔号拼接完整路径 label
    queryForm.region = firstNode.pathLabels.join('·')
  } else {
    queryForm.region = ''
  }
  await handleSearch()
}

const isAllSelected = computed({
  get: () => paperList.value.length > 0 && selectedPaperIds.value.size === paperList.value.length,
  set: (val) => {
    handleSelectAll(val)
  },
})

/**
 * 全选
 */
const handleSelectAll = (val: boolean) => {
  if (val) {
    paperList.value.forEach((paper) => selectedPaperIds.value.add(paper.id))
  } else {
    selectedPaperIds.value.clear()
  }
}

/**
 * 切换选中状态
 */
const toggleSelectPaper = (id: string) => {
  const newSet = new Set(selectedPaperIds.value)
  if (newSet.has(id)) {
    newSet.delete(id)
  } else {
    newSet.add(id)
  }
  selectedPaperIds.value = newSet
}

// 删除试卷确认弹窗状态
const deleteDialogVisible = ref(false)
const deletingPapers = ref(false)
const deleteTargetPapers = ref<Paper[]>([])
const deleteLinkedQuestions = ref(true)

const deleteHasUploadPaper = computed(() => deleteTargetPapers.value.some((p) => p.sourceType === 'UPLOAD'))
const deleteUploadPaperCount = computed(
  () => deleteTargetPapers.value.filter((p) => p.sourceType === 'UPLOAD').length,
)

const buildDeleteResultMessage = (res?: PaperDeleteResult) => {
  if (!res) return '删除成功'
  const parts: string[] = [`已删除 ${res.deletedPaperCount} 份试卷`]
  if (res.deletedQuestionCount > 0) {
    parts.push(`同步清理 ${res.deletedQuestionCount} 道独占试题`)
  }
  if (res.preservedSharedQuestionCount > 0) {
    parts.push(`${res.preservedSharedQuestionCount} 道已被其他试卷引用的试题已自动保留`)
  }
  return parts.join('，')
}

/**
 * 打开单份试卷删除确认弹窗
 */
const handleDeletePaper = (paper: Paper) => {
  deleteTargetPapers.value = [paper]
  deleteLinkedQuestions.value = paper.sourceType === 'UPLOAD'
  deleteDialogVisible.value = true
}

/**
 * 打开批量删除试卷确认弹窗
 */
const handleBatchDelete = () => {
  if (selectedPaperIds.value.size === 0) return
  const selectedList = paperList.value.filter((p) => selectedPaperIds.value.has(p.id))
  deleteTargetPapers.value = selectedList
  deleteLinkedQuestions.value = selectedList.some((p) => p.sourceType === 'UPLOAD')
  deleteDialogVisible.value = true
}

/**
 * 执行删除试卷请求
 */
const handleConfirmDelete = async () => {
  if (deleteTargetPapers.value.length === 0) return
  deletingPapers.value = true
  try {
    const shouldDeleteQuestions = deleteHasUploadPaper.value && deleteLinkedQuestions.value
    const result =
      deleteTargetPapers.value.length === 1
        ? await deletePaper(deleteTargetPapers.value[0]!.id, shouldDeleteQuestions)
        : await deletePapers(
            deleteTargetPapers.value.map((p) => p.id),
            shouldDeleteQuestions,
          )
    deleteDialogVisible.value = false
    ElMessage.success(buildDeleteResultMessage(result))
    void loadPaperList(true)
    if (importDrawerVisible.value) {
      void importDrawerRef.value?.refresh()
    }
  } catch (error) {
    console.error('删除试卷失败:', error)
  } finally {
    deletingPapers.value = false
  }
}

/**
 * 编辑试卷
 */
const handleEditPaper = (paper: Paper) => {
  currentPaper.value = paper
  editVisible.value = true
}

/**
 * 查看试卷
 */
const handleViewPaper = (paper: Paper) => {
  currentPaper.value = paper
  detailVisible.value = true
}

/**
 * 在试卷工坊打开细目表组卷与三件套导出
 */
const handleOpenInStudio = async (paper: Paper) => {
  await router.push({ path: '/studio', query: { paperId: paper.id } })
}

/**
 * 上传试卷与导入记录管理
 */
const PENDING_IMPORT_STATUSES = new Set<ImportJobStatus>([
  'PENDING',
  'PARSING_MD',
  'MD_REVIEW',
  'AI_STRUCTURING',
  'FAILED',
])

interface ImportJobDrawerExposed {
  refresh: () => Promise<void>
}

const uploadVisible = ref(false)
const importDrawerVisible = ref(false)
const importDrawerRef = ref<ImportJobDrawerExposed | null>(null)
const pendingImportCount = ref(0)

const handleImportPaper = () => {
  uploadVisible.value = true
}

/**
 * 静默拉取最近导入任务并统计待处理数量
 */
const loadPendingImportCount = async () => {
  try {
    const response = await listImportJobs({ page: 0, size: 30, sort: 'createTime,desc' })
    pendingImportCount.value = (response.content ?? []).filter((job) =>
      PENDING_IMPORT_STATUSES.has(job.status),
    ).length
  } catch {
    // 静默拉取失败时不阻断试卷列表主流程
  }
}

/**
 * 导入任务完成拆题入库并生成试卷后刷新列表
 */
const handleImportPaperGenerated = async () => {
  await handleSearch()
}

/**
 * 从导入记录抽屉快捷发起新试卷上传
 */
const handleOpenUploadFromDrawer = () => {
  importDrawerVisible.value = false
  uploadVisible.value = true
}

/**
 * 上传创建导入任务后同步刷新试卷列表、待处理计数与导入记录抽屉
 */
const handleUploadSuccess = async () => {
  await Promise.all([handleSearch(), loadPendingImportCount(), importDrawerRef.value?.refresh()])
}

/**
 * 消费 URL 中的 openImports=1 参数并自动打开导入记录抽屉
 */
const consumeOpenImportsQuery = async () => {
  if (route.query.openImports !== '1') return
  importDrawerVisible.value = true
  const nextQuery = { ...route.query }
  delete nextQuery.openImports
  await router.replace({ path: route.path, query: nextQuery })
}

watch(
  () => route.query.openImports,
  (value) => {
    if (value === '1') {
      void consumeOpenImportsQuery()
    }
  },
  { immediate: true },
)

/**
 * 下载试卷
 */
const handleDownloadPaper = async (paper: Paper) => {
  if (!paper.fileId) {
    ElMessage.warning('该试卷暂无文件可下载')
    return
  }
  await downloadFile(paper.fileId, paper.title)
}

// 监听滚动
useInfiniteScroll(
  window,
  async () => {
    await loadPaperList()
  },
  { distance: 50 },
)

onMounted(async () => {
  // 并行加载试卷列表、地区数据与待处理导入任务计数
  const [, regions] = await Promise.all([
    loadPaperList(true),
    getRegionTree(),
    loadPendingImportCount(),
  ])
  regionOptions.value = regions
})
</script>

<template>
  <div class="animate-slide-up mx-auto flex w-full flex-1 flex-col gap-3 pt-6 pb-4">
    <!-- 筛选栏 -->
    <search aria-label="试卷筛选">
      <el-form
        ref="queryFormRef"
        :model="queryForm"
        class="flex flex-col gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-2xs xl:flex-row xl:flex-nowrap xl:items-center"
        @submit.prevent
      >
        <div class="w-full xl:w-52 xl:shrink-0">
          <el-form-item prop="title" class="mb-0!">
            <el-input
              v-model="queryForm.title"
              placeholder="搜索试卷标题..."
              class="w-full"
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

        <div class="hidden h-6 w-px shrink-0 bg-slate-200 xl:block"></div>

        <div class="grid min-w-0 flex-1 grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-6">
          <el-form-item prop="sourceType" class="mb-0! w-full">
            <el-select
              v-model="queryForm.sourceType"
              placeholder="来源"
              class="w-full"
              :empty-values="[null, undefined]"
              :value-on-clear="null"
              @change="handleSearch"
            >
              <el-option label="所有来源" value="" />
              <el-option
                v-for="item in PaperSourceType.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
                :disabled="item.disabled"
              />
            </el-select>
          </el-form-item>

          <el-form-item prop="paperType" class="mb-0! w-full">
            <el-select
              v-model="queryForm.paperType"
              placeholder="类型"
              class="w-full"
              :empty-values="[null, undefined]"
              :value-on-clear="null"
              @change="handleSearch"
            >
              <el-option label="所有类型" value="" />
              <el-option
                v-for="item in PaperType.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
                :disabled="item.disabled"
              />
            </el-select>
          </el-form-item>

          <el-form-item prop="subject" class="mb-0! w-full">
            <el-select
              v-model="queryForm.subject"
              placeholder="学科"
              class="w-full"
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

          <el-form-item prop="grade" class="mb-0! w-full">
            <el-select
              v-model="queryForm.grade"
              placeholder="年级"
              class="w-full"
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

          <el-form-item prop="year" class="mb-0! w-full">
            <el-date-picker
              v-model="queryForm.year"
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

          <el-form-item prop="region" class="mb-0! w-full">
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

        <div class="flex shrink-0 items-center justify-end gap-2">
          <el-button plain class="px-3! sm:px-4!" @click="handleReset">
            <div class="flex items-center gap-1">
              <rotate-ccw :size="16" aria-hidden="true" />
              <span>重置</span>
            </div>
          </el-button>

          <el-button type="primary" class="px-3! sm:px-4!" @click="handleImportPaper">
            <div class="flex items-center gap-1">
              <upload-cloud :size="16" aria-hidden="true" />
              <span>导入试卷</span>
            </div>
          </el-button>
        </div>
      </el-form>
    </search>

    <!-- 操作栏 -->
    <div class="flex flex-wrap items-center justify-between gap-2 transition-all duration-300 ease-in-out">
      <div class="flex items-center gap-2">
        <button
          type="button"
          :aria-pressed="isAllSelected"
          class="group flex cursor-pointer items-center gap-2 rounded-lg border-none bg-transparent p-1.5 transition-colors hover:bg-black/5 active:scale-95"
          @click="handleSelectAll(!(isAllSelected || selectedPaperIds.size > 0))"
        >
          <div
            class="relative flex h-5 w-5 items-center justify-center rounded transition-colors"
            :class="
              isAllSelected || (selectedPaperIds.size > 0 && selectedPaperIds.size < paperList.length)
                ? 'bg-brand-600 text-white'
                : 'group-hover:border-brand-400 border-2 border-slate-300 bg-white'
            "
          >
            <check v-if="isAllSelected" :size="14" :stroke-width="3" aria-hidden="true" />
            <div
              v-else-if="selectedPaperIds.size > 0 && selectedPaperIds.size < paperList.length"
              class="h-0.5 w-3 bg-white"
            ></div>
          </div>
          <span
            class="text-sm font-medium transition-colors"
            :class="selectedPaperIds.size > 0 ? 'text-brand-600' : 'text-slate-600 group-hover:text-slate-900'"
          >
            全选
          </span>
        </button>

        <div class="h-4 w-px bg-slate-200"></div>

        <div class="flex items-center gap-2 text-sm font-medium">
          <span v-if="selectedPaperIds.size > 0" class="text-brand-600">
            已选择 <span class="font-mono font-bold tabular-nums">{{ selectedPaperIds.size }}</span> 项
          </span>
          <span v-else class="text-slate-500">
            共 <span class="text-brand-600 font-mono font-bold tabular-nums">{{ total }}</span> 份试卷
          </span>
        </div>

        <template v-if="selectedPaperIds.size > 0">
          <el-button type="danger" size="small" plain class="ml-2" @click="handleBatchDelete">
            <div class="flex items-center gap-1">
              <trash2 :size="14" />
              <span>
                <span class="hidden sm:inline">删除 </span>
                <span>({{ selectedPaperIds.size }})</span>
              </span>
            </div>
          </el-button>
        </template>
      </div>

      <div class="flex items-center gap-2.5">
        <el-button plain size="small" class="px-3!" @click="importDrawerVisible = true">
          <span class="flex items-center gap-1.5">
            <history-icon :size="14" aria-hidden="true" />
            <span>导入记录</span>
            <span
              v-if="pendingImportCount > 0"
              class="inline-flex min-w-4 items-center justify-center rounded-full bg-amber-500 px-1.5 py-0.5 text-[11px] leading-none font-bold text-white tabular-nums"
            >
              {{ pendingImportCount > 99 ? '99+' : pendingImportCount }}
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

    <div v-if="paperList.length > 0" class="grid grid-cols-1 gap-6 md:grid-cols-2 lg:grid-cols-3">
      <el-card
        v-for="paper in paperList"
        :key="paper.id"
        shadow="hover"
        body-class="p-0!"
        class="paper-card group hover:border-brand-200!"
        :class="selectedPaperIds.has(paper.id) ? 'border-brand-500! ring-brand-500! ring-2!' : ''"
      >
        <!-- 选择复选框 -->
        <div
          class="absolute top-3 left-3 z-30 opacity-0 transition-opacity group-focus-within:opacity-100 group-hover:opacity-100 [@media(hover:none)]:opacity-100"
          :class="{ 'opacity-100': selectedPaperIds.has(paper.id) }"
        >
          <button
            type="button"
            :aria-label="selectedPaperIds.has(paper.id) ? `取消选择 ${paper.title}` : `选择 ${paper.title}`"
            :aria-pressed="selectedPaperIds.has(paper.id)"
            class="flex h-6 w-6 cursor-pointer items-center justify-center rounded border transition-colors"
            :class="
              selectedPaperIds.has(paper.id)
                ? 'border-brand-500 bg-brand-500 text-white'
                : 'hover:border-brand-300 border-slate-300 bg-white/80 text-transparent shadow-sm backdrop-blur'
            "
            @click.stop="toggleSelectPaper(paper.id)"
          >
            <check :size="14" :stroke-width="3" aria-hidden="true" />
          </button>
        </div>

        <!-- 操作按钮 -->
        <div
          class="absolute top-3 right-3 z-30 flex gap-1 opacity-0 transition-opacity group-focus-within:opacity-100 group-hover:opacity-100 [@media(hover:none)]:opacity-100"
        >
          <button
            v-if="paper.sourceType !== 'UPLOAD'"
            type="button"
            title="在试卷工坊编排与导出"
            aria-label="在试卷工坊编排与导出"
            class="hover:text-brand-600 cursor-pointer border-none bg-transparent p-1 text-slate-500 transition-colors"
            @click.stop="handleOpenInStudio(paper)"
          >
            <table-properties :size="18" aria-hidden="true" />
          </button>

          <button
            v-if="paper.fileId"
            type="button"
            title="下载试卷"
            aria-label="下载试卷"
            class="cursor-pointer border-none bg-transparent p-1 text-slate-500 transition-colors hover:text-green-600"
            @click.stop="handleDownloadPaper(paper)"
          >
            <download :size="18" aria-hidden="true" />
          </button>

          <button
            type="button"
            title="编辑信息"
            aria-label="编辑信息"
            class="hover:text-brand-600 cursor-pointer border-none bg-transparent p-1 text-slate-500 transition-colors"
            @click.stop="handleEditPaper(paper)"
          >
            <pencil :size="18" aria-hidden="true" />
          </button>
          <button
            type="button"
            title="删除试卷"
            aria-label="删除试卷"
            class="cursor-pointer border-none bg-transparent p-1 text-slate-500 transition-colors hover:text-red-500"
            @click.stop="handleDeletePaper(paper)"
          >
            <trash2 :size="18" aria-hidden="true" />
          </button>
        </div>

        <!-- 预览/缩略图 -->
        <button
          type="button"
          :aria-label="`预览试卷 ${paper.title}`"
          class="focus-visible:outline-brand-500 relative flex h-40 w-full cursor-pointer items-center justify-center overflow-hidden border-0 border-b border-slate-100 bg-slate-100 p-0 text-left transition-colors group-hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-offset-[-2px]"
          @click.stop="handleViewPaper(paper)"
        >
          <span
            v-if="paper.sourceType === 'UPLOAD'"
            class="group-hover:text-brand-500 flex flex-col items-center gap-2 text-slate-500 transition-colors"
          >
            <file-check :size="48" aria-hidden="true" />
            <span class="text-xs font-medium tracking-wider uppercase">
              {{ $formatEnumLabel(PaperSourceType.Map, paper.sourceType) }}
            </span>
          </span>
          <span v-else class="relative block h-full w-full p-6">
            <span
              class="flex h-full w-full scale-90 flex-col items-center gap-2 rounded border border-slate-200 bg-white pt-4 opacity-80 shadow-sm transition-transform group-hover:scale-100 motion-reduce:transition-none"
            >
              <span class="block h-2 w-16 rounded bg-slate-200"></span>
              <span class="block h-2 w-24 rounded bg-slate-100"></span>
              <span class="mt-2 block w-full space-y-2 px-4">
                <span class="block h-1 w-full bg-slate-100"></span>
                <span class="block h-1 w-full bg-slate-100"></span>
                <span class="block h-1 w-3/4 bg-slate-100"></span>
              </span>
            </span>
            <span
              class="absolute inset-0 flex items-center justify-center bg-green-50/20 text-green-600 opacity-0 transition-opacity group-hover:opacity-100"
            >
              <span
                class="flex items-center gap-1 rounded-full border border-green-100 bg-white/90 px-3 py-1 text-xs font-bold shadow-sm backdrop-blur"
              >
                <eye :size="12" aria-hidden="true" /> 预览
              </span>
            </span>
          </span>
        </button>

        <div
          role="button"
          tabindex="0"
          :aria-label="`查看试卷详情：${paper.title}`"
          class="focus-visible:outline-brand-500 flex flex-1 cursor-pointer flex-col justify-between gap-4 p-4 focus-visible:outline-2 focus-visible:outline-offset-[-2px]"
          @click.stop="handleViewPaper(paper)"
          @keydown.enter.prevent="handleViewPaper(paper)"
          @keydown.space.prevent="handleViewPaper(paper)"
        >
          <!-- 试卷标题 -->
          <h3 class="text-lg leading-snug font-bold text-slate-900" :title="paper.title">
            {{ paper.title }}
          </h3>

          <!-- 试卷元数据 -->
          <div class="flex flex-col gap-2">
            <div class="flex flex-wrap gap-2">
              <span
                v-if="paper.year"
                class="rounded-md border border-slate-100 bg-slate-50 px-2 py-1 text-xs font-medium text-slate-600"
              >
                {{ paper.year }}年
              </span>
              <span
                v-if="paper.region"
                class="rounded-md border border-slate-100 bg-slate-50 px-2 py-1 text-xs font-medium text-slate-600"
              >
                {{ paper.region }}
              </span>
              <span
                v-if="paper.grade"
                class="rounded-md border border-slate-100 bg-slate-50 px-2 py-1 text-xs font-medium text-slate-600"
              >
                {{ $formatEnumLabel(Grade.Map, paper.grade) }}
              </span>
              <span
                v-if="paper.subject"
                class="rounded-md border border-slate-100 bg-slate-50 px-2 py-1 text-xs font-medium text-slate-600"
              >
                {{ $formatEnumLabel(Subject.Map, paper.subject) }}
              </span>
              <span
                v-if="paper.paperType"
                class="rounded-md border border-slate-100 bg-slate-50 px-2 py-1 text-xs font-medium text-slate-600"
              >
                {{ $formatEnumLabel(PaperType.Map, paper.paperType) }}
              </span>
              <span
                v-if="paper.status"
                class="rounded-md border border-slate-100 bg-slate-50 px-2 py-1 text-xs font-medium text-slate-600"
              >
                {{ $formatEnumLabel(ReviewStatus.Map, paper.status) }}
              </span>
            </div>

            <!-- 卡片底部 -->
            <div class="mt-auto flex items-center justify-between border-t border-slate-50 pt-2 text-xs text-slate-500">
              <div class="flex items-center gap-4">
                <span class="flex items-center gap-1 font-medium text-slate-500 tabular-nums" title="题目数量">
                  <file-text :size="14" aria-hidden="true" /> {{ paper.questionCount || 0 }} 题
                </span>
              </div>
              <div class="flex items-center gap-2 tabular-nums">
                <span v-if="paper.creator" class="font-medium">{{ paper.creator }}</span>
                <span>{{ $formatDateTime(paper.createTime) }}</span>
              </div>
            </div>
          </div>
        </div>
      </el-card>
    </div>

    <!-- 加载中 / 结束状态 -->
    <div
      v-if="loading && paperList.length > 0"
      class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-500"
    >
      <loader2 :size="24" class="animate-spin" aria-hidden="true" />
      <span>正在加载更多...</span>
    </div>
    <div
      v-if="!hasMore && paperList.length > 0"
      class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-500"
    >
      没有更多数据了
    </div>

    <!-- 空状态 -->
    <page-empty-state
      v-if="!loading && paperList.length === 0"
      :icon="hasActiveFilters ? SearchIcon : FileText"
      :title="hasActiveFilters ? '未找到匹配的试卷' : '暂无试卷数据'"
      :description="
        hasActiveFilters ? '请尝试调整搜索关键字或筛选条件' : '上传 Word / PDF 试卷或前往试卷工坊组卷，快速开始命题管理'
      "
    >
      <template #actions>
        <el-button v-if="hasActiveFilters" plain @click="handleReset">清空筛选条件</el-button>
        <el-button v-else type="primary" @click="handleImportPaper">
          <span class="flex items-center gap-1"><upload-cloud :size="15" /> 导入试卷</span>
        </el-button>
      </template>
    </page-empty-state>

    <paper-form-dialog
      v-model="editVisible"
      :paper="currentPaper"
      :region-options="regionOptions"
      @success="handleSearch"
    />

    <paper-detail v-model="detailVisible" :paper="currentPaper" />

    <paper-upload
      v-model="uploadVisible"
      @success="handleUploadSuccess"
      @open-records="importDrawerVisible = true"
    />

    <!-- 删除试卷确认弹窗 -->
    <el-dialog
      v-model="deleteDialogVisible"
      title="确认删除试卷"
      width="460px"
      align-center
      :close-on-click-modal="!deletingPapers"
    >
      <div class="space-y-3">
        <div class="flex items-start gap-2.5 text-sm text-slate-700">
          <alert-triangle :size="18" class="mt-0.5 shrink-0 text-amber-500" aria-hidden="true" />
          <p v-if="deleteTargetPapers.length === 1" class="leading-relaxed">
            确定要删除试卷「<span class="font-semibold text-slate-900">{{ deleteTargetPapers[0]?.title }}</span>」吗？
          </p>
          <p v-else class="leading-relaxed">
            确定要删除选中的 <span class="font-semibold text-slate-900">{{ deleteTargetPapers.length }}</span> 份试卷吗？
          </p>
        </div>

        <div
          v-if="deleteHasUploadPaper"
          class="rounded-xl border border-slate-200 bg-slate-50/80 px-3.5 py-3"
        >
          <el-checkbox v-model="deleteLinkedQuestions" class="h-auto! items-start!">
            <span class="text-sm font-medium text-slate-800 whitespace-normal">
              {{
                deleteTargetPapers.length === 1
                  ? '同时删除仅属于该试卷的关联试题'
                  : `同时删除所选 ${deleteUploadPaperCount} 份上传试卷的独占关联试题`
              }}
            </span>
          </el-checkbox>
          <p class="mt-1 pl-6 text-xs leading-relaxed text-slate-500">
            已被其他组卷引用的试题将自动保留，不会影响其他试卷；自组试卷的原题始终保留在题库中。
          </p>
        </div>

        <p v-else class="rounded-xl border border-slate-100 bg-slate-50 px-3.5 py-2.5 text-xs text-slate-500">
          仅删除试卷编排记录，题库中的原题将完整保留。
        </p>
      </div>

      <template #footer>
        <div class="flex justify-end gap-2">
          <el-button text :disabled="deletingPapers" @click="deleteDialogVisible = false">取消</el-button>
          <el-button type="danger" :loading="deletingPapers" @click="handleConfirmDelete">
            {{ deletingPapers ? '删除中...' : '确认删除' }}
          </el-button>
        </div>
      </template>
    </el-dialog>

    <import-job-drawer
      ref="importDrawerRef"
      v-model="importDrawerVisible"
      @pending-count-change="pendingImportCount = $event"
      @paper-generated="handleImportPaperGenerated"
      @open-upload="handleOpenUploadFromDrawer"
    />
  </div>
</template>

<style lang="scss">
.paper-card {
  content-visibility: auto;
  contain-intrinsic-size: auto 280px;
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
