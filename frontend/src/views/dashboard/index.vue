<script setup lang="ts">
import { useRouter } from 'vue-router'
import {
  ChevronRight,
  FilePenLine,
  FileText,
  Library,
  Loader2,
  Plus,
  RefreshCw,
  RotateCcw,
  Trash2,
  Upload,
} from 'lucide-vue-next'
import PaperUpload from '@/views/paper/PaperUpload.vue'
import { getDeepSeekBalance } from '@/api/ai-credential'
import { getDashboardOverview, listDashboardActivities } from '@/api/dashboard'
import { createImportJob, deleteImportJob, retryImportJob } from '@/api/import-job'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notification'
import { formatRelativeTime } from '@/utils/formatter/formatDateTime'
import type { DeepSeekBalance } from '@/types/ai-credential'
import type {
  ActivityFilterCategory,
  DashboardOverview,
  WorkspaceActivity,
  WorkspaceActivityType,
} from '@/types/dashboard'
import type { ImportJob } from '@/types/import-job'

defineOptions({
  name: 'DashboardIndex',
})

const router = useRouter()
const authStore = useAuthStore()
const notificationStore = useNotificationStore()

const paperUploadVisible = ref(false)
const balance = ref<DeepSeekBalance | null>(null)
const loadingBalance = ref(false)

const overview = ref<DashboardOverview | null>(null)
const loadingOverview = ref(false)
const retryingJobIds = ref<Set<string>>(new Set())

// 智能导入拖拽上传状态
const dragDepth = ref(0)
const isDraggingOver = computed(() => dragDepth.value > 0)
const droppingUpload = ref(false)

// 历史动态分页抽屉状态
const activityDrawerVisible = ref(false)
const activityCategory = ref<ActivityFilterCategory>('ALL')
const drawerActivities = ref<WorkspaceActivity[]>([])
const drawerLoading = ref(false)
const drawerPage = ref(0)
const drawerHasMore = ref(false)
const drawerTotal = ref(0)

const CATEGORY_OPTIONS: Array<{ label: string; value: ActivityFilterCategory }> = [
  { label: '全部', value: 'ALL' },
  { label: '试卷导入', value: 'IMPORT' },
  { label: '自组试卷', value: 'COMPOSED' },
]

// 注入布局级操作函数
const openUserCenter = inject<(tab: 'profile' | 'security' | 'api') => void>('OPEN_USER_CENTER')
const onUserCenterClosed = inject<(callback: () => void) => void>('ON_USER_CENTER_CLOSED')
const openImportProofread = inject<(jobId: string) => void>('OPEN_IMPORT_PROOFREAD')

const isTeamView = computed(() => overview.value?.scope === 'ALL')
const stats = computed(() => overview.value?.stats ?? null)
const recentActivities = computed(() => overview.value?.recentActivities ?? [])

const greetingPrefix = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 12) return '上午好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const displayName = computed(() => authStore.profile?.nickname || authStore.profile?.username || '老师')

const formatNumber = (num?: number | null) => {
  if (typeof num !== 'number') return '0'
  return num.toLocaleString('zh-CN')
}

const navigateTo = async (path: string) => {
  await router.push(path)
}

const openUploadModal = () => {
  if (droppingUpload.value) return
  paperUploadVisible.value = true
}

const openApiKeySettings = () => {
  openUserCenter?.('api')
}

/**
 * 加载工作台总览数据
 * @param silent 是否静默刷新
 */
const loadOverview = async (silent = false) => {
  if (!silent) {
    loadingOverview.value = true
  }
  try {
    overview.value = await getDashboardOverview()
  } catch {
    // 异常由全局拦截器提示
  } finally {
    if (!silent) {
      loadingOverview.value = false
    }
  }
}

const handleUploadSuccess = () => {
  void loadOverview(true)
}

// ================= 智能导入原生拖拽直传 =================

const isSupportedPaperFile = (file: File): boolean => {
  const lower = file.name.toLowerCase()
  return (
    lower.endsWith('.docx') ||
    lower.endsWith('.pdf') ||
    file.type === 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' ||
    file.type === 'application/pdf'
  )
}

const handleImportDragEnter = (event: DragEvent) => {
  if (!event.dataTransfer?.types.includes('Files')) return
  dragDepth.value += 1
}

const handleImportDragOver = (event: DragEvent) => {
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = 'copy'
  }
}

const handleImportDragLeave = () => {
  dragDepth.value = Math.max(0, dragDepth.value - 1)
}

const handleImportDrop = async (event: DragEvent) => {
  dragDepth.value = 0
  if (droppingUpload.value) return

  const rawFiles = Array.from(event.dataTransfer?.files ?? [])
  if (rawFiles.length === 0) return

  const validFiles: File[] = []
  for (const file of rawFiles) {
    if (!isSupportedPaperFile(file)) {
      ElMessage.error(`不支持的文件格式「${file.name}」，仅支持 Word (.docx) 或 PDF (.pdf)`)
      continue
    }
    if (file.size / 1024 / 1024 >= 100) {
      ElMessage.error(`文件「${file.name}」超过 100MB 限制`)
      continue
    }
    validFiles.push(file)
  }

  if (validFiles.length === 0) return

  droppingUpload.value = true
  const createdJobs: ImportJob[] = []
  try {
    for (const file of validFiles) {
      try {
        const job = await createImportJob(file)
        createdJobs.push(job)
      } catch {
        // 单文件失败已由全局拦截器提示
      }
    }

    if (createdJobs.length > 0) {
      await loadOverview(true)
      if (createdJobs.length === 1 && createdJobs[0]) {
        handleOpenProofread(createdJobs[0].id)
      } else {
        ElMessage.success(`已提交 ${createdJobs.length} 份导入任务，可在左侧最近动态实时跟踪进度`)
      }
    }
  } finally {
    droppingUpload.value = false
  }
}

// ================= DeepSeek 余额 =================

const loadBalance = async () => {
  loadingBalance.value = true
  try {
    const res = await getDeepSeekBalance()
    balance.value = res
  } catch {
    balance.value = null
  } finally {
    loadingBalance.value = false
  }
}

const handleRefreshBalance = async () => {
  await loadBalance()
}

const balanceNotice = computed(() => {
  if (loadingBalance.value && !balance.value) {
    return { statusText: '检查中', tone: 'neutral' as const, alertText: '' }
  }
  if (!balance.value) {
    return {
      statusText: '未配置 Key',
      tone: 'warn' as const,
      alertText: '配置 DeepSeek API Key 后即可使用智能导入与 AI 拆题',
    }
  }
  if (!balance.value.isAvailable) {
    return {
      statusText: '余额不足',
      tone: 'error' as const,
      alertText: '当前账户余额不足，请及时充值或更换 API Key',
    }
  }
  return { statusText: '正常', tone: 'ok' as const, alertText: '' }
})

const importQueueSummary = computed(() => {
  if (!stats.value) return ''
  const parts: string[] = []
  if (stats.value.importInProgressCount > 0) {
    parts.push(`${stats.value.importInProgressCount} 份解析中`)
  }
  if (stats.value.importPendingReviewCount > 0) {
    parts.push(`${stats.value.importPendingReviewCount} 份待校对`)
  }
  if (parts.length > 0) return parts.join('，')
  return stats.value.importJobTotal > 0 ? `累计已导入 ${formatNumber(stats.value.importJobTotal)} 份试卷` : ''
})

// ================= 极简动态视觉与交互 =================

const getActivityTone = (type: WorkspaceActivityType) => {
  switch (type) {
    case 'IMPORT_IN_PROGRESS':
      return {
        labelClass: 'text-amber-700',
        dotClass: 'bg-amber-500',
      }
    case 'IMPORT_MD_READY':
      return {
        labelClass: 'text-brand-600',
        dotClass: 'bg-brand-600',
      }
    case 'IMPORT_FAILED':
      return {
        labelClass: 'text-red-600',
        dotClass: 'bg-red-500',
      }
    case 'IMPORT_COMPLETED':
    case 'PAPER_CREATED':
    default:
      return {
        labelClass: 'text-slate-500',
        dotClass: 'bg-slate-300',
      }
  }
}

const formatActivitySubject = (item: WorkspaceActivity) => {
  const raw = item.description?.trim()
  if (!raw) return item.title
  if (item.activityType === 'IMPORT_COMPLETED' || item.activityType === 'PAPER_CREATED') {
    return raw.replace(/^《|》$/g, '')
  }
  return raw
}

const resolveGeneratedPaperId = (item: WorkspaceActivity): string => {
  if (item.generatedPaperId) return String(item.generatedPaperId)
  if (typeof item.metadata?.paperId === 'string') return item.metadata.paperId
  return ''
}

const handleOpenProofread = (jobId: string) => {
  if (openImportProofread) {
    openImportProofread(jobId)
  } else {
    void router.push({ path: '/papers', query: { openImports: '1' } })
  }
}

const handleActivityClick = (item: WorkspaceActivity) => {
  const bizId = item.bizId ? String(item.bizId) : ''
  if (item.bizType === 'IMPORT_JOB') {
    if (item.activityType === 'IMPORT_COMPLETED') {
      const paperId = resolveGeneratedPaperId(item)
      if (paperId) {
        void router.push({ path: '/studio', query: { paperId } })
        return
      }
    }
    if (bizId) {
      handleOpenProofread(bizId)
    }
    return
  }
  if (item.bizType === 'PAPER' && bizId) {
    void router.push({ path: '/studio', query: { paperId: bizId } })
  }
}

const handleRetryImport = async (item: WorkspaceActivity) => {
  const jobId = item.bizId ? String(item.bizId) : ''
  if (!jobId || retryingJobIds.value.has(jobId)) return
  retryingJobIds.value.add(jobId)
  try {
    await retryImportJob(jobId)
    ElMessage.success('已重新提交解析任务')
    await loadOverview(true)
    if (activityDrawerVisible.value) {
      await loadDrawerActivities(true)
    }
  } finally {
    retryingJobIds.value.delete(jobId)
  }
}

const handleDeleteImportRecord = async (item: WorkspaceActivity) => {
  const jobId = item.bizId ? String(item.bizId) : ''
  if (!jobId) return
  try {
    await ElMessageBox.confirm(
      `确定删除导入记录「${formatActivitySubject(item)}」吗？（仅删除导入记录，已生成的试卷不会受影响）`,
      '删除导入记录',
      {
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
        type: 'warning',
      },
    )
  } catch {
    return
  }

  await deleteImportJob(jobId)
  ElMessage.success('导入记录已删除')
  await loadOverview(true)
  if (activityDrawerVisible.value) {
    await loadDrawerActivities(true)
  }
}

const openActivityDrawer = () => {
  activityDrawerVisible.value = true
  void loadDrawerActivities(true)
}

const handleCategoryChange = (category: ActivityFilterCategory) => {
  if (activityCategory.value === category) return
  activityCategory.value = category
  void loadDrawerActivities(true)
}

const loadDrawerActivities = async (reset = true) => {
  if (drawerLoading.value) return
  drawerLoading.value = true
  try {
    const targetPage = reset ? 0 : drawerPage.value + 1
    const res = await listDashboardActivities({
      category: activityCategory.value,
      page: targetPage,
      size: 20,
    })
    const content = res.content ?? []
    if (reset) {
      drawerActivities.value = content
    } else {
      drawerActivities.value.push(...content)
    }
    drawerPage.value = targetPage
    drawerTotal.value = res.totalElements ?? drawerActivities.value.length
    drawerHasMore.value = Boolean(res.hasNext)
  } finally {
    drawerLoading.value = false
  }
}

// ================= 实时 SSE 联动 =================

const patchProgressInList = (
  list: WorkspaceActivity[],
  jobId: string,
  status: WorkspaceActivity['importStatus'],
  progress: number,
  errorMessage: string,
) => {
  const target = list.find((item) => item.bizType === 'IMPORT_JOB' && String(item.bizId) === jobId)
  if (!target) return { found: false, statusChanged: false }
  const statusChanged = Boolean(status && target.importStatus !== status)
  target.importStatus = status
  target.importProgress = progress
  target.errorMessage = errorMessage || null
  return { found: true, statusChanged }
}

watch(
  () => notificationStore.importJobEventSeq,
  () => {
    const payload = notificationStore.latestImportJobEvent
    if (!payload || !overview.value) return

    const overviewRes = patchProgressInList(
      overview.value.recentActivities,
      payload.id,
      payload.status,
      payload.progress,
      payload.errorMessage,
    )
    const drawerRes = activityDrawerVisible.value
      ? patchProgressInList(
          drawerActivities.value,
          payload.id,
          payload.status,
          payload.progress,
          payload.errorMessage,
        )
      : { found: true, statusChanged: false }

    if (!overviewRes.found || overviewRes.statusChanged) {
      void loadOverview(true)
    }
    if (activityDrawerVisible.value && (!drawerRes.found || drawerRes.statusChanged)) {
      void loadDrawerActivities(true)
    }
  },
)

watch(
  () => notificationStore.dashboardRefreshSeq,
  () => {
    void loadOverview(true)
    if (activityDrawerVisible.value) {
      void loadDrawerActivities(true)
    }
  },
)

onMounted(() => {
  void Promise.all([loadOverview(false), loadBalance()])

  onUserCenterClosed?.(() => {
    void loadBalance()
  })
})
</script>

<template>
  <div
    class="dashboard-shell mx-auto flex w-full max-w-6xl flex-1 flex-col pt-6 pb-6 lg:h-[calc(100dvh-4.5rem)] lg:min-h-120"
  >
    <!-- 顶部出版级极简工作台抬头：问候 + 纯排版数据摘要 + 唯一主按钮 -->
    <header class="mb-6 flex shrink-0 flex-col justify-between gap-4 border-b border-slate-200/80 pb-5 sm:flex-row sm:items-end">
      <div>
        <h1 class="text-2xl font-semibold tracking-tight text-slate-900">
          {{ greetingPrefix }}，{{ displayName }}
        </h1>
        <p class="mt-1.5 text-sm text-slate-500 tabular-nums">
          <template v-if="stats">
            题库共
            <strong class="font-semibold text-slate-800">{{ formatNumber(stats.questionTotal) }}</strong>
            题（{{ formatNumber(stats.questionGroupTotal) }} 组情境大题）
            <span class="mx-2 text-slate-300">/</span>
            试卷
            <strong class="font-semibold text-slate-800">{{ formatNumber(stats.paperTotal) }}</strong>
            份
            <template v-if="stats.recentQuestionCount > 0">
              <span class="mx-2 text-slate-300">/</span>
              近 7 天新增
              <strong class="font-semibold text-slate-800">{{ formatNumber(stats.recentQuestionCount) }}</strong>
              题
            </template>
          </template>
          <template v-else>正在同步工作台数据...</template>
        </p>
      </div>

      <button
        type="button"
        class="primary-cta inline-flex shrink-0 cursor-pointer items-center justify-center gap-2 rounded-xl border-none bg-brand-600 px-4 py-2.5 text-sm font-medium text-white shadow-xs hover:bg-brand-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 active:scale-[0.98]"
        @click="navigateTo('/studio')"
      >
        <plus :size="16" aria-hidden="true" />
        <span>新建组卷</span>
      </button>
    </header>

    <!-- 主内容不对称双栏：左右等高并撑满剩余纵向空间，桌面端零页面滚动条 -->
    <div class="grid min-h-0 flex-1 grid-cols-1 gap-6 lg:grid-cols-12">
      <!-- 左栏：最近动态主列表（底部撑满与右栏齐平） -->
      <section class="flex min-h-0 flex-col rounded-2xl border border-slate-200/80 bg-white lg:col-span-8 lg:h-full">
        <div class="flex shrink-0 items-center justify-between border-b border-slate-100 px-6 py-4">
          <h2 class="text-base font-semibold text-slate-900">最近动态</h2>
          <button
            type="button"
            class="text-link inline-flex min-h-7 cursor-pointer items-center gap-1 rounded-md border-none bg-transparent px-1.5 text-[13px] font-medium text-slate-500 hover:text-brand-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
            @click="openActivityDrawer"
          >
            <span>查看全部</span>
            <chevron-right :size="14" aria-hidden="true" />
          </button>
        </div>

        <div v-if="loadingOverview && !overview" class="flex flex-1 items-center justify-center py-12 text-slate-400">
          <loader2 :size="20" class="animate-spin motion-reduce:animate-none" aria-hidden="true" />
          <span class="sr-only">正在加载最近动态</span>
        </div>

        <div
          v-else-if="recentActivities.length === 0"
          class="flex flex-1 flex-col items-center justify-center px-6 py-12 text-center"
        >
          <file-text :size="24" class="mb-2.5 text-slate-300" aria-hidden="true" />
          <p class="text-sm font-medium text-slate-700">暂无工作动态</p>
          <p class="mt-1 text-[13px] text-slate-500">在右侧拖入试卷解析，或点击右上角新建组卷即可开始</p>
        </div>

        <ul v-else role="list" class="m-0 min-h-0 flex-1 list-none divide-y divide-slate-100 overflow-y-auto p-0">
          <li
            v-for="item in recentActivities"
            :key="item.id"
            class="activity-row flex items-center gap-3 pr-5 transition-colors hover:bg-slate-50/80"
            :class="
              item.activityType === 'IMPORT_IN_PROGRESS' || item.activityType === 'IMPORT_MD_READY'
                ? 'bg-brand-50/25'
                : ''
            "
          >
            <button
              type="button"
              class="group flex min-w-0 flex-1 cursor-pointer items-center gap-4 border-none bg-transparent py-4 pr-2 pl-6 text-left focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600"
              @click="handleActivityClick(item)"
            >
              <!-- 克制状态视觉锚点：仅用极简单色线框图标或旋转环，告别花哨方块和绿脑袋 -->
              <span class="flex h-5 w-5 shrink-0 items-center justify-center" aria-hidden="true">
                <loader2
                  v-if="item.activityType === 'IMPORT_IN_PROGRESS'"
                  :size="16"
                  class="animate-spin text-amber-600 motion-reduce:animate-none"
                />
                <span
                  v-else-if="item.activityType === 'IMPORT_MD_READY'"
                  class="bg-brand-600 h-2 w-2 rounded-full ring-4 ring-brand-100"
                />
                <span
                  v-else-if="item.activityType === 'IMPORT_FAILED'"
                  class="h-2 w-2 rounded-full bg-red-500 ring-4 ring-red-100"
                />
                <file-pen-line
                  v-else-if="item.activityType === 'PAPER_CREATED'"
                  :size="16"
                  class="text-slate-400 transition-colors group-hover:text-brand-600"
                />
                <file-text
                  v-else
                  :size="16"
                  class="text-slate-400 transition-colors group-hover:text-brand-600"
                />
              </span>

              <span class="min-w-0 flex-1">
                <span class="block truncate text-sm font-medium text-slate-900 transition-colors group-hover:text-brand-700">
                  {{ formatActivitySubject(item) }}
                </span>

                <span class="mt-1 flex flex-wrap items-center gap-x-2 text-[13px] text-slate-500">
                  <span :class="getActivityTone(item.activityType).labelClass">
                    {{ item.title }}
                  </span>
                  <template v-if="isTeamView && item.actorNickname">
                    <span class="text-slate-300" aria-hidden="true">·</span>
                    <span>{{ item.actorNickname }}</span>
                  </template>
                </span>

                <!-- 导入进行中实时进度条 -->
                <span v-if="item.activityType === 'IMPORT_IN_PROGRESS'" class="mt-2.5 flex items-center gap-3">
                  <progress
                    class="qf-progress h-1 flex-1"
                    max="100"
                    :value="Math.min(100, Math.max(5, item.importProgress || 0))"
                    :aria-label="`${formatActivitySubject(item)} 处理进度 ${item.importProgress ?? 0}%`"
                  />
                  <span class="w-9 text-right text-[13px] font-medium text-amber-700 tabular-nums" aria-hidden="true">
                    {{ item.importProgress ?? 0 }}%
                  </span>
                </span>

                <!-- 失败错误摘要 -->
                <span
                  v-else-if="item.activityType === 'IMPORT_FAILED' && item.errorMessage"
                  class="mt-1 line-clamp-1 block text-[13px] text-red-600"
                >
                  {{ item.errorMessage }}
                </span>
              </span>

              <span class="flex shrink-0 items-center gap-2 text-[13px] text-slate-400 tabular-nums">
                <span>{{ formatRelativeTime(item.eventTime || item.createTime) }}</span>
                <chevron-right
                  v-if="item.activityType !== 'IMPORT_MD_READY' && item.activityType !== 'IMPORT_FAILED'"
                  :size="15"
                  class="text-slate-300 transition-transform duration-150 group-hover:translate-x-0.5 group-hover:text-slate-500 motion-reduce:transform-none"
                  aria-hidden="true"
                />
              </span>
            </button>

            <!-- 仅在待校对或失败时露出直接操作按钮 -->
            <el-button
              v-if="item.activityType === 'IMPORT_MD_READY' && item.bizId"
              type="primary"
              size="small"
              plain
              :aria-label="`去校对 ${formatActivitySubject(item)}`"
              @click="handleOpenProofread(String(item.bizId))"
            >
              去校对
            </el-button>
            <el-button
              v-else-if="item.activityType === 'IMPORT_FAILED' && item.bizId"
              type="danger"
              size="small"
              plain
              :aria-label="`重试 ${formatActivitySubject(item)}`"
              :loading="retryingJobIds.has(String(item.bizId))"
              @click="handleRetryImport(item)"
            >
              <rotate-ccw v-if="!retryingJobIds.has(String(item.bizId))" :size="13" class="mr-1" aria-hidden="true" />
              重试
            </el-button>
          </li>
        </ul>
      </section>

      <!-- 右栏：单一结构化工作侧栏（等高撑满，以 1px 细线自然分区，零嵌套盒中盒） -->
      <aside class="flex min-h-0 flex-col rounded-2xl border border-slate-200/80 bg-white lg:col-span-4 lg:h-full">
        <!-- 分区 1：智能导入直拖槽（弹性吸收剩余纵向高度，舒展自适应） -->
        <div class="flex flex-1 flex-col p-5">
          <div class="mb-3 flex shrink-0 items-baseline justify-between gap-2">
            <h2 class="text-base font-semibold text-slate-900">智能导入</h2>
            <span v-if="importQueueSummary" class="text-[13px] text-slate-500 tabular-nums">
              {{ importQueueSummary }}
            </span>
          </div>

          <button
            type="button"
            aria-label="智能导入：点击选择或直接拖拽 Word、PDF 试卷文件到此区域"
            class="dropzone-btn group flex min-h-28 w-full flex-1 cursor-pointer flex-col items-center justify-center rounded-xl border border-dashed px-4 py-4 text-center focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
            :class="
              isDraggingOver
                ? 'border-brand-500 bg-brand-50/70'
                : 'border-slate-300 bg-slate-50/60 hover:border-brand-400 hover:bg-brand-50/35'
            "
            @click="openUploadModal"
            @dragenter.prevent="handleImportDragEnter"
            @dragover.prevent="handleImportDragOver"
            @dragleave.prevent="handleImportDragLeave"
            @drop.prevent="handleImportDrop"
          >
            <span
              class="pointer-events-none mb-2.5 flex h-9 w-9 items-center justify-center rounded-full bg-white text-slate-600 shadow-2xs ring-1 ring-slate-200/80 transition-colors group-hover:text-brand-600"
              aria-hidden="true"
            >
              <loader2 v-if="droppingUpload" :size="17" class="animate-spin text-brand-600 motion-reduce:animate-none" />
              <upload v-else :size="17" />
            </span>
            <span class="pointer-events-none text-sm font-medium text-slate-800">
              {{
                droppingUpload
                  ? '正在上传并提交解析...'
                  : isDraggingOver
                    ? '松开鼠标立即开始解析'
                    : '拖拽试卷到此处，或点击上传'
              }}
            </span>
            <span class="pointer-events-none mt-1 text-[13px] text-slate-500">
              支持 Word (.docx) 与 PDF (.pdf)
            </span>
          </button>
        </div>

        <!-- 分区 2：资产直达（极简列表行，无冗余卡片） -->
        <div class="shrink-0 border-t border-slate-100 px-5 py-3.5">
          <h2 class="mb-1.5 text-[13px] font-medium text-slate-500">资源库</h2>
          <ul role="list" class="m-0 list-none divide-y divide-slate-100 p-0">
            <li>
              <button
                type="button"
                class="group flex w-full cursor-pointer items-center justify-between border-none bg-transparent py-2.5 text-left focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
                @click="navigateTo('/bank')"
              >
                <span class="flex items-center gap-2.5 text-sm font-medium text-slate-800 transition-colors group-hover:text-brand-700">
                  <library :size="16" class="text-slate-400 transition-colors group-hover:text-brand-600" aria-hidden="true" />
                  <span>资源题库</span>
                </span>
                <span class="flex items-center gap-1.5 text-sm text-slate-500 tabular-nums">
                  <strong class="font-semibold text-slate-900">
                    {{ stats ? formatNumber(stats.questionTotal) : '—' }}
                  </strong>
                  <span>题</span>
                  <chevron-right
                    :size="15"
                    class="text-slate-300 transition-transform duration-150 group-hover:translate-x-0.5 group-hover:text-slate-500 motion-reduce:transform-none"
                    aria-hidden="true"
                  />
                </span>
              </button>
            </li>
            <li>
              <button
                type="button"
                class="group flex w-full cursor-pointer items-center justify-between border-none bg-transparent py-2.5 text-left focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
                @click="navigateTo('/papers')"
              >
                <span class="flex items-center gap-2.5 text-sm font-medium text-slate-800 transition-colors group-hover:text-brand-700">
                  <file-text :size="16" class="text-slate-400 transition-colors group-hover:text-brand-600" aria-hidden="true" />
                  <span>试卷管理</span>
                </span>
                <span class="flex items-center gap-1.5 text-sm text-slate-500 tabular-nums">
                  <strong class="font-semibold text-slate-900">
                    {{ stats ? formatNumber(stats.paperTotal) : '—' }}
                  </strong>
                  <span>份</span>
                  <chevron-right
                    :size="15"
                    class="text-slate-300 transition-transform duration-150 group-hover:translate-x-0.5 group-hover:text-slate-500 motion-reduce:transform-none"
                    aria-hidden="true"
                  />
                </span>
              </button>
            </li>
          </ul>
        </div>

        <!-- 分区 3：DeepSeek 余额（最底层安静收尾） -->
        <div class="shrink-0 border-t border-slate-100 px-5 py-4">
          <div class="flex items-center justify-between gap-2">
            <h2 class="text-[13px] font-medium text-slate-500">DeepSeek 余额</h2>
            <button
              type="button"
              aria-label="刷新余额"
              class="flex min-h-6 min-w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              :disabled="loadingBalance"
              @click="handleRefreshBalance"
            >
              <refresh-cw
                :size="13"
                :class="{ 'animate-spin motion-reduce:animate-none': loadingBalance }"
                aria-hidden="true"
              />
            </button>
          </div>

          <div v-if="balance" class="mt-2 flex items-baseline justify-between gap-2">
            <div class="flex items-baseline gap-1.5 tabular-nums">
              <span class="text-xl font-semibold tracking-tight text-slate-900">¥{{ balance.totalBalance }}</span>
              <span class="text-[13px] text-slate-400">{{ balance.currency }}</span>
            </div>
            <span class="text-[13px] text-slate-500 tabular-nums">
              赠金 ¥{{ balance.grantedBalance }} · 充值 ¥{{ balance.toppedUpBalance }}
            </span>
          </div>

          <p
            v-if="balanceNotice.alertText"
            class="mt-2 text-[13px] leading-relaxed"
            :class="balanceNotice.tone === 'error' ? 'text-red-600' : 'text-amber-700'"
          >
            {{ balanceNotice.alertText }}
          </p>

          <div class="mt-3 flex justify-end">
            <button
              type="button"
              class="inline-flex min-h-7 cursor-pointer items-center gap-1 rounded-md border-none bg-transparent px-1 text-[13px] font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              :class="
                balanceNotice.alertText
                  ? 'text-brand-600 hover:text-brand-700'
                  : 'text-slate-500 hover:text-slate-900'
              "
              @click="openApiKeySettings"
            >
              <span>{{ balance ? '管理 API Key' : '前往配置 API Key' }}</span>
              <chevron-right :size="14" aria-hidden="true" />
            </button>
          </div>
        </div>
      </aside>
    </div>

    <paper-upload v-model="paperUploadVisible" @success="handleUploadSuccess" />

    <!-- 历史动态分页抽屉（含 全部 / 试卷导入 / 自组试卷 分段筛选与原地操作） -->
    <el-drawer v-model="activityDrawerVisible" title="历史动态" size="460px">
      <div class="flex h-full flex-col">
        <div class="mb-4 flex items-center justify-between gap-2">
          <div role="group" aria-label="筛选动态类型" class="inline-flex rounded-lg bg-slate-100 p-0.5 text-[13px]">
            <button
              v-for="opt in CATEGORY_OPTIONS"
              :key="opt.value"
              type="button"
              :aria-pressed="activityCategory === opt.value"
              class="min-h-7 cursor-pointer rounded-md border-none px-3 py-1 font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-brand-600"
              :class="
                activityCategory === opt.value
                  ? 'bg-white text-slate-900 shadow-2xs'
                  : 'bg-transparent text-slate-500 hover:text-slate-800'
              "
              @click="handleCategoryChange(opt.value)"
            >
              {{ opt.label }}
            </button>
          </div>

          <span class="text-[13px] text-slate-400 tabular-nums">共 {{ formatNumber(drawerTotal) }} 条</span>
        </div>

        <div class="flex-1 overflow-y-auto pr-1">
          <div
            v-if="drawerLoading && drawerActivities.length === 0"
            class="flex h-40 items-center justify-center text-slate-400"
          >
            <loader2 :size="20" class="animate-spin motion-reduce:animate-none" aria-hidden="true" />
            <span class="sr-only">正在加载历史动态</span>
          </div>

          <div
            v-else-if="drawerActivities.length === 0"
            class="flex h-40 flex-col items-center justify-center text-[13px] text-slate-400"
          >
            暂无历史动态记录
          </div>

          <ul v-else role="list" class="m-0 list-none divide-y divide-slate-100 p-0">
            <li
              v-for="item in drawerActivities"
              :key="item.id"
              class="drawer-activity-row flex items-start gap-1 pr-1 transition-colors hover:bg-slate-50/80"
            >
              <button
                type="button"
                class="group flex min-w-0 flex-1 cursor-pointer items-start gap-3 border-none bg-transparent px-2 py-3.5 text-left focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600"
                @click="
                  () => {
                    activityDrawerVisible = false
                    handleActivityClick(item)
                  }
                "
              >
                <span class="mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center" aria-hidden="true">
                  <loader2
                    v-if="item.activityType === 'IMPORT_IN_PROGRESS'"
                    :size="14"
                    class="animate-spin text-amber-600 motion-reduce:animate-none"
                  />
                  <span
                    v-else-if="item.activityType === 'IMPORT_MD_READY'"
                    class="bg-brand-600 h-2 w-2 rounded-full"
                  />
                  <span
                    v-else-if="item.activityType === 'IMPORT_FAILED'"
                    class="h-2 w-2 rounded-full bg-red-500"
                  />
                  <file-pen-line
                    v-else-if="item.activityType === 'PAPER_CREATED'"
                    :size="15"
                    class="text-slate-400 group-hover:text-brand-600"
                  />
                  <file-text v-else :size="15" class="text-slate-400 group-hover:text-brand-600" />
                </span>

                <span class="min-w-0 flex-1">
                  <span class="line-clamp-2 block text-sm font-medium text-slate-900 group-hover:text-brand-700">
                    {{ formatActivitySubject(item) }}
                  </span>
                  <span class="mt-1 flex flex-wrap items-center gap-x-2 text-[13px] text-slate-500">
                    <span :class="getActivityTone(item.activityType).labelClass">{{ item.title }}</span>
                    <template v-if="isTeamView && item.actorNickname">
                      <span class="text-slate-300" aria-hidden="true">·</span>
                      <span>{{ item.actorNickname }}</span>
                    </template>
                    <span class="text-slate-300" aria-hidden="true">·</span>
                    <span class="tabular-nums">{{ formatRelativeTime(item.eventTime || item.createTime) }}</span>
                  </span>

                  <span v-if="item.activityType === 'IMPORT_IN_PROGRESS'" class="mt-2 flex items-center gap-2">
                    <progress
                      class="qf-progress h-1 flex-1"
                      max="100"
                      :value="Math.min(100, Math.max(5, item.importProgress || 0))"
                      :aria-label="`${formatActivitySubject(item)} 处理进度 ${item.importProgress ?? 0}%`"
                    />
                    <span class="w-8 text-right text-[13px] font-medium text-amber-700 tabular-nums" aria-hidden="true">
                      {{ item.importProgress ?? 0 }}%
                    </span>
                  </span>

                  <span
                    v-else-if="item.activityType === 'IMPORT_FAILED' && item.errorMessage"
                    class="mt-1 line-clamp-1 block text-[13px] text-red-600"
                  >
                    {{ item.errorMessage }}
                  </span>
                </span>
              </button>

              <!-- 抽屉内快捷操作（去校对 / 重试 / 删除导入记录） -->
              <div class="mt-3 flex shrink-0 items-center gap-1">
                <el-button
                  v-if="item.activityType === 'IMPORT_MD_READY' && item.bizId"
                  type="primary"
                  size="small"
                  link
                  :aria-label="`去校对 ${formatActivitySubject(item)}`"
                  @click="
                    () => {
                      activityDrawerVisible = false
                      handleOpenProofread(String(item.bizId))
                    }
                  "
                >
                  去校对
                </el-button>
                <el-button
                  v-else-if="item.activityType === 'IMPORT_FAILED' && item.bizId"
                  type="danger"
                  size="small"
                  link
                  :aria-label="`重试 ${formatActivitySubject(item)}`"
                  :loading="retryingJobIds.has(String(item.bizId))"
                  @click="handleRetryImport(item)"
                >
                  重试
                </el-button>
                <button
                  v-if="item.bizType === 'IMPORT_JOB' && item.bizId"
                  type="button"
                  :aria-label="`删除导入记录：${formatActivitySubject(item)}`"
                  class="drawer-delete-btn flex min-h-6 min-w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent p-1 text-slate-400 hover:bg-red-50 hover:text-red-500 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-red-500"
                  title="删除导入记录"
                  @click="handleDeleteImportRecord(item)"
                >
                  <trash2 :size="14" aria-hidden="true" />
                </button>
              </div>
            </li>
          </ul>

          <div v-if="drawerHasMore" class="pt-4 text-center">
            <el-button plain size="small" :loading="drawerLoading" @click="loadDrawerActivities(false)">
              加载更多
            </el-button>
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.primary-cta {
  transition:
    background-color 160ms cubic-bezier(0.22, 1, 0.36, 1),
    transform 160ms cubic-bezier(0.22, 1, 0.36, 1);
}

.dropzone-btn {
  transition:
    border-color 160ms cubic-bezier(0.22, 1, 0.36, 1),
    background-color 160ms cubic-bezier(0.22, 1, 0.36, 1);
}

.text-link {
  transition: color 160ms cubic-bezier(0.22, 1, 0.36, 1);
}

/* 原生 <progress> 自定义样式：独立拆分 -webkit- 与 -moz- 伪元素 */
.qf-progress {
  --progress-bar-radius: 9999px;
  --progress-bar-track: #e2e8f0;
  --progress-bar-fill: #f59e0b;
  appearance: none;
  display: block;
  border: 0 solid;
  border-radius: var(--progress-bar-radius);
  background: var(--progress-bar-track);
  overflow: clip;
}

.qf-progress::-webkit-progress-bar {
  background: transparent;
}

.qf-progress::-webkit-progress-value {
  background: var(--progress-bar-fill);
  border-radius: var(--progress-bar-radius);
  transition: inline-size 220ms cubic-bezier(0.22, 1, 0.36, 1);
}

.qf-progress::-moz-progress-bar {
  background: var(--progress-bar-fill);
  border-radius: var(--progress-bar-radius);
  transition: inline-size 220ms cubic-bezier(0.22, 1, 0.36, 1);
}

.drawer-delete-btn {
  opacity: 0;
  transition:
    opacity 150ms cubic-bezier(0.22, 1, 0.36, 1),
    color 150ms cubic-bezier(0.22, 1, 0.36, 1),
    background-color 150ms cubic-bezier(0.22, 1, 0.36, 1);
}

.drawer-activity-row:hover .drawer-delete-btn,
.drawer-activity-row:focus-within .drawer-delete-btn {
  opacity: 1;
}

@media (hover: none) {
  .drawer-delete-btn {
    opacity: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .primary-cta,
  .dropzone-btn,
  .text-link,
  .drawer-delete-btn,
  .qf-progress::-webkit-progress-value,
  .qf-progress::-moz-progress-bar {
    transition: none;
  }
}
</style>
