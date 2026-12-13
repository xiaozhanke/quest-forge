<script setup lang="ts">
import {
  ArrowUp,
  CheckCircle2,
  FileText,
  Globe,
  Image as ImageIcon,
  Loader2,
  Paperclip,
  Square,
  Target,
  X,
} from 'lucide-vue-next'
import DeepThinkIcon from '@/components/common/DeepThinkIcon.vue'
import { uploadPaperChatAttachment } from '@/api/paper-chat'
import type {
  PaperChatAttachment,
  PaperChatFocusContext,
  PaperChatParsePurpose,
} from '@/types/paper-chat'

defineOptions({
  name: 'PaperChatComposer',
})

const props = defineProps<{
  paperId: string
  disabled?: boolean
  streaming?: boolean
  thinkingEnabled: boolean
  webSearchEnabled: boolean
  focusContext?: PaperChatFocusContext | null
}>()

const emit = defineEmits<{
  (e: 'update:thinkingEnabled', val: boolean): void
  (e: 'update:webSearchEnabled', val: boolean): void
  (e: 'clearFocus'): void
  (e: 'send', payload: { content: string; attachments: PaperChatAttachment[] }): void
  (e: 'stop'): void
}>()

const ALLOWED_EXTENSIONS = new Set([
  'pdf',
  'docx',
  'doc',
  'pptx',
  'xlsx',
  'txt',
  'md',
  'png',
  'jpg',
  'jpeg',
  'webp',
])
const IMAGE_EXTENSIONS = new Set(['png', 'jpg', 'jpeg', 'webp'])
const USER_DATA_EXTENSIONS = new Set(['txt', 'md', 'xlsx', 'png', 'jpg', 'jpeg', 'webp'])
const MAX_IMAGE_BYTES = 20 * 1024 * 1024
const MAX_DOC_BYTES = 50 * 1024 * 1024
const ACCEPT_ATTR = '.pdf,.docx,.doc,.pptx,.xlsx,.txt,.md,.png,.jpg,.jpeg,.webp'

interface PendingAttachmentItem {
  localId: string
  filename: string
  fileSize: number
  isImage: boolean
  status: 'uploading' | 'ready' | 'error'
  errorMessage?: string
  attachment?: PaperChatAttachment
}

const inputText = ref('')
const textareaRef = ref<HTMLTextAreaElement | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)
const attachmentQueue = ref<PendingAttachmentItem[]>([])

let attachmentUid = 1

const FOCUS_QUICK_PROMPTS = [
  { label: '降低难度并润色题干', prompt: '请将当前聚焦的这道题适当降低难度并润色题干表达，给出可直接应用的修改提案。' },
  { label: '排查选项与答案严谨性', prompt: '请排查当前聚焦试题的题干、选项、参考答案与采分点是否存在表述歧义或科学性漏洞，如有问题请给出修改提案。' },
  { label: '按上海情境风格改编', prompt: '请结合上海高中合格考/等级考命题风格，对当前聚焦试题进行真实情境化改编，并给出修改提案。' },
]

const hasUploadingAttachment = computed(() =>
  attachmentQueue.value.some((item) => item.status === 'uploading'),
)

const readyAttachments = computed<PaperChatAttachment[]>(() =>
  attachmentQueue.value
    .filter((item) => item.status === 'ready' && item.attachment)
    .map((item) => item.attachment!),
)

const canSend = computed(() => {
  if (props.disabled || props.streaming || hasUploadingAttachment.value) return false
  return inputText.value.trim().length > 0 || readyAttachments.value.length > 0
})

const focusLabel = computed(() => {
  const fc = props.focusContext
  if (!fc) return ''
  if (fc.label) return fc.label
  const noPart = fc.displayNo ? `第 ${fc.displayNo} 题` : fc.itemType === 'GROUP' ? '情境题组' : '当前题位'
  const titlePart = fc.title ? ` · ${fc.title}` : ''
  return `${noPart}${titlePart}`
})

const autoResizeTextarea = () => {
  const el = textareaRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = `${Math.min(el.scrollHeight, 160)}px`
}

watch(inputText, () => {
  void nextTick(autoResizeTextarea)
})

// 切换试卷时清理上一份试卷待发附件队列（避免跨卷误引）
watch(
  () => props.paperId,
  () => {
    attachmentQueue.value = []
  },
)

const extractExtension = (filename: string): string => {
  const idx = filename.lastIndexOf('.')
  if (idx === -1) return ''
  return filename.slice(idx + 1).toLowerCase()
}

const formatFileSize = (bytes: number): string => {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

const uploadSingleFile = async (file: File) => {
  if (!props.paperId) {
    ElMessage.warning('请先选择试卷后再上传参考文件')
    return
  }
  const ext = extractExtension(file.name)
  if (!ALLOWED_EXTENSIONS.has(ext)) {
    ElMessage.warning(`不支持的文件格式：${file.name}（仅支持 PDF、Word、PPT、Excel、TXT、MD 与常见图片）`)
    return
  }
  const isImage = IMAGE_EXTENSIONS.has(ext)
  const maxBytes = isImage ? MAX_IMAGE_BYTES : MAX_DOC_BYTES
  if (file.size > maxBytes) {
    ElMessage.warning(
      `${file.name} 超过大小限制（${isImage ? '图片最大 20 MB' : '文档最大 50 MB'}）`,
    )
    return
  }

  const parsePurpose: PaperChatParsePurpose = USER_DATA_EXTENSIONS.has(ext)
    ? 'user_data'
    : 'rich_layout_recognition'

  const localId = `att_${Date.now()}_${attachmentUid++}`
  const entry = reactive<PendingAttachmentItem>({
    localId,
    filename: file.name,
    fileSize: file.size,
    isImage,
    status: 'uploading',
  })
  attachmentQueue.value.push(entry)

  try {
    const uploaded = await uploadPaperChatAttachment(props.paperId, file, parsePurpose)
    entry.status = 'ready'
    entry.attachment = uploaded
  } catch (error) {
    entry.status = 'error'
    entry.errorMessage = error instanceof Error ? error.message : '文件解析失败'
  }
}

const handleSelectFiles = (event: Event) => {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  for (const file of files) {
    void uploadSingleFile(file)
  }
}

const handlePaste = (event: ClipboardEvent) => {
  if (props.disabled || props.streaming) return
  const files = Array.from(event.clipboardData?.files ?? [])
  if (files.length === 0) return
  event.preventDefault()
  for (const file of files) {
    void uploadSingleFile(file)
  }
}

const removeAttachment = (localId: string) => {
  attachmentQueue.value = attachmentQueue.value.filter((item) => item.localId !== localId)
}

const triggerFilePicker = () => {
  if (props.disabled || props.streaming) return
  fileInputRef.value?.click()
}

const submitMessage = (overrideContent?: string) => {
  const content = (overrideContent ?? inputText.value).trim()
  if (props.disabled || props.streaming || hasUploadingAttachment.value) return
  if (!content && readyAttachments.value.length === 0) return

  const attachments = [...readyAttachments.value]
  emit('send', {
    content: content || '请结合我上传的参考资料协助命题与分析。',
    attachments,
  })
  if (overrideContent === undefined) {
    inputText.value = ''
  }
  attachmentQueue.value = attachmentQueue.value.filter((item) => item.status === 'uploading')
  void nextTick(autoResizeTextarea)
}

const handleKeydown = (event: KeyboardEvent) => {
  if (event.key !== 'Enter') return
  if (event.shiftKey || event.isComposing || event.keyCode === 229) return
  event.preventDefault()
  submitMessage()
}

const toggleThinking = () => {
  const next = !props.thinkingEnabled
  emit('update:thinkingEnabled', next)
  if (!next && props.webSearchEnabled) {
    emit('update:webSearchEnabled', false)
    ElMessage.info('已同步关闭智能搜索（DeepSeek 要求联网搜索与命题工具协同时须开启深度思考）')
  }
}

const toggleWebSearch = () => {
  const next = !props.webSearchEnabled
  emit('update:webSearchEnabled', next)
  if (next && !props.thinkingEnabled) {
    emit('update:thinkingEnabled', true)
    ElMessage.info('已自动开启深度思考以支持智能搜索与命题工具协同')
  }
}

const focusInput = () => {
  textareaRef.value?.focus()
}

defineExpose({
  focusInput,
})
</script>

<template>
  <div class="border-t border-slate-200/80 bg-white px-3 pt-2.5 pb-3">
    <!-- 聚焦题位 Chip + 聚焦场景快捷指令 -->
    <div v-if="focusContext" class="mb-2 space-y-1.5">
      <div class="flex items-center justify-between gap-2 rounded-lg border border-brand-200/80 bg-brand-50/70 px-2.5 py-1.5 text-xs text-brand-800">
        <div class="flex min-w-0 items-center gap-1.5">
          <target :size="13" class="shrink-0 text-brand-600" aria-hidden="true" />
          <span class="truncate font-medium">聚焦：{{ focusLabel }}</span>
        </div>
        <button
          type="button"
          title="取消聚焦，回到整卷视角"
          aria-label="取消聚焦"
          class="flex h-5 w-5 shrink-0 cursor-pointer items-center justify-center rounded border-none bg-transparent text-brand-500 transition-colors hover:bg-brand-100 hover:text-brand-800"
          @click="emit('clearFocus')"
        >
          <x :size="12" aria-hidden="true" />
        </button>
      </div>

      <div v-if="!streaming && !disabled" class="flex flex-wrap gap-1">
        <button
          v-for="quick in FOCUS_QUICK_PROMPTS"
          :key="quick.label"
          type="button"
          class="cursor-pointer rounded-full border border-slate-200 bg-slate-50 px-2 py-0.5 text-[11px] text-slate-600 transition-colors hover:border-brand-300 hover:bg-brand-50/60 hover:text-brand-700"
          @click="submitMessage(quick.prompt)"
        >
          {{ quick.label }}
        </button>
      </div>
    </div>

    <!-- 参考文件附件队列（展示同步解析进度） -->
    <div v-if="attachmentQueue.length > 0" class="mb-2 flex flex-wrap gap-1.5">
      <el-tooltip
        v-for="item in attachmentQueue"
        :key="item.localId"
        :content="item.errorMessage || item.filename"
        :disabled="item.status !== 'error'"
        placement="top"
      >
        <div
          class="inline-flex max-w-full items-center gap-1.5 rounded-lg border px-2 py-1 text-[11px]"
          :class="
            item.status === 'error'
              ? 'border-rose-200 bg-rose-50 text-rose-700'
              : item.status === 'uploading'
                ? 'border-brand-200 bg-brand-50/60 text-brand-700'
                : 'border-slate-200 bg-slate-50 text-slate-700'
          "
          :title="item.errorMessage || item.filename"
        >
          <loader2 v-if="item.status === 'uploading'" :size="12" class="shrink-0 animate-spin text-brand-600" />
          <check-circle2 v-else-if="item.status === 'ready'" :size="12" class="shrink-0 text-emerald-600" />
          <image-icon v-else-if="item.isImage" :size="12" class="shrink-0" />
          <file-text v-else :size="12" class="shrink-0" />

          <span class="max-w-[140px] truncate font-medium">{{ item.filename }}</span>
          <span v-if="item.status === 'uploading'" class="shrink-0 text-[10px] text-brand-600">
            DeepSeek 解析中...
          </span>
          <span v-else-if="item.status === 'error'" class="shrink-0 text-[10px] text-rose-600">
            解析失败
          </span>
          <span v-else class="shrink-0 font-mono text-[10px] text-slate-400 tabular-nums">
            {{ formatFileSize(item.fileSize) }}
          </span>

          <button
            type="button"
            aria-label="移除附件"
            class="flex h-4 w-4 shrink-0 cursor-pointer items-center justify-center rounded border-none bg-transparent text-slate-400 hover:bg-slate-200/70 hover:text-slate-700"
            @click="removeAttachment(item.localId)"
          >
            <x :size="11" aria-hidden="true" />
          </button>
        </div>
      </el-tooltip>
    </div>

    <!-- 主输入容器（复刻 DeepSeek 网页版圆润卡片与底部工具栏风格） -->
    <div
      class="rounded-2xl border border-slate-200/90 bg-white shadow-2xs transition-colors focus-within:border-[#4D6BFE]/50 focus-within:ring-2 focus-within:ring-[#4D6BFE]/10"
    >
      <textarea
        ref="textareaRef"
        v-model="inputText"
        rows="2"
        :disabled="disabled"
        :placeholder="
          focusContext
            ? '告诉 DeepSeek 如何修改当前聚焦试题（Enter 发送，Shift+Enter 换行）'
            : '给 DeepSeek 发送消息，或粘贴参考文件（Enter 发送，Shift+Enter 换行）'
        "
        class="block max-h-40 min-h-[58px] w-full resize-none border-none bg-transparent px-3.5 pt-3 pb-1.5 text-[13px] leading-relaxed text-slate-800 placeholder:text-slate-400 focus:outline-none disabled:cursor-not-allowed disabled:opacity-60"
        @keydown="handleKeydown"
        @paste="handlePaste"
      ></textarea>

      <!-- 底部工具条：左下深度思考/智能搜索圆润药丸，右下附件与圆形发送按钮 -->
      <div class="flex items-center justify-between gap-2 px-3 pt-1 pb-2.5">
        <div class="flex flex-wrap items-center gap-1.5">
          <button
            type="button"
            :aria-pressed="thinkingEnabled"
            :disabled="disabled"
            title="开启后模型将先进行深度推理再输出答案与改题提案"
            class="inline-flex h-8 cursor-pointer items-center gap-1.5 rounded-full border px-3 text-xs font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-40"
            :class="
              thinkingEnabled
                ? 'border-[#4D6BFE]/35 bg-[#4D6BFE]/10 text-[#4D6BFE]'
                : 'border-slate-200 bg-white text-slate-700 hover:border-slate-300 hover:bg-slate-50'
            "
            @click="toggleThinking"
          >
            <deep-think-icon :size="15" />
            <span>深度思考</span>
          </button>

          <button
            type="button"
            :aria-pressed="webSearchEnabled"
            :disabled="disabled"
            title="开启后允许 AI 联网检索最新科技前沿情境、课标资料或读取链接（需配合深度思考）"
            class="inline-flex h-8 cursor-pointer items-center gap-1.5 rounded-full border px-3 text-xs font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-40"
            :class="
              webSearchEnabled
                ? 'border-[#4D6BFE]/35 bg-[#4D6BFE]/10 text-[#4D6BFE]'
                : 'border-slate-200 bg-white text-slate-700 hover:border-slate-300 hover:bg-slate-50'
            "
            @click="toggleWebSearch"
          >
            <globe :size="14" aria-hidden="true" />
            <span>智能搜索</span>
          </button>
        </div>

        <div class="flex shrink-0 items-center gap-1.5">
          <input
            ref="fileInputRef"
            type="file"
            multiple
            :accept="ACCEPT_ATTR"
            class="hidden"
            @change="handleSelectFiles"
          />

          <el-tooltip
            content="上传参考资料（PDF / Word / PPT / Excel / TXT / MD / 图片）"
            placement="top"
          >
            <button
              type="button"
              :disabled="disabled || streaming"
              aria-label="上传参考文件"
              class="inline-flex h-8 w-8 cursor-pointer items-center justify-center rounded-full border-none bg-transparent text-slate-500 transition-colors hover:bg-slate-100 hover:text-slate-800 disabled:cursor-not-allowed disabled:opacity-40"
              @click="triggerFilePicker"
            >
              <paperclip :size="16" aria-hidden="true" />
            </button>
          </el-tooltip>

          <button
            v-if="streaming"
            type="button"
            title="停止生成"
            aria-label="停止生成"
            class="inline-flex h-8 cursor-pointer items-center gap-1 rounded-full border border-rose-200 bg-rose-50 px-3 text-xs font-medium text-rose-700 transition-colors hover:bg-rose-100"
            @click="emit('stop')"
          >
            <square :size="11" class="fill-current" aria-hidden="true" />
            <span>停止</span>
          </button>

          <button
            v-else
            type="button"
            :disabled="!canSend"
            :title="hasUploadingAttachment ? '请等待参考文件解析完成' : '发送消息 (Enter)'"
            aria-label="发送消息"
            class="inline-flex h-8 w-8 cursor-pointer items-center justify-center rounded-full border-none bg-[#4D6BFE] text-white shadow-2xs transition-colors hover:bg-[#3B5BFC] disabled:cursor-not-allowed disabled:bg-[#4D6BFE]/35 disabled:text-white"
            @click="submitMessage()"
          >
            <arrow-up :size="16" aria-hidden="true" />
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
