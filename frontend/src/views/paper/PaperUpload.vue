<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { UploadCloud, X, CheckCircle2, ArrowRight, FileText } from 'lucide-vue-next'
import ImportProofreadDialog from './ImportProofreadDialog.vue'
import { createImportJob } from '@/api/import-job'
import type { ImportJob } from '@/types/import-job'
import type { UploadRequestOptions, UploadInstance, UploadFile, UploadRawFile } from 'element-plus'

defineOptions({
  name: 'PaperUpload',
})

const props = defineProps<{
  modelValue: boolean
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'success'): void
  (e: 'openRecords'): void
}>()

const route = useRoute()
const router = useRouter()
const uploadRef = ref<UploadInstance>()
const uploadStatus = ref<'idle' | 'uploading' | 'success'>('idle')
const createdJobs = ref<ImportJob[]>([])

// 校对弹窗独立状态（与上传弹窗显示隔离，关闭上传弹窗时不得清理）
const proofreadVisible = ref(false)
const activeProofreadJobId = ref('')
const proofreadFromSingleUpload = ref(false)

const successCount = computed(() => createdJobs.value.length)

/**
 * 仅重置上传表单状态，保持校对弹窗状态隔离
 */
const resetUploadState = () => {
  uploadStatus.value = 'idle'
  createdJobs.value = []
  uploadRef.value?.clearFiles()
}

const handleClose = () => {
  if (createdJobs.value.length > 0) {
    emit('success')
  }
  resetUploadState()
  if (props.modelValue) {
    emit('update:modelValue', false)
  }
}

const handleContinueUpload = () => {
  if (createdJobs.value.length > 0) {
    emit('success')
  }
  resetUploadState()
}

const beforeUpload = (file: UploadRawFile) => {
  const lowerName = file.name.toLowerCase()
  const isDocx =
    lowerName.endsWith('.docx') ||
    file.type === 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
  const isPdf = lowerName.endsWith('.pdf') || file.type === 'application/pdf'

  if (!isDocx && !isPdf) {
    ElMessage.error('不支持的文件格式，请上传 Word (.docx) 或 PDF (.pdf) 文件')
    return false
  }

  const isLimit100M = file.size / 1024 / 1024 < 100
  if (!isLimit100M) {
    ElMessage.error('文件大小超过 100MB 限制')
    return false
  }
  return true
}

const handleUpload = async (options: UploadRequestOptions) => {
  const { file, onSuccess, onError } = options

  uploadStatus.value = 'uploading'

  try {
    const job = await createImportJob(file as File)
    createdJobs.value.push(job)
    onSuccess(job)
  } catch (error: unknown) {
    const err = error instanceof Error ? error : new Error('上传失败，请重试')
    onError(err as never)
    ElMessage.error(err.message || '上传失败，请重试')
  }
}

const handleUploadSuccess = (_response: unknown, _uploadFile: UploadFile, uploadFiles: UploadFile[]) => {
  if (uploadFiles.length > 0 && uploadFiles.every((f) => f.status === 'success') && createdJobs.value.length > 0) {
    // 单个任务上传成功：直接重置关闭上传弹窗并无缝拉起校对弹窗
    if (createdJobs.value.length === 1) {
      const [singleJob] = createdJobs.value
      if (!singleJob) return
      activeProofreadJobId.value = singleJob.id
      proofreadFromSingleUpload.value = true
      proofreadVisible.value = true
      resetUploadState()
      emit('update:modelValue', false)
      return
    }

    // 批量任务上传成功：停留在成功清单供逐项校对或查看记录
    uploadStatus.value = 'success'
  }
}

/**
 * 从批量上传成功清单打开指定任务的校对弹窗
 */
const openProofreadFromBatch = (jobId: string) => {
  if (createdJobs.value.length > 0) {
    emit('success')
  }
  resetUploadState()
  emit('update:modelValue', false)
  activeProofreadJobId.value = jobId
  proofreadFromSingleUpload.value = false
  proofreadVisible.value = true
}

/**
 * 查看导入记录：当前已在试卷管理页则打开抽屉，否则跳转并自动展开
 */
const handleViewImportRecords = () => {
  if (createdJobs.value.length > 0) {
    emit('success')
  }
  resetUploadState()
  emit('update:modelValue', false)

  if (route.path === '/papers') {
    emit('openRecords')
  } else {
    void router.push({ path: '/papers', query: { openImports: '1' } })
  }
}

const handleProofreadCompleted = () => {
  proofreadFromSingleUpload.value = false
  emit('success')
}

watch(proofreadVisible, (visible, prevVisible) => {
  if (prevVisible && !visible && proofreadFromSingleUpload.value) {
    proofreadFromSingleUpload.value = false
    emit('success')
  }
})
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="paper-upload-dialog max-h-[90vh]! w-[calc(100%-2rem)]! max-w-lg!"
    header-class="p-0!"
    body-class="p-0!"
    footer-class="p-0!"
    align-center
    :show-close="false"
    @close="handleClose"
  >
    <template #header>
      <div class="flex items-start justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
        <div>
          <h3 class="flex items-center gap-2 text-base font-bold text-slate-800">
            <upload-cloud :size="20" class="text-brand-600" />
            智能导入试卷
          </h3>
          <p class="mt-1 text-xs text-slate-500">
            请先在个人中心配置 DeepSeek API Key（仅建议导入已考公开试卷，自命题组卷请使用组卷工作台）
          </p>
        </div>
        <button
          type="button"
          aria-label="关闭弹窗"
          class="cursor-pointer border-none bg-transparent text-slate-500 transition-colors hover:text-slate-700"
          @click="handleClose"
        >
          <x :size="20" aria-hidden="true" />
        </button>
      </div>
    </template>

    <div class="p-6">
      <!-- 上传区域 -->
      <div v-if="uploadStatus !== 'success'">
        <el-upload
          ref="uploadRef"
          class="upload-demo w-full"
          drag
          multiple
          action="#"
          :http-request="handleUpload"
          :before-upload="beforeUpload"
          :on-success="handleUploadSuccess"
          accept=".docx,.pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,application/pdf"
          :show-file-list="true"
        >
          <div class="flex flex-col items-center justify-center py-4">
            <div
              class="mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-white shadow-sm transition-transform duration-300 group-hover:scale-110 motion-reduce:transition-none"
            >
              <upload-cloud :size="32" class="text-brand-500" aria-hidden="true" />
            </div>
            <h4 class="mb-1 font-bold text-slate-700">点击或拖拽上传试卷原文件</h4>
            <p class="text-xs text-slate-500">支持 Word (.docx) 和 PDF (.pdf)，单文件最大 100MB；将通过云端 OCR 还原图文后进入校对与带图拆题</p>
          </div>
        </el-upload>
      </div>

      <!-- 批量上传成功清单 -->
      <div v-else class="animate-fade-in py-4 text-center">
        <div class="mx-auto mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-green-100 text-green-600">
          <check-circle2 :size="32" />
        </div>
        <h4 class="mb-2 text-lg font-bold text-slate-800">导入任务已创建！</h4>
        <p class="mb-4 px-4 text-sm text-slate-500">
          系统正在将试卷转换为 Markdown 与公式图片，可选择任一任务立即校对，或稍后在导入记录中处理。
        </p>

        <div class="mb-5 max-h-44 space-y-2 overflow-y-auto text-left">
          <div
            v-for="job in createdJobs"
            :key="job.id"
            class="flex items-center justify-between gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs"
          >
            <div class="flex min-w-0 items-center gap-2">
              <file-text :size="14" class="text-brand-600 shrink-0" />
              <span class="truncate font-medium text-slate-700">{{ job.fileName || `任务 #${job.id}` }}</span>
              <el-tag size="small" effect="plain">{{ job.fileType }}</el-tag>
            </div>
            <el-button type="primary" link size="small" @click="openProofreadFromBatch(job.id)">立即校对</el-button>
          </div>
        </div>

        <p class="mb-5 text-xs text-slate-500 tabular-nums">共成功提交 {{ successCount }} 份导入任务</p>

        <div class="flex flex-wrap justify-center gap-3">
          <el-button @click="handleClose">稍后处理</el-button>
          <el-button plain @click="handleContinueUpload">
            <div class="flex items-center gap-1">
              <upload-cloud :size="16" />
              <span>继续上传</span>
            </div>
          </el-button>
          <el-button type="primary" @click="handleViewImportRecords">
            <div class="flex items-center gap-1.5">
              <span>查看导入记录</span>
              <arrow-right :size="15" />
            </div>
          </el-button>
        </div>
      </div>
    </div>
  </el-dialog>

  <import-proofread-dialog
    v-model="proofreadVisible"
    :job-id="activeProofreadJobId"
    @completed="handleProofreadCompleted"
  />
</template>

<style lang="scss">
.paper-upload-dialog {
  .el-upload {
    display: block;
  }

  .el-upload-dragger {
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    background-color: var(--color-slate-50);
    border: 2px dashed var(--color-slate-300);
    border-radius: 0.75rem;
    padding: 2rem;
    transition: border-color 0.3s, background-color 0.3s;

    &:hover {
      border-color: var(--color-brand-400);
      background-color: color-mix(in oklab, var(--color-brand-50) 30%, transparent);
    }

    &.is-dragover {
      border-color: var(--color-brand-500);
      background-color: var(--color-brand-50);
    }
  }
}
</style>
