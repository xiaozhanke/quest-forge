<script setup lang="ts">
import { UploadCloud, X, CheckCircle2 } from 'lucide-vue-next'
import { uploadPaper } from '@/api/paper'
import type { UploadRequestOptions, UploadInstance, UploadFile, UploadRawFile } from 'element-plus'

defineOptions({
  name: 'PaperUpload',
})

defineProps<{
  modelValue: boolean
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'success'): void
}>()

const uploadRef = ref<UploadInstance>()
const uploadStatus = ref<'idle' | 'uploading' | 'success'>('idle')
const successCount = ref(0)

const handleClose = () => {
  if (successCount.value > 0) {
    emit('success')
  }
  emit('update:modelValue', false)
  resetState()
}

const resetState = () => {
  uploadStatus.value = 'idle'
  successCount.value = 0
  uploadRef.value?.clearFiles()
}

const beforeUpload = (file: UploadRawFile) => {
  // 支持的文件类型
  const isDocx =
    file.name.endsWith('.docx') ||
    file.type === 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
  const isPdf = file.name.endsWith('.pdf') || file.type === 'application/pdf'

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
    const res = await uploadPaper(file as File)
    onSuccess(res)
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
  } catch (error: any) {
    onError(error)
    ElMessage.error(error.message || '上传失败，请重试')
  }
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
const handleUploadSuccess = (response: any, uploadFile: UploadFile, uploadFiles: UploadFile[]) => {
  if (uploadFiles.length > 0 && uploadFiles.every((f) => f.status === 'success')) {
    successCount.value = uploadFiles.length
    uploadStatus.value = 'success'
  }
}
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
            智能导入
          </h3>
          <p class="mt-1 text-xs text-slate-500">上传试卷，AI 自动识别解析</p>
        </div>
        <button
          class="cursor-pointer border-none bg-transparent text-slate-400 transition-colors hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" />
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
              class="mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-white shadow-sm transition-transform duration-300 group-hover:scale-110"
            >
              <upload-cloud :size="32" class="text-brand-500" />
            </div>
            <h4 class="mb-1 font-bold text-slate-700">点击或拖拽上传</h4>
            <p class="text-xs text-slate-400">支持 Word (.docx) 和 PDF (.pdf) (最大 100MB)</p>
          </div>
        </el-upload>
      </div>

      <!-- 成功状态 -->
      <div v-else class="animate-fade-in py-6 text-center">
        <div class="mx-auto mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-green-100 text-green-600">
          <check-circle-2 :size="32" />
        </div>
        <h4 class="mb-2 font-bold text-slate-800">全部上传成功！</h4>
        <p class="mb-4 px-4 text-sm text-slate-500">AI 正在后台分析试卷结构和题目，<br />稍后请在试卷列表查看结果。</p>
        <p class="mb-6 truncate rounded-lg border border-slate-100 bg-slate-50 px-4 py-2 text-xs text-slate-400">
          已成功上传 {{ successCount }} 份试卷
        </p>

        <div class="flex justify-center gap-3">
          <el-button @click="handleClose">完成</el-button>
          <el-button type="primary" @click="resetState">
            <div class="flex items-center gap-1">
              <upload-cloud :size="16" />
              <span>继续上传</span>
            </div>
          </el-button>
        </div>
      </div>
    </div>
  </el-dialog>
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
    transition: all 0.3s;

    &:hover {
      border-color: var(--color-brand-400);
      background-color: rgb(var(--color-brand-50) / 0.3);
    }

    &.is-dragover {
      border-color: var(--color-brand-500);
      background-color: var(--color-brand-50);
    }
  }
}
</style>
