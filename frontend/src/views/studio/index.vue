<script setup lang="ts">
import { useRoute } from 'vue-router'
import { Save, Sparkles, RefreshCw, FileText, AlertCircle } from 'lucide-vue-next'
import MarkdownEditor from '@/components/markdown/MarkdownEditor.vue'
import {
  getImportJob,
  retryImportJob,
  saveImportJobMarkdown,
  triggerImportStructuring,
} from '@/api/import-job'
import type { ImportJob, ImportJobStatus } from '@/types/import-job'

defineOptions({
  name: 'StudioIndex',
})

const route = useRoute()

const content = ref('')
const loading = ref(false)
const saving = ref(false)
const structuring = ref(false)
const retrying = ref(false)
const importJob = ref<ImportJob | null>(null)

/**
 * 从路由 query 解析导入任务 ID
 */
const jobId = computed(() => {
  const raw = route.query.jobId
  if (Array.isArray(raw)) {
    return raw[0] ?? ''
  }
  return typeof raw === 'string' ? raw.trim() : ''
})

/**
 * 是否处于本地演示/草稿模式（未关联导入任务）
 */
const isDemoMode = computed(() => !jobId.value)

/**
 * 导入任务状态展示配置映射
 */
const STATUS_META_MAP: Record<
  ImportJobStatus,
  { label: string; type: 'info' | 'warning' | 'primary' | 'success' | 'danger' }
> = {
  PENDING: { label: '排队等待中', type: 'info' },
  PARSING_MD: { label: '文档转 Markdown 中', type: 'warning' },
  MD_REVIEW: { label: '工坊待校对', type: 'primary' },
  AI_STRUCTURING: { label: 'AI 结构化拆题中', type: 'warning' },
  COMPLETED: { label: '已入库完成', type: 'success' },
  FAILED: { label: '处理失败', type: 'danger' },
}

const statusMeta = computed(() => {
  if (!importJob.value) return null
  return STATUS_META_MAP[importJob.value.status] ?? { label: importJob.value.status, type: 'info' }
})

/**
 * 是否允许执行编辑保存与 AI 拆题（避免在后台转换或拆题途中覆盖）
 */
const isBusyStatus = computed(() => {
  const status = importJob.value?.status
  return status === 'PENDING' || status === 'PARSING_MD' || status === 'AI_STRUCTURING'
})

/**
 * 加载本地演示 Markdown 草稿
 */
const loadDemoDraft = async () => {
  importJob.value = null
  loading.value = true
  try {
    const res = await fetch('/ui/1.md')
    content.value = res.ok ? await res.text() : ''
  } catch {
    content.value = ''
    ElMessage.warning('加载本地演示草稿失败')
  } finally {
    loading.value = false
  }
}

/**
 * 根据 jobId 加载导入任务及对应 Markdown 文稿
 */
const loadImportJob = async (id: string) => {
  loading.value = true
  try {
    const job = await getImportJob(id)
    importJob.value = job
    // 优先加载人工校对稿，若无则回退至原始解析稿
    content.value = job.editedMarkdown || job.rawMarkdown || ''
  } catch {
    ElMessage.error('加载导入任务失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

/**
 * 初始化工坊内容：有 jobId 加载导入任务，无 jobId 保持本地草稿模式
 */
const initStudioContent = async () => {
  if (jobId.value) {
    await loadImportJob(jobId.value)
  } else {
    await loadDemoDraft()
  }
}

/**
 * 保存校对稿
 */
const handleSave = async () => {
  if (!jobId.value) {
    ElMessage.info('当前为本地演示模式，校对内容仅在本地保留')
    return
  }
  if (!content.value.trim()) {
    ElMessage.warning('Markdown 内容不能为空')
    return
  }

  saving.value = true
  try {
    const updated = await saveImportJobMarkdown(jobId.value, content.value)
    importJob.value = updated
    ElMessage.success('校对稿已保存')
  } catch (error) {
    console.error('保存校对稿失败:', error)
  } finally {
    saving.value = false
  }
}

/**
 * 先保存校对稿，再触发 AI 结构化拆题并入库
 */
const handleStructuring = async () => {
  if (!jobId.value) {
    ElMessage.warning('本地演示模式暂不支持 AI 结构化入库，请先上传试卷创建导入任务')
    return
  }
  if (!content.value.trim()) {
    ElMessage.warning('请先确保校对稿内容不为空')
    return
  }

  structuring.value = true
  try {
    const saved = await saveImportJobMarkdown(jobId.value, content.value)
    importJob.value = saved
    const structured = await triggerImportStructuring(jobId.value)
    importJob.value = structured
    ElMessage.success('已提交 AI 结构化拆题与多维标注任务')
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
  if (!jobId.value) return
  retrying.value = true
  try {
    const retried = await retryImportJob(jobId.value)
    importJob.value = retried
    ElMessage.success('已重新提交处理任务')
  } catch (error) {
    console.error('重试导入任务失败:', error)
  } finally {
    retrying.value = false
  }
}

watch(jobId, () => {
  void initStudioContent()
})

onMounted(() => {
  void initStudioContent()
})
</script>

<template>
  <div class="flex h-full flex-col p-6">
    <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
      <div class="flex flex-wrap items-center gap-3">
        <h2 class="flex items-center gap-2 text-2xl font-bold text-slate-800">
          <file-text :size="22" class="text-brand-600" />
          <span>试卷工坊</span>
        </h2>

        <el-tag v-if="isDemoMode" type="info" effect="plain" round>本地演示模式</el-tag>

        <template v-else-if="importJob && statusMeta">
          <el-tag :type="statusMeta.type" effect="light" round>
            {{ statusMeta.label }}
            <span v-if="isBusyStatus && importJob.progress > 0">（{{ importJob.progress }}%）</span>
          </el-tag>
          <span v-if="importJob.fileName" class="text-sm text-slate-500">
            {{ importJob.fileName }}
          </span>
          <span v-else class="font-mono text-xs text-slate-400">任务 #{{ importJob.id }}</span>
        </template>
      </div>

      <div class="flex flex-wrap items-center gap-2">
        <el-button
          v-if="!isDemoMode"
          :loading="loading"
          plain
          @click="loadImportJob(jobId)"
        >
          <div class="flex items-center gap-1.5">
            <refresh-cw :size="15" />
            <span>刷新状态</span>
          </div>
        </el-button>

        <el-button
          v-if="importJob?.status === 'FAILED'"
          type="warning"
          plain
          :loading="retrying"
          @click="handleRetry"
        >
          重试任务
        </el-button>

        <el-button
          plain
          :loading="saving"
          :disabled="loading || structuring || isBusyStatus"
          @click="handleSave"
        >
          <div class="flex items-center gap-1.5">
            <save :size="15" />
            <span>保存校对稿</span>
          </div>
        </el-button>

        <el-button
          type="primary"
          :loading="structuring"
          :disabled="isDemoMode || loading || saving || isBusyStatus"
          @click="handleStructuring"
        >
          <div class="flex items-center gap-1.5">
            <sparkles :size="15" />
            <span>AI 结构化拆题并入库</span>
          </div>
        </el-button>
      </div>
    </div>

    <div
      v-if="importJob?.status === 'FAILED' && importJob.errorMessage"
      class="mb-4 flex items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700"
    >
      <alert-circle :size="16" class="shrink-0 text-red-500" />
      <span>任务执行失败：{{ importJob.errorMessage }}</span>
    </div>

    <!-- 编辑器区域：必须给一个高度，否则可能撑不开 -->
    <div v-loading="loading" class="h-[calc(100vh-140px)] min-h-[480px]">
      <markdown-editor
        v-model="content"
        :title="importJob?.fileName ? `${importJob.fileName} - Markdown 校对` : 'Markdown 校对编辑器'"
      />
    </div>
  </div>
</template>
