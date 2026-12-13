<script setup lang="ts">
import { Eye, FileText, ImagePlus, Info, Loader2, PencilLine, Table2, X } from 'lucide-vue-next'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import { fileUpload } from '@/api/file'
import type { QuestionUsage } from '@/types/question'

defineOptions({
  name: 'MaterialEditDialog',
})

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    title: string
    subtitle?: string
    initialContent?: string
    placeholder?: string
    allowClear?: boolean
    saving?: boolean
    usage?: QuestionUsage | null
    /** 共享保存文案模式：question（单题/子问前置材料） | group-material（大题开篇背景材料） */
    shareScope?: 'question' | 'group-material'
  }>(),
  {
    subtitle: '',
    initialContent: '',
    placeholder: '支持 Markdown、LaTeX 公式、表格，可直接粘贴截图或点击上方按钮上传配图...',
    allowClear: true,
    saving: false,
    usage: null,
    shareScope: 'question',
  },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'save', content: string, strategy: 'in-place' | 'clone'): void
}>()

const isSharedWithOtherPapers = computed(() => Boolean(props.usage && props.usage.otherPaperCount > 0))

const content = ref('')
const previewMode = ref(false)
const uploadingImage = ref(false)
const textareaRef = ref<HTMLTextAreaElement | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)

const MAX_IMAGE_SIZE = 10 * 1024 * 1024

watch(
  () => [props.modelValue, props.initialContent] as const,
  ([visible]) => {
    if (visible) {
      content.value = props.initialContent ?? ''
      previewMode.value = false
    }
  },
)

const insertTextAtCursor = (snippet: string) => {
  const el = textareaRef.value
  const current = content.value
  if (!el) {
    content.value = current ? `${current}\n${snippet}` : snippet
    return
  }
  const start = el.selectionStart ?? current.length
  const end = el.selectionEnd ?? current.length
  content.value = `${current.slice(0, start)}${snippet}${current.slice(end)}`
  void nextTick(() => {
    el.focus()
    const pos = start + snippet.length
    el.setSelectionRange(pos, pos)
  })
}

const handleInsertTable = () => {
  const tableTemplate =
    '\n| 项目 | 条件 1 | 条件 2 |\n| --- | --- | --- |\n| 数据 1 |  |  |\n| 数据 2 |  |  |\n'
  insertTextAtCursor(tableTemplate)
}

const triggerImageUpload = () => {
  if (uploadingImage.value) return
  fileInputRef.value?.click()
}

const uploadAndInsertImage = async (file: File) => {
  if (!file.type.startsWith('image/')) {
    ElMessage.warning('仅支持上传图片文件（PNG/JPG/WebP 等）')
    return
  }
  if (file.size > MAX_IMAGE_SIZE) {
    ElMessage.warning('图片大小不能超过 10MB')
    return
  }
  uploadingImage.value = true
  try {
    const uploaded = await fileUpload(file)
    const altName = (file.name || '材料配图').replace(/\.[^.]+$/, '')
    insertTextAtCursor(`\n![${altName}](${uploaded.url})\n`)
    ElMessage.success('图片已上传并插入')
  } catch {
    ElMessage.error('图片上传失败，请稍后重试')
  } finally {
    uploadingImage.value = false
  }
}

const handleFileSelected = async (event: Event) => {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file) {
    await uploadAndInsertImage(file)
  }
}

const handlePaste = async (event: ClipboardEvent) => {
  const items = event.clipboardData?.items
  if (!items) return
  for (const item of items) {
    if (item.type.startsWith('image/')) {
      const file = item.getAsFile()
      if (file) {
        event.preventDefault()
        await uploadAndInsertImage(file)
        return
      }
    }
  }
}

const handleClose = () => {
  if (props.saving) return
  emit('update:modelValue', false)
}

const handleClear = () => {
  content.value = ''
  emit('save', '', isSharedWithOtherPapers.value ? 'clone' : 'in-place')
}

const handleSave = (strategy: 'in-place' | 'clone' = 'in-place') => {
  emit('save', content.value.trim(), strategy)
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="material-edit-dialog max-h-[88vh]! w-[calc(100%-2rem)]! max-w-3xl!"
    header-class="p-0!"
    body-class="p-0!"
    footer-class="p-0!"
    align-center
    append-to-body
    :show-close="false"
    @close="handleClose"
  >
    <template #header>
      <div class="flex items-center justify-between gap-3 border-b border-slate-100 bg-slate-50 px-6 py-4">
        <div class="min-w-0">
          <h3 class="flex items-center gap-2 text-base font-bold text-slate-800">
            <file-text :size="17" class="text-brand-600 shrink-0" aria-hidden="true" />
            <span class="truncate">{{ title }}</span>
          </h3>
          <p v-if="subtitle" class="mt-0.5 truncate text-xs text-slate-500">{{ subtitle }}</p>
        </div>

        <button
          type="button"
          aria-label="关闭弹窗"
          class="flex shrink-0 cursor-pointer border-none bg-transparent p-0 text-slate-400 transition-colors hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" aria-hidden="true" />
        </button>
      </div>
    </template>

    <div class="space-y-3 p-6">
      <!-- 顶部轻量工具栏：上传配图、插入表格 + 编辑/预览切换 -->
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-1.5">
          <button
            type="button"
            :disabled="uploadingImage || previewMode"
            class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 transition-colors hover:border-slate-300 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-50"
            @click="triggerImageUpload"
          >
            <loader2 v-if="uploadingImage" :size="13" class="animate-spin" aria-hidden="true" />
            <image-plus v-else :size="13" aria-hidden="true" />
            <span>{{ uploadingImage ? '上传中...' : '上传图片' }}</span>
          </button>

          <button
            type="button"
            :disabled="previewMode"
            class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 transition-colors hover:border-slate-300 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-50"
            @click="handleInsertTable"
          >
            <table2 :size="13" aria-hidden="true" />
            <span>插入表格</span>
          </button>

          <span class="hidden text-[11px] text-slate-400 sm:inline">支持 Ctrl+V 直接粘贴截图</span>
        </div>

        <div class="inline-flex items-center rounded-lg border border-slate-200 bg-slate-100/80 p-0.5 text-xs">
          <button
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 rounded-md border-none px-2 py-0.5 font-medium transition-colors"
            :class="!previewMode ? 'bg-white text-slate-800 shadow-2xs' : 'bg-transparent text-slate-500'"
            @click="previewMode = false"
          >
            <pencil-line :size="12" aria-hidden="true" />
            <span>编辑</span>
          </button>
          <button
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 rounded-md border-none px-2 py-0.5 font-medium transition-colors"
            :class="previewMode ? 'bg-white text-slate-800 shadow-2xs' : 'bg-transparent text-slate-500'"
            @click="previewMode = true"
          >
            <eye :size="12" aria-hidden="true" />
            <span>预览</span>
          </button>
        </div>
      </div>

      <!-- 隐藏图片选择器 -->
      <input
        ref="fileInputRef"
        type="file"
        accept="image/*"
        class="hidden"
        @change="handleFileSelected"
      />

      <!-- 编辑框 -->
      <textarea
        v-if="!previewMode"
        ref="textareaRef"
        v-model="content"
        rows="9"
        :placeholder="placeholder"
        class="w-full resize-y rounded-xl border border-slate-200 bg-slate-50/50 p-3.5 font-mono text-[13px] leading-relaxed text-slate-800 transition-colors focus:border-brand-400 focus:bg-white focus:outline-none"
        @paste="handlePaste"
      />

      <!-- 实时渲染预览 -->
      <div
        v-else
        class="material-preview-prose min-h-[216px] max-h-[52vh] overflow-y-auto rounded-xl border border-slate-200 bg-white p-4"
      >
        <markdown-render v-if="content.trim()" :content="content" />
        <div v-else class="flex h-44 items-center justify-center text-xs text-slate-400">
          当前材料为空（保存后将隐藏该材料区块）
        </div>
      </div>

      <!-- 共享引用提示条（仅当该题/大题被其他试卷引用时显示） -->
      <div
        v-if="isSharedWithOtherPapers"
        class="flex items-center gap-2 rounded-xl border border-slate-200/80 bg-slate-50 px-3.5 py-2 text-xs text-slate-600"
      >
        <info :size="14" class="shrink-0 text-slate-400" aria-hidden="true" />
        <span>
          <template v-if="shareScope === 'group-material'">
            {{
              usage?.referencedByUploadPaper
                ? `此大题关联历史上传原卷（另被 ${usage.otherPaperCount} 份试卷引用），默认「仅修改本卷材料」以保护原卷且不复制题库数据`
                : `此大题另被 ${usage?.otherPaperCount} 份试卷引用，可选择仅在本卷覆盖此材料，或同步勘误原大题`
            }}
          </template>
          <template v-else>
            {{
              usage?.referencedByUploadPaper
                ? `此题关联历史上传原卷（另被 ${usage.otherPaperCount} 份试卷引用），默认「另存为新题并替换本卷」（仅新建本题，不复制其余小题）`
                : `此题另被 ${usage?.otherPaperCount} 份试卷引用，可选择另存为新题替换本卷，或同步勘误原题`
            }}
          </template>
        </span>
      </div>
    </div>

    <template #footer>
      <div class="flex w-full items-center justify-between gap-2 border-t border-slate-100 bg-slate-50 px-6 py-4">
        <div>
          <el-button v-if="allowClear && initialContent.trim()" text type="danger" :disabled="saving" @click="handleClear">
            清空材料
          </el-button>
        </div>
        <div class="flex items-center gap-2">
          <el-button text :disabled="saving" @click="handleClose">取消</el-button>
          <template v-if="isSharedWithOtherPapers">
            <el-button plain :loading="saving" :disabled="uploadingImage" @click="handleSave('in-place')">
              {{ shareScope === 'group-material' ? '同步勘误原大题' : '同步勘误原题' }}
            </el-button>
            <el-button type="primary" :loading="saving" :disabled="uploadingImage" @click="handleSave('clone')">
              {{ shareScope === 'group-material' ? '仅修改本卷材料' : '另存为新题并替换本卷' }}
            </el-button>
          </template>
          <el-button v-else type="primary" :loading="saving" :disabled="uploadingImage" @click="handleSave('in-place')">
            保存材料
          </el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped lang="scss">
.material-preview-prose {
  :deep(.prose) {
    max-width: none;
    font-size: 0.875rem;
    line-height: 1.75;
    color: var(--color-slate-800);

    p:not(:has(img)) {
      text-indent: 2em;
    }

    table {
      display: table;
      width: auto;
      min-width: 60%;
      max-width: 100%;
      margin: 0.65rem 0;
      font-size: 0.8125rem;
      border-collapse: collapse;
      border: 1px solid var(--color-slate-200);
    }

    th,
    td {
      padding: 0.35rem 0.65rem;
      border: 1px solid var(--color-slate-200);
    }

    th {
      background-color: var(--color-slate-50);
      font-weight: 600;
    }

    img {
      max-width: min(100%, 480px);
      max-height: 320px;
      margin: 0.5rem auto;
      border-radius: 0.375rem;
    }
  }
}
</style>
