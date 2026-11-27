<script setup lang="ts">
import {
  Save,
  Sparkles,
  RefreshCw,
  AlertCircle,
  ArrowRight,
  UploadCloud,
  FileCheck2,
  Clock,
  CheckCircle2,
} from 'lucide-vue-next'
import MarkdownEditor from '@/components/markdown/MarkdownEditor.vue'
import PaperUpload from '@/views/paper/PaperUpload.vue'
import {
  getImportJob,
  listImportJobs,
  retryImportJob,
  saveImportJobMarkdown,
  triggerImportStructuring,
} from '@/api/import-job'
import type { ImportJob } from '@/types/import-job'
import { ImportJobStatus } from '@/enums/modules/paper'

defineOptions({
  name: 'ImportProofreadPane',
})

const props = defineProps<{
  jobId: string
}>()

const emit = defineEmits<{
  (e: 'selectJob', jobId: string): void
  (e: 'openCompose', paperId: string): void
}>()

const content = ref('')
const loadingJob = ref(false)
const loadingList = ref(false)
const saving = ref(false)
const structuring = ref(false)
const retrying = ref(false)
const uploadVisible = ref(false)

const jobs = ref<ImportJob[]>([])
const statusFilter = ref<string>('')
const importJob = ref<ImportJob | null>(null)
let pollTimer: number | null = null

const isDemoMode = computed(() => !props.jobId)

const isBusyStatus = computed(() => {
  const status = importJob.value?.status
  return status === 'PENDING' || status === 'PARSING_MD' || status === 'AI_STRUCTURING'
})

const getJobTagType = (status?: string) => {
  const color = status ? ImportJobStatus.Map[status]?.color : undefined
  if (color === 'info' || color === 'warning' || color === 'primary' || color === 'success' || color === 'danger') {
    return color
  }
  return 'info'
}

const stopPolling = () => {
  if (pollTimer !== null) {
    window.clearInterval(pollTimer)
    pollTimer = null
  }
}

const startPollingIfNeeded = () => {
  stopPolling()
  if (!props.jobId || !isBusyStatus.value) return
  pollTimer = window.setInterval(() => {
    void refreshActiveJobSilently()
  }, 3000)
}

/**
 * 加载左侧导入任务列表
 */
const loadJobList = async () => {
  loadingList.value = true
  try {
    const res = await listImportJobs({
      page: 0,
      size: 30,
      sort: 'createTime,desc',
      status: (statusFilter.value as ImportJob['status']) || '',
    })
    jobs.value = res.content ?? []
  } catch {
    jobs.value = []
  } finally {
    loadingList.value = false
  }
}

/**
 * 加载本地演示 Markdown 草稿
 */
const loadDemoDraft = async () => {
  importJob.value = null
  stopPolling()
  loadingJob.value = true
  try {
    const res = await fetch('/ui/1.md')
    content.value = res.ok ? await res.text() : ''
  } catch {
    content.value = ''
    ElMessage.warning('加载本地演示草稿失败')
  } finally {
    loadingJob.value = false
  }
}

/**
 * 加载选中导入任务详情
 */
const loadImportJob = async (id: string) => {
  loadingJob.value = true
  try {
    const job = await getImportJob(id)
    importJob.value = job
    content.value = job.editedMarkdown || job.rawMarkdown || ''
    startPollingIfNeeded()
  } catch {
    ElMessage.error('加载导入任务失败，请稍后重试')
    stopPolling()
  } finally {
    loadingJob.value = false
  }
}

/**
 * 后台静默刷新任务进度（避免覆盖用户正在校对中的编辑内容）
 */
const refreshActiveJobSilently = async () => {
  if (!props.jobId) return
  try {
    const latest = await getImportJob(props.jobId)
    const prevStatus = importJob.value?.status
    importJob.value = latest
    // 当状态刚从转换中进入待校对时，自动载入解析出的 Markdown
    if (prevStatus !== latest.status && latest.status === 'MD_REVIEW' && !content.value.trim()) {
      content.value = latest.editedMarkdown || latest.rawMarkdown || ''
    }
    const idx = jobs.value.findIndex((item) => item.id === latest.id)
    if (idx > -1) {
      jobs.value[idx] = latest
    }
    if (latest.status !== 'PENDING' && latest.status !== 'PARSING_MD' && latest.status !== 'AI_STRUCTURING') {
      stopPolling()
      if (latest.status === 'COMPLETED') {
        ElMessage.success('AI 结构化拆题已完成并入库')
      }
    }
  } catch {
    stopPolling()
  }
}

const initPane = async () => {
  if (props.jobId) {
    await loadImportJob(props.jobId)
  } else {
    await loadDemoDraft()
  }
}

/**
 * 保存校对稿
 */
const handleSave = async () => {
  if (!props.jobId) {
    ElMessage.info('当前为本地演示模式，请先上传试卷或从左侧选择导入任务')
    return
  }
  if (!content.value.trim()) {
    ElMessage.warning('Markdown 内容不能为空')
    return
  }

  saving.value = true
  try {
    const updated = await saveImportJobMarkdown(props.jobId, content.value)
    importJob.value = updated
    ElMessage.success('校对稿已保存')
    await loadJobList()
  } catch (error) {
    console.error('保存校对稿失败:', error)
  } finally {
    saving.value = false
  }
}

/**
 * 先保存校对稿，再触发 AI 结构化拆题入库
 */
const handleStructuring = async () => {
  if (!props.jobId) {
    ElMessage.warning('本地演示模式暂不支持 AI 结构化入库，请先上传试卷创建导入任务')
    return
  }
  if (!content.value.trim()) {
    ElMessage.warning('请先确保校对稿内容不为空')
    return
  }

  structuring.value = true
  try {
    const saved = await saveImportJobMarkdown(props.jobId, content.value)
    importJob.value = saved
    const structured = await triggerImportStructuring(props.jobId)
    importJob.value = structured
    startPollingIfNeeded()
    await loadJobList()
    if (structured.status === 'COMPLETED') {
      ElMessage.success('AI 结构化拆题与多维标注已完成')
    } else {
      ElMessage.success('已提交 AI 结构化拆题与多维标注任务')
    }
  } catch (error) {
    console.error('触发 AI 结构化拆题失败:', error)
  } finally {
    structuring.value = false
  }
}

/**
 * 重试失败的导入任务
 */
const handleRetry = async () => {
  if (!props.jobId) return
  retrying.value = true
  try {
    const retried = await retryImportJob(props.jobId)
    importJob.value = retried
    startPollingIfNeeded()
    await loadJobList()
    ElMessage.success('已重新提交处理任务')
  } catch (error) {
    console.error('重试导入任务失败:', error)
  } finally {
    retrying.value = false
  }
}

const handleSelectJob = (job: ImportJob) => {
  emit('selectJob', job.id)
}

const handleUploadSuccess = async () => {
  await loadJobList()
}

watch(
  () => props.jobId,
  () => {
    void initPane()
  },
)

onMounted(async () => {
  await Promise.all([loadJobList(), initPane()])
})

onBeforeUnmount(() => {
  stopPolling()
})
</script>

<template>
  <div class="flex flex-col gap-4 lg:h-[calc(100dvh-192px)] lg:min-h-[460px] lg:flex-row">
    <!-- 左侧导入任务列表 -->
    <aside class="flex w-full shrink-0 flex-col rounded-2xl border border-slate-200 bg-white p-4 shadow-2xs lg:h-full lg:min-h-0 lg:w-80">
      <div class="mb-3 flex items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <h3 class="text-sm font-bold text-slate-800">导入任务队列</h3>
          <el-tag size="small" type="info" round>{{ jobs.length }}</el-tag>
        </div>
        <div class="flex items-center gap-1">
          <el-button size="small" type="primary" plain @click="uploadVisible = true">
            <span class="flex items-center gap-1"><upload-cloud :size="13" /> 上传</span>
          </el-button>
          <el-button size="small" circle plain :loading="loadingList" title="刷新任务列表" @click="loadJobList">
            <refresh-cw :size="13" />
          </el-button>
        </div>
      </div>

      <el-select
        v-model="statusFilter"
        size="small"
        placeholder="按状态筛选"
        clearable
        class="mb-3 w-full"
        @change="loadJobList"
      >
        <el-option label="全部任务状态" value="" />
        <el-option
          v-for="item in ImportJobStatus.Options"
          :key="item.uid"
          :label="item.label"
          :value="item.value"
        />
      </el-select>

      <div v-loading="loadingList" class="max-h-72 min-h-0 flex-1 space-y-2.5 overflow-y-auto pr-1 lg:max-h-none">
        <div
          v-for="job in jobs"
          :key="job.id"
          class="cursor-pointer rounded-xl border p-3 transition-all"
          :class="
            job.id === props.jobId
              ? 'border-brand-500 bg-brand-50/60 shadow-xs'
              : 'border-slate-100 bg-slate-50/60 hover:border-slate-300 hover:bg-white'
          "
          @click="handleSelectJob(job)"
        >
          <div class="mb-1.5 flex items-start justify-between gap-2">
            <div class="min-w-0 flex-1">
              <div class="truncate text-xs font-bold text-slate-800" :title="job.fileName || `任务 #${job.id}`">
                {{ job.fileName || `导入任务 #${job.id}` }}
              </div>
              <div class="mt-0.5 flex items-center gap-1.5 text-[11px] text-slate-500 tabular-nums">
                <span>{{ job.fileType }}</span>
                <span v-if="job.createTime">· {{ $formatDateTime(job.createTime, 'MM-DD HH:mm') }}</span>
              </div>
            </div>
            <el-tag size="small" :type="getJobTagType(job.status)" effect="light" disable-transitions>
              {{ $formatEnumLabel(ImportJobStatus.Map, job.status) }}
            </el-tag>
          </div>

          <el-progress
            v-if="job.status === 'PENDING' || job.status === 'PARSING_MD' || job.status === 'AI_STRUCTURING'"
            :percentage="job.progress ?? 0"
            :stroke-width="5"
            class="mt-2"
          />

          <div
            v-if="job.status === 'COMPLETED' && job.generatedPaperId"
            class="mt-2 flex items-center justify-between border-t border-slate-200/70 pt-2 text-[11px]"
          >
            <span class="flex items-center gap-1 text-green-700">
              <check-circle2 :size="12" /> 已生成试卷 #{{ job.generatedPaperId }}
            </span>
            <button
              type="button"
              class="text-brand-600 flex cursor-pointer items-center gap-0.5 border-none bg-transparent p-0 font-medium hover:underline"
              @click.stop="emit('openCompose', job.generatedPaperId!)"
            >
              <span>去组卷</span>
              <arrow-right :size="11" />
            </button>
          </div>
        </div>

        <div
          v-if="!loadingList && jobs.length === 0"
          class="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 py-12 text-center text-xs text-slate-500"
        >
          <clock :size="24" class="mb-2 opacity-40" />
          <p>暂无导入任务</p>
          <el-button link type="primary" size="small" class="mt-1" @click="uploadVisible = true">
            立即上传试卷
          </el-button>
        </div>
      </div>
    </aside>

    <!-- 右侧 Markdown 校对工作区 -->
    <section class="flex min-h-0 min-w-0 flex-1 flex-col gap-3">
      <!-- 操作头部 -->
      <div class="flex shrink-0 flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white px-4 py-3 shadow-2xs">
        <div class="flex flex-wrap items-center gap-2.5">
          <el-tag v-if="isDemoMode" type="info" effect="plain" round>本地演示草稿模式</el-tag>
          <template v-else-if="importJob">
            <el-tag :type="getJobTagType(importJob.status)" effect="light" round>
              {{ $formatEnumLabel(ImportJobStatus.Map, importJob.status) }}
              <span v-if="isBusyStatus && importJob.progress > 0">（{{ importJob.progress }}%）</span>
            </el-tag>
            <span class="text-sm font-semibold text-slate-700">
              {{ importJob.fileName || `导入任务 #${importJob.id}` }}
            </span>
          </template>
        </div>

        <div class="flex flex-wrap items-center gap-2">
          <el-button
            v-if="!isDemoMode"
            size="small"
            plain
            :loading="loadingJob"
            @click="loadImportJob(props.jobId)"
          >
            <span class="flex items-center gap-1"><refresh-cw :size="14" /> 刷新</span>
          </el-button>

          <el-button
            v-if="importJob?.status === 'FAILED'"
            size="small"
            type="warning"
            plain
            :loading="retrying"
            @click="handleRetry"
          >
            重试任务
          </el-button>

          <el-button
            size="small"
            plain
            :loading="saving"
            :disabled="loadingJob || structuring || isBusyStatus"
            @click="handleSave"
          >
            <span class="flex items-center gap-1"><save :size="14" /> 保存校对稿</span>
          </el-button>

          <el-button
            size="small"
            type="primary"
            :loading="structuring"
            :disabled="isDemoMode || loadingJob || saving || isBusyStatus"
            @click="handleStructuring"
          >
            <span class="flex items-center gap-1"><sparkles :size="14" /> AI 结构化拆题并入库</span>
          </el-button>

          <el-button
            v-if="importJob?.generatedPaperId"
            size="small"
            type="success"
            @click="emit('openCompose', importJob.generatedPaperId)"
          >
            <span class="flex items-center gap-1">
              <file-check2 :size="14" /> 进入细目表组卷 <arrow-right :size="13" />
            </span>
          </el-button>
        </div>
      </div>

      <!-- 失败提示 -->
      <div
        v-if="importJob?.status === 'FAILED' && importJob.errorMessage"
        class="flex shrink-0 items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-2.5 text-sm text-red-700"
      >
        <alert-circle :size="16" class="shrink-0 text-red-500" />
        <span>任务执行失败：{{ importJob.errorMessage }}</span>
      </div>

      <!-- 编辑器区域 -->
      <div v-loading="loadingJob" class="h-[520px] min-h-0 lg:h-auto lg:flex-1">
        <markdown-editor
          v-model="content"
          :title="importJob?.fileName ? `${importJob.fileName} - Markdown 人工校对` : 'Markdown 校对编辑器'"
        />
      </div>
    </section>

    <paper-upload v-model="uploadVisible" @success="handleUploadSuccess" />
  </div>
</template>
