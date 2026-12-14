<script setup lang="ts">
import {
  AlertCircle,
  Ban,
  CheckCircle2,
  Clock,
  FileSearch,
  RefreshCw,
  Trash2,
  UploadCloud,
} from 'lucide-vue-next'
import PageEmptyState from '@/components/common/PageEmptyState.vue'
import ImportProofreadDialog from './ImportProofreadDialog.vue'
import { cancelImportJob, deleteImportJob, listImportJobs } from '@/api/import-job'
import { useNotificationStore } from '@/stores/notification'
import type { ImportJob, ImportJobStatus as ImportJobStatusType } from '@/types/import-job'
import { ImportJobStatus } from '@/enums/modules/paper'

defineOptions({
  name: 'ImportJobDrawer',
})

const props = defineProps<{
  modelValue: boolean
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'pendingCountChange', count: number): void
  (e: 'paperGenerated'): void
  (e: 'openUpload'): void
}>()

const notificationStore = useNotificationStore()
const loadingList = ref(false)
const jobs = ref<ImportJob[]>([])
const statusFilter = ref<ImportJobStatusType | ''>('')
const pendingCount = ref(0)

const proofreadVisible = ref(false)
const activeProofreadJobId = ref('')

let pollTimer: number | null = null

const ATTENTION_STATUSES = new Set<ImportJobStatusType>([
  'PENDING',
  'PARSING_MD',
  'MD_REVIEW',
  'AI_STRUCTURING',
  'FAILED',
])
const IN_PROGRESS_STATUSES = new Set<ImportJobStatusType>(['PENDING', 'PARSING_MD', 'AI_STRUCTURING'])

const hasInProgressJobs = computed(() => jobs.value.some((job) => IN_PROGRESS_STATUSES.has(job.status)))

const getJobStatusClass = (status?: ImportJobStatusType) => {
  switch (status) {
    case 'COMPLETED':
      return 'text-green-700'
    case 'MD_REVIEW':
      return 'text-brand-600'
    case 'PARSING_MD':
    case 'AI_STRUCTURING':
      return 'text-amber-600'
    case 'FAILED':
      return 'text-red-600'
    default:
      return 'text-slate-500'
  }
}

const getJobStatusDotClass = (status?: ImportJobStatusType) => {
  switch (status) {
    case 'MD_REVIEW':
      return 'bg-brand-500'
    case 'PARSING_MD':
    case 'AI_STRUCTURING':
      return 'bg-amber-500'
    case 'FAILED':
      return 'bg-red-500'
    default:
      return 'bg-slate-400'
  }
}

const getJobStatusText = (job: ImportJob) => {
  if (job.status === 'COMPLETED') {
    return job.generatedPaperId ? `已生成试卷 #${job.generatedPaperId}` : '已完成'
  }
  if (job.status === 'MD_REVIEW') {
    return '待校对拆题'
  }
  if (job.status === 'FAILED') {
    return '处理失败'
  }
  return ImportJobStatus.Map[job.status]?.label || job.status
}

const countAttentionJobs = (list: ImportJob[]) =>
  list.filter((job) => ATTENTION_STATUSES.has(job.status)).length

const updatePendingCount = (count: number) => {
  pendingCount.value = count
  emit('pendingCountChange', count)
}

const stopPolling = () => {
  if (pollTimer !== null) {
    window.clearInterval(pollTimer)
    pollTimer = null
  }
}

const startPollingIfNeeded = () => {
  stopPolling()
  // SSE 已连通时由服务端实时推送驱动，仅在断线时降级为 5 秒轮询兜底
  if (!props.modelValue || !hasInProgressJobs.value || notificationStore.connected) return
  pollTimer = window.setInterval(() => {
    void loadJobList(true)
  }, 5000)
}

watch(
  () => notificationStore.connected,
  () => {
    startPollingIfNeeded()
  },
)

watch(
  () => notificationStore.importJobEventSeq,
  () => {
    const payload = notificationStore.latestImportJobEvent
    if (!payload) return

    const existing = jobs.value.find((item) => item.id === payload.id)
    const wasInProgress = existing ? IN_PROGRESS_STATUSES.has(existing.status) : false
    if (existing) {
      existing.status = payload.status
      existing.progress = payload.progress
      existing.errorMessage = payload.errorMessage || undefined
      existing.generatedPaperId = payload.generatedPaperId || undefined
      if (payload.updateTime) {
        existing.updateTime = payload.updateTime
      }
      if (wasInProgress && payload.status === 'COMPLETED') {
        emit('paperGenerated')
      }
      if (wasInProgress && !IN_PROGRESS_STATUSES.has(payload.status) && props.modelValue) {
        void loadJobList(true)
      }
    } else if (props.modelValue) {
      void loadJobList(true)
    }
  },
)

/**
 * 加载导入任务列表与待关注计数
 * @param silent 是否静默刷新（不展示 loading 遮罩）
 */
const loadJobList = async (silent = false) => {
  if (!silent) {
    loadingList.value = true
  }

  const prevInProgressIds = new Set(
    jobs.value.filter((item) => IN_PROGRESS_STATUSES.has(item.status)).map((item) => item.id),
  )

  try {
    const activeFilter = statusFilter.value || ''
    const [filteredRes, fullRes] = await Promise.all([
      listImportJobs({
        page: 0,
        size: 30,
        sort: 'createTime,desc',
        status: activeFilter,
      }),
      activeFilter
        ? listImportJobs({
            page: 0,
            size: 30,
            sort: 'createTime,desc',
          })
        : Promise.resolve(null),
    ])

    const nextJobs = filteredRes.content ?? []
    jobs.value = nextJobs

    // 检测是否有进行中任务在轮询期间完成拆题并生成试卷
    const hasNewlyCompleted = nextJobs.some(
      (item) => prevInProgressIds.has(item.id) && item.status === 'COMPLETED',
    )
    if (hasNewlyCompleted) {
      emit('paperGenerated')
    }

    const summaryList = fullRes ? (fullRes.content ?? []) : nextJobs
    updatePendingCount(countAttentionJobs(summaryList))

    startPollingIfNeeded()
  } catch {
    if (!silent) {
      jobs.value = []
    }
    stopPolling()
  } finally {
    if (!silent) {
      loadingList.value = false
    }
  }
}

const handleFilterChange = () => {
  void loadJobList()
}

const handleResetFilter = () => {
  statusFilter.value = ''
  void loadJobList()
}

const openProofread = (jobId: string) => {
  activeProofreadJobId.value = jobId
  proofreadVisible.value = true
}

const handleOpenUpload = () => {
  emit('update:modelValue', false)
  emit('openUpload')
}

const handleJobUpdated = (updated: ImportJob) => {
  const index = jobs.value.findIndex((item) => item.id === updated.id)
  if (index > -1) {
    jobs.value[index] = updated
  }
  void loadJobList(true)
}

const handleProofreadCompleted = () => {
  void loadJobList(true)
  emit('paperGenerated')
}

const handleJobDeleted = () => {
  void loadJobList(true)
}

const handleCancelJob = async (job: ImportJob) => {
  try {
    await ElMessageBox.confirm(
      `确定要取消「${job.fileName || `导入任务 #${job.id}`}」吗？取消后任务将转为失败状态，可随时重试或删除。`,
      '取消导入任务',
      {
        confirmButtonText: '确认取消',
        cancelButtonText: '继续等待',
        type: 'warning',
      },
    )
  } catch {
    return
  }

  try {
    await cancelImportJob(job.id)
    ElMessage.success('已取消导入任务')
    await loadJobList(true)
  } catch (error) {
    console.error('取消导入任务失败:', error)
  }
}

const handleDeleteJob = async (job: ImportJob) => {
  let detailTip = `确定删除导入记录「${job.fileName || `导入任务 #${job.id}`}」吗？`
  if (job.generatedPaperId) {
    detailTip += '（仅移除导入记录，已生成的试卷不会受影响）'
  } else if (IN_PROGRESS_STATUSES.has(job.status)) {
    detailTip += '（将中止追踪并移除该任务记录）'
  }

  try {
    await ElMessageBox.confirm(detailTip, '删除导入记录', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }

  try {
    await deleteImportJob(job.id)
    ElMessage.success('导入记录已删除')
    await loadJobList(true)
  } catch (error) {
    console.error('删除导入记录失败:', error)
  }
}

const handleDrawerClose = () => {
  stopPolling()
  if (props.modelValue) {
    emit('update:modelValue', false)
  }
}

const getActionLabel = (status: ImportJobStatusType) => {
  if (status === 'MD_REVIEW') return '立即校对'
  if (status === 'FAILED') return '查看 / 重试'
  return '校对 / 查看'
}

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      void loadJobList()
    } else {
      stopPolling()
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  stopPolling()
})

defineExpose({
  refresh: () => loadJobList(),
})
</script>

<template>
  <el-drawer
    :model-value="modelValue"
    size="min(460px, 92vw)"
    direction="rtl"
    class="import-job-drawer"
    header-class="mb-0! border-b border-slate-100 px-5! py-4!"
    body-class="flex! flex-col! overflow-hidden! p-4!"
    @close="handleDrawerClose"
  >
    <template #header>
      <div class="flex items-center gap-2.5">
        <span class="text-base font-bold text-slate-800">导入记录</span>
        <el-tag v-if="pendingCount > 0" size="small" type="warning" effect="light" round class="tabular-nums">
          {{ pendingCount }} 项待关注
        </el-tag>
      </div>
    </template>

    <div class="flex min-h-0 flex-1 flex-col gap-3">
      <!-- 顶部筛选与快捷操作条 -->
      <div class="flex shrink-0 items-center gap-2">
        <el-select
          v-model="statusFilter"
          placeholder="按状态筛选"
          clearable
          :empty-values="[null, undefined]"
          :value-on-clear="''"
          class="min-w-0 flex-1"
          @change="handleFilterChange"
        >
          <el-option label="全部任务状态" value="" />
          <el-option
            v-for="item in ImportJobStatus.Options"
            :key="item.uid"
            :label="item.label"
            :value="item.value"
          />
        </el-select>

        <el-button type="primary" plain class="h-[38px]! shrink-0 py-0!" @click="handleOpenUpload">
          <span class="flex items-center gap-1.5"><upload-cloud :size="15" aria-hidden="true" /> 上传试卷</span>
        </el-button>

        <el-button
          circle
          plain
          :loading="loadingList"
          class="h-[38px]! w-[38px]! shrink-0 p-0!"
          title="刷新导入记录"
          aria-label="刷新导入记录"
          @click="void loadJobList()"
        >
          <refresh-cw :size="15" aria-hidden="true" />
        </el-button>
      </div>

      <!-- 导入任务卡片列表 -->
      <div v-loading="loadingList" class="min-h-0 flex-1 space-y-2.5 overflow-y-auto pr-1">
        <div
          v-for="job in jobs"
          :key="job.id"
          role="button"
          tabindex="0"
          class="group cursor-pointer rounded-xl border border-slate-200 bg-white p-3.5 shadow-2xs transition-all hover:border-brand-300 hover:bg-slate-50/50 focus-visible:outline-2 focus-visible:outline-brand-500"
          @click="openProofread(job.id)"
          @keydown.enter.prevent="openProofread(job.id)"
          @keydown.space.prevent="openProofread(job.id)"
        >
          <div class="flex items-center justify-between gap-2.5">
            <div class="min-w-0 flex-1 truncate text-sm font-bold text-slate-800" :title="job.fileName || `导入任务 #${job.id}`">
              {{ job.fileName || `导入任务 #${job.id}` }}
            </div>
            <span v-if="job.createTime" class="shrink-0 text-xs text-slate-400 tabular-nums">
              {{ $formatDateTime(job.createTime, 'MM-DD HH:mm') }}
            </span>
          </div>

          <!-- 进行中进度条 -->
          <el-progress
            v-if="IN_PROGRESS_STATUSES.has(job.status)"
            :percentage="job.progress ?? 0"
            :stroke-width="5"
            class="mt-2.5"
          />

          <!-- 失败提示 -->
          <div
            v-if="job.status === 'FAILED'"
            class="mt-2.5 flex items-start gap-1.5 rounded-lg border border-red-200 bg-red-50/80 px-2.5 py-1.5 text-xs text-red-700"
          >
            <alert-circle :size="14" class="mt-0.5 shrink-0 text-red-500" aria-hidden="true" />
            <span class="line-clamp-2 break-all">
              {{ job.errorMessage || '任务处理失败，点击查看详情并重试' }}
            </span>
          </div>

          <!-- 卡片底部状态与操作 -->
          <div class="mt-2.5 flex items-center justify-between gap-2 border-t border-slate-100 pt-2 text-xs">
            <div class="min-w-0 flex-1 truncate">
              <span
                class="inline-flex items-center gap-1.5 font-medium"
                :class="getJobStatusClass(job.status)"
              >
                <check-circle2 v-if="job.status === 'COMPLETED'" :size="13" aria-hidden="true" />
                <span
                  v-else
                  class="h-1.5 w-1.5 shrink-0 rounded-full"
                  :class="getJobStatusDotClass(job.status)"
                  aria-hidden="true"
                />
                {{ getJobStatusText(job) }}
              </span>
            </div>

            <div class="flex shrink-0 items-center gap-2">
              <el-button
                v-if="IN_PROGRESS_STATUSES.has(job.status)"
                size="small"
                type="warning"
                link
                @click.stop="void handleCancelJob(job)"
              >
                <span class="flex items-center gap-1">
                  <ban :size="13" aria-hidden="true" />
                  取消
                </span>
              </el-button>

              <el-button size="small" type="primary" link @click.stop="openProofread(job.id)">
                <span class="flex items-center gap-1">
                  <file-search :size="13" aria-hidden="true" />
                  {{ getActionLabel(job.status) }}
                </span>
              </el-button>

              <el-button size="small" type="danger" link @click.stop="void handleDeleteJob(job)">
                <span class="flex items-center gap-1">
                  <trash2 :size="13" aria-hidden="true" />
                  删除
                </span>
              </el-button>
            </div>
          </div>
        </div>

        <!-- 空列表状态 -->
        <page-empty-state
          v-if="!loadingList && jobs.length === 0"
          :icon="Clock"
          :title="statusFilter ? '当前筛选下暂无导入记录' : '暂无导入任务'"
          :description="
            statusFilter
              ? '可尝试切换其他状态筛选条件或查看全部任务'
              : '上传 PDF 或 Word (.docx) 试卷后，可在此追踪进度并进入人工校对'
          "
        >
          <template #actions>
            <el-button v-if="statusFilter" plain size="small" @click="handleResetFilter">查看全部状态</el-button>
            <el-button type="primary" size="small" @click="handleOpenUpload">
              <span class="flex items-center gap-1"><upload-cloud :size="14" aria-hidden="true" /> 上传试卷</span>
            </el-button>
          </template>
        </page-empty-state>
      </div>
    </div>
  </el-drawer>

  <import-proofread-dialog
    v-model="proofreadVisible"
    :job-id="activeProofreadJobId"
    @updated="handleJobUpdated"
    @completed="handleProofreadCompleted"
    @deleted="handleJobDeleted"
  />
</template>
