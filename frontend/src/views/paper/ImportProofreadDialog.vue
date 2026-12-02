<script setup lang="ts">
import { useRouter } from 'vue-router'
import {
  Save,
  Sparkles,
  RefreshCw,
  AlertCircle,
  ArrowRight,
  Ban,
  FileCheck2,
  FileText,
  Loader2,
  RotateCcw,
  Trash2,
  X,
} from 'lucide-vue-next'
import MarkdownEditor from '@/components/markdown/MarkdownEditor.vue'
import {
  cancelImportJob,
  deleteImportJob,
  getImportJob,
  retryImportJob,
  saveImportJobMarkdown,
  triggerImportStructuring,
} from '@/api/import-job'
import type { ImportJob, ImportJobStatus as ImportJobStatusType } from '@/types/import-job'
import { ImportJobStatus } from '@/enums/modules/paper'

defineOptions({
  name: 'ImportProofreadDialog',
})

const props = defineProps<{
  modelValue: boolean
  jobId: string
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'updated', job: ImportJob): void
  (e: 'completed', paperId?: string): void
  (e: 'deleted', jobId: string): void
}>()

const router = useRouter()

const content = ref('')
const hasUserEdited = ref(false)
const loadingJob = ref(false)
const saving = ref(false)
const structuring = ref(false)
const retrying = ref(false)
const cancelling = ref(false)
const deleting = ref(false)
const importJob = ref<ImportJob | null>(null)

let pollTimer: number | null = null
let requestSerial = 0

const BUSY_STATUSES = new Set<ImportJobStatusType>(['PENDING', 'PARSING_MD', 'AI_STRUCTURING'])
const PARSING_STATUSES = new Set<ImportJobStatusType>(['PENDING', 'PARSING_MD'])

const isBusyStatus = computed(() => {
  const status = importJob.value?.status
  return Boolean(status && BUSY_STATUSES.has(status))
})

const isParsingWaiting = computed(() => {
  const job = importJob.value
  if (!job || !PARSING_STATUSES.has(job.status)) return false
  const serverMarkdown = (job.editedMarkdown || job.rawMarkdown || '').trim()
  return !serverMarkdown && !content.value.trim()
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
  if (!props.modelValue || !props.jobId || !isBusyStatus.value) return
  pollTimer = window.setInterval(() => {
    void refreshActiveJobSilently()
  }, 3000)
}

const resetState = () => {
  stopPolling()
  requestSerial++
  importJob.value = null
  content.value = ''
  hasUserEdited.value = false
  loadingJob.value = false
  saving.value = false
  structuring.value = false
  retrying.value = false
  cancelling.value = false
  deleting.value = false
}

const handleContentChange = (value: string) => {
  content.value = value
  hasUserEdited.value = true
}

/**
 * 加载导入任务详情
 */
const loadImportJob = async (id: string) => {
  if (!id) return
  const currentSerial = ++requestSerial
  loadingJob.value = true
  try {
    const job = await getImportJob(id)
    if (currentSerial !== requestSerial || !props.modelValue || props.jobId !== id) return

    importJob.value = job
    content.value = job.editedMarkdown || job.rawMarkdown || ''
    hasUserEdited.value = false
    startPollingIfNeeded()
  } catch {
    if (currentSerial !== requestSerial) return
    ElMessage.error('加载导入任务失败，请稍后重试')
    stopPolling()
  } finally {
    if (currentSerial === requestSerial) {
      loadingJob.value = false
    }
  }
}

/**
 * 3 秒后台静默轮询刷新任务进度（避免覆盖用户正在校对中的编辑内容）
 */
const refreshActiveJobSilently = async () => {
  const targetId = props.jobId
  if (!props.modelValue || !targetId) {
    stopPolling()
    return
  }

  const currentSerial = requestSerial
  try {
    const latest = await getImportJob(targetId)
    if (currentSerial !== requestSerial || !props.modelValue || props.jobId !== targetId) return

    const prevStatus = importJob.value?.status
    importJob.value = latest

    // 当状态刚从转换中进入待校对且尚未有用户改动/内容为空时，自动载入解析出的 Markdown
    if (
      prevStatus !== latest.status &&
      latest.status === 'MD_REVIEW' &&
      (!hasUserEdited.value || !content.value.trim())
    ) {
      content.value = latest.editedMarkdown || latest.rawMarkdown || ''
      hasUserEdited.value = false
    }

    if (!BUSY_STATUSES.has(latest.status)) {
      stopPolling()
      emit('updated', latest)

      if (prevStatus && prevStatus !== latest.status) {
        if (latest.status === 'MD_REVIEW' && PARSING_STATUSES.has(prevStatus)) {
          ElMessage.success('文档解析完成，请校对后提交 AI 结构化拆题')
        } else if (latest.status === 'COMPLETED') {
          ElMessage.success('AI 结构化拆题已完成并入库')
          emit('completed', latest.generatedPaperId ?? undefined)
        } else if (latest.status === 'FAILED') {
          ElMessage.error(latest.errorMessage || '任务处理失败，请查看原因后重试')
        }
      }
    }
  } catch {
    stopPolling()
  }
}

/**
 * 保存校对稿
 */
const handleSave = async () => {
  if (!props.jobId) return
  if (!content.value.trim()) {
    ElMessage.warning('Markdown 内容不能为空')
    return
  }

  saving.value = true
  try {
    const updated = await saveImportJobMarkdown(props.jobId, content.value)
    importJob.value = updated
    hasUserEdited.value = false
    ElMessage.success('校对稿已保存')
    emit('updated', updated)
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
  if (!props.jobId) return
  if (!content.value.trim()) {
    ElMessage.warning('请先确保校对稿内容不为空')
    return
  }

  structuring.value = true
  try {
    const saved = await saveImportJobMarkdown(props.jobId, content.value)
    importJob.value = saved
    hasUserEdited.value = false

    const structured = await triggerImportStructuring(props.jobId)
    importJob.value = structured
    emit('updated', structured)
    startPollingIfNeeded()

    if (structured.status === 'COMPLETED') {
      ElMessage.success('AI 结构化拆题与多维标注已完成')
      emit('completed', structured.generatedPaperId ?? undefined)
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
    emit('updated', retried)
    startPollingIfNeeded()
    ElMessage.success('已重新提交处理任务')
  } catch (error) {
    console.error('重试导入任务失败:', error)
  } finally {
    retrying.value = false
  }
}

/**
 * 手动取消进行中的导入任务
 */
const handleCancel = async () => {
  if (!props.jobId || !importJob.value) return
  try {
    await ElMessageBox.confirm(
      '确定要取消当前正在执行的导入任务吗？取消后可重新提交或删除记录。',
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

  cancelling.value = true
  try {
    const cancelled = await cancelImportJob(props.jobId)
    stopPolling()
    importJob.value = cancelled
    emit('updated', cancelled)
    ElMessage.success('已取消导入任务')
  } catch (error) {
    console.error('取消导入任务失败:', error)
  } finally {
    cancelling.value = false
  }
}

/**
 * 删除当前导入任务记录
 */
const handleDelete = async () => {
  if (!props.jobId || !importJob.value) return
  const tip = importJob.value.generatedPaperId
    ? '确定删除这条导入记录吗？（已生成的试卷仍会保留，不受影响）'
    : '确定删除这条导入记录吗？'
  try {
    await ElMessageBox.confirm(tip, '删除导入记录', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }

  deleting.value = true
  try {
    await deleteImportJob(props.jobId)
    ElMessage.success('导入记录已删除')
    emit('deleted', props.jobId)
    handleClose()
  } catch (error) {
    console.error('删除导入记录失败:', error)
  } finally {
    deleting.value = false
  }
}

/**
 * 关闭校对弹窗并清理轮询
 */
const handleClose = () => {
  stopPolling()
  emit('update:modelValue', false)
}

const handleDialogClose = () => {
  resetState()
  if (props.modelValue) {
    emit('update:modelValue', false)
  }
}

/**
 * 跳转至试卷工坊进行细目表组卷
 */
const handleEnterStudio = () => {
  const paperId = importJob.value?.generatedPaperId
  if (!paperId) return
  handleClose()
  void router.push({ path: '/studio', query: { paperId } })
}

watch(
  () => [props.modelValue, props.jobId] as const,
  ([visible, id]) => {
    if (visible && id) {
      importJob.value = null
      content.value = ''
      hasUserEdited.value = false
      void loadImportJob(id)
    } else {
      resetState()
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  stopPolling()
})
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="import-proofread-dialog flex! h-[90dvh]! max-h-[90dvh]! w-[95vw]! max-w-[1440px]! flex-col! overflow-hidden rounded-2xl!"
    header-class="p-0! shrink-0!"
    body-class="flex! min-h-0! flex-1! flex-col! overflow-hidden! p-0!"
    align-center
    append-to-body
    :show-close="false"
    destroy-on-close
    @close="handleDialogClose"
  >
    <template #header>
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200 bg-slate-50 px-5 py-3.5">
        <div class="flex min-w-0 flex-wrap items-center gap-2.5">
          <div class="bg-brand-50 text-brand-600 flex h-8 w-8 shrink-0 items-center justify-center rounded-lg">
            <file-text :size="17" aria-hidden="true" />
          </div>
          <h3 class="max-w-[320px] truncate text-sm font-bold text-slate-800 sm:max-w-[480px]" :title="importJob?.fileName">
            {{ importJob?.fileName || (jobId ? `导入任务 #${jobId}` : 'Markdown 校对') }}
          </h3>
          <el-tag v-if="importJob?.fileType" size="small" effect="plain" class="shrink-0">
            {{ importJob.fileType }}
          </el-tag>
          <el-tag v-if="importJob" size="small" :type="getJobTagType(importJob.status)" effect="light" round>
            {{ $formatEnumLabel(ImportJobStatus.Map, importJob.status) }}
            <span v-if="isBusyStatus && importJob.progress > 0" class="tabular-nums">（{{ importJob.progress }}%）</span>
          </el-tag>
        </div>

        <div class="flex flex-wrap items-center gap-2">
          <el-button size="small" plain :loading="loadingJob" :disabled="!jobId" @click="void loadImportJob(jobId)">
            <span class="flex items-center gap-1"><refresh-cw :size="14" aria-hidden="true" /> 刷新</span>
          </el-button>

          <el-button
            v-if="importJob?.status === 'FAILED'"
            size="small"
            type="warning"
            plain
            :loading="retrying"
            @click="void handleRetry()"
          >
            <span class="flex items-center gap-1"><rotate-ccw :size="14" aria-hidden="true" /> 重试任务</span>
          </el-button>

          <el-button
            v-if="isBusyStatus"
            size="small"
            type="warning"
            plain
            :loading="cancelling"
            @click="void handleCancel()"
          >
            <span class="flex items-center gap-1"><ban :size="14" aria-hidden="true" /> 取消任务</span>
          </el-button>

          <el-button
            v-if="importJob && !isBusyStatus"
            size="small"
            type="danger"
            plain
            :loading="deleting"
            @click="void handleDelete()"
          >
            <span class="flex items-center gap-1"><trash2 :size="14" aria-hidden="true" /> 删除记录</span>
          </el-button>

          <el-button
            size="small"
            plain
            :loading="saving"
            :disabled="!importJob || loadingJob || structuring || isBusyStatus || !content.trim()"
            @click="void handleSave()"
          >
            <span class="flex items-center gap-1"><save :size="14" aria-hidden="true" /> 保存校对稿</span>
          </el-button>

          <el-button
            size="small"
            type="primary"
            :loading="structuring"
            :disabled="!importJob || loadingJob || saving || isBusyStatus || !content.trim()"
            @click="void handleStructuring()"
          >
            <span class="flex items-center gap-1"><sparkles :size="14" aria-hidden="true" /> AI 结构化拆题并入库</span>
          </el-button>

          <el-button v-if="importJob?.generatedPaperId" size="small" type="success" @click="handleEnterStudio">
            <span class="flex items-center gap-1">
              <file-check2 :size="14" aria-hidden="true" />
              进入组卷
              <arrow-right :size="13" aria-hidden="true" />
            </span>
          </el-button>

          <button
            type="button"
            aria-label="关闭校对弹窗"
            class="ml-1 flex h-8 w-8 cursor-pointer items-center justify-center rounded-lg border-none bg-transparent text-slate-500 transition-colors hover:bg-slate-200/70 hover:text-slate-700"
            @click="handleClose"
          >
            <x :size="18" aria-hidden="true" />
          </button>
        </div>
      </div>
    </template>

    <div v-loading="loadingJob" class="flex min-h-0 flex-1 flex-col gap-3 overflow-hidden bg-slate-50/40 p-4">
      <!-- 失败提示横幅 -->
      <div
        v-if="importJob?.status === 'FAILED'"
        role="alert"
        class="flex shrink-0 items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-2.5 text-sm text-red-700"
      >
        <alert-circle :size="16" class="shrink-0 text-red-500" aria-hidden="true" />
        <span class="min-w-0 flex-1 break-all">
          任务执行失败：{{ importJob.errorMessage || '请检查原文件格式后点击右上角“重试任务”' }}
        </span>
      </div>

      <!-- AI 结构化处理进度提示条（保留已编辑内容只读/对照可见） -->
      <div
        v-if="importJob?.status === 'AI_STRUCTURING'"
        class="flex shrink-0 flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-200 bg-amber-50/80 px-4 py-2.5 text-xs text-amber-800"
      >
        <div class="flex items-center gap-2 font-medium">
          <loader2 :size="15" class="animate-spin text-amber-600" aria-hidden="true" />
          <span>正在执行 AI 结构化拆题与多维标注，完成后将自动生成试卷...</span>
        </div>
        <div class="w-44">
          <el-progress :percentage="importJob.progress ?? 0" :stroke-width="6" status="warning" />
        </div>
      </div>

      <!-- 排队或文档转换等待面板（尚无 Markdown 内容时显示） -->
      <div
        v-if="isParsingWaiting"
        class="flex min-h-0 flex-1 flex-col items-center justify-center rounded-2xl border border-dashed border-slate-200 bg-white px-6 py-12 text-center shadow-2xs"
      >
        <div class="bg-brand-50 text-brand-600 mb-4 flex h-16 w-16 items-center justify-center rounded-2xl">
          <loader2 :size="32" class="animate-spin" aria-hidden="true" />
        </div>
        <h4 class="text-base font-bold text-slate-800">
          {{ importJob?.status === 'PENDING' ? '导入任务排队中，即将开始解析...' : '正在将试卷转换为 Markdown 与公式图片...' }}
        </h4>
        <p class="mt-1.5 max-w-md text-sm text-slate-500">
          系统每 3 秒自动同步最新进度，转换完成后将立即自动载入校对编辑器。
        </p>

        <div class="mt-6 w-full max-w-sm">
          <el-progress :percentage="importJob?.progress ?? 0" :stroke-width="8" />
        </div>

        <div class="mt-6 flex flex-wrap items-center justify-center gap-3">
          <el-button plain @click="handleClose">后台继续解析，稍后在导入记录中处理</el-button>
        </div>
      </div>

      <!-- Markdown 校对编辑器 -->
      <div v-else class="min-h-0 flex-1">
        <markdown-editor
          :model-value="content"
          :title="importJob?.fileName ? `${importJob.fileName} - Markdown 人工校对` : 'Markdown 校对编辑器'"
          @update:model-value="handleContentChange"
        />
      </div>
    </div>
  </el-dialog>
</template>

<style lang="scss">
.import-proofread-dialog {
  .el-dialog__body {
    display: flex;
    flex: 1 1 0%;
    min-height: 0;
    flex-direction: column;
    overflow: hidden;
    padding: 0;
  }
}
</style>
