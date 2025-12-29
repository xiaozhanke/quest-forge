<script setup lang="ts">
import { X, Loader2 } from 'lucide-vue-next'
import type { Paper } from '@/types/paper'
import { fileDownload } from '@/api/file'
import VueOfficeDocx from '@vue-office/docx'
import '@vue-office/docx/lib/index.css'

defineOptions({
  name: 'PaperDetail',
})

const props = defineProps<{
  modelValue: boolean
  paper: Paper | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
}>()

const docSrc = ref<string | ArrayBuffer | Blob>('')
const loading = ref(false)
const error = ref(false)

const handleClose = () => {
  emit('update:modelValue', false)
}

watch(
  () => props.paper,
  async (val) => {
    if (val && val.fileId) {
      loading.value = true
      error.value = false
      try {
        const response = await fileDownload(val.fileId)
        docSrc.value = response.data
      } catch {
        error.value = true
        ElMessage.error('加载试卷预览失败')
      } finally {
        loading.value = false
      }
    } else {
      docSrc.value = ''
    }
  },
  { immediate: true },
)
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="paper-detail-dialog max-h-[90vh]! w-[calc(100%-2rem)]! max-w-5xl!"
    header-class="p-0!"
    body-class="p-0!"
    align-center
    :show-close="false"
    @close="handleClose"
  >
    <!-- 头部 -->
    <template #header>
      <div class="flex shrink-0 items-center justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
        <div>
          <h3 class="text-lg font-bold text-slate-800">{{ paper?.title }}</h3>
          <p class="text-xs text-slate-500">
            创建于 {{ $formatDateTime(paper?.createTime || '') }}
            <span v-if="paper?.questionIds?.length"> • {{ paper.questionIds.length }} 道题</span>
          </p>
        </div>
        <button
          class="cursor-pointer border-none bg-transparent text-slate-400 hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" />
        </button>
      </div>
    </template>

    <!-- 内容区域 -->
    <div class="relative h-[80vh] overflow-hidden bg-slate-100">
      <!-- 加载状态 -->
      <div v-if="loading" class="absolute inset-0 z-10 flex items-center justify-center bg-white/80">
        <div class="flex flex-col items-center gap-2">
          <loader2 :size="32" class="text-brand-600 animate-spin" />
          <span class="text-sm text-slate-500">正在加载预览...</span>
        </div>
      </div>

      <!-- 错误状态 -->
      <div v-else-if="error" class="flex h-full items-center justify-center text-slate-400">
        <div class="text-center">
          <p class="mb-2">预览加载失败</p>
          <el-button text type="primary" @click="handleClose">关闭</el-button>
        </div>
      </div>

      <!-- 无文件状态 -->
      <div v-else-if="!docSrc" class="flex h-full items-center justify-center text-slate-400">
        <div class="text-center">
          <p class="mb-2">该试卷暂无文件预览</p>
          <el-button text type="primary" @click="handleClose">关闭</el-button>
        </div>
      </div>

      <!-- 文档预览 -->
      <vue-office-docx v-else :src="docSrc" class="w-full" />
    </div>
  </el-dialog>
</template>

<style lang="scss">
.paper-detail-dialog {
  .vue-office-docx {
    background-color: var(--color-slate-100);
    .docx-wrapper {
      background-color: var(--color-slate-100) !important;
      padding: 1rem;
    }
  }
}
</style>
