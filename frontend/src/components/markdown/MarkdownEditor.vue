<script setup lang="ts">
import { Codemirror } from 'vue-codemirror'
import { markdown } from '@codemirror/lang-markdown'
import { oneDark } from '@codemirror/theme-one-dark'
import { EditorView, highlightWhitespace } from '@codemirror/view'
import { Sun, Moon, Space as SpaceIcon } from 'lucide-vue-next'
import MarkdownRender from './MarkdownRender.vue'

const props = withDefaults(
  defineProps<{
    modelValue: string
    title?: string
  }>(),
  {
    title: 'Markdown 编辑器',
  },
)

const emits = defineEmits<{
  (e: 'update:modelValue', value: string): void
}>()

// 是否为暗色模式
const isDark = ref(false)
// 是否显示空格
const showWhitespace = ref(false)

// CodeMirror 扩展配置
const extensions = computed(() => {
  const exts = [
    // 开启 Markdown 语法支持
    markdown(),
    // 自动换行，防止水平滚动条
    EditorView.lineWrapping,
  ]

  // 动态添加显示空格扩展
  if (showWhitespace.value) {
    exts.push(highlightWhitespace())
  }

  // 动态切换主题
  if (isDark.value) {
    exts.push(oneDark)
  }

  return exts
})

// CodeMirror 编辑器样式
const editorStyle = {
  // 默认高度是 auto，我们需要它撑满容器
  height: '100%',
}

// 左侧：CodeMirror 的视图实例 (用于操作编辑器内部 DOM)
const editorView = shallowRef<EditorView>()
// 右侧：预览区域的 DOM 容器
const previewRef = ref<HTMLElement | null>(null)
// 滚动锁：防止左右相互触发导致的死循环
let isScrolling = false

// 处理编辑器内容变更
const handleChange = (value: string) => {
  emits('update:modelValue', value)
}

// 处理编辑器初始化完成
const handleReady = (payload: { view: EditorView }) => {
  editorView.value = payload.view
}

// --- 滚动同步逻辑 ---

// 左侧滚动处理 (编辑器 -> 预览)
const handleEditorScroll = (e: Event) => {
  if (isScrolling) return
  isScrolling = true

  const target = e.target as HTMLElement
  // 避免除以 0 错误
  if (target.scrollHeight - target.clientHeight <= 0) {
    isScrolling = false
    return
  }

  const percentage = target.scrollTop / (target.scrollHeight - target.clientHeight)

  // 同步右侧预览区
  if (previewRef.value) {
    previewRef.value.scrollTop = percentage * (previewRef.value.scrollHeight - previewRef.value.clientHeight)
  }

  requestAnimationFrame(() => {
    isScrolling = false
  })
}

// 右侧滚动处理 (预览 -> 编辑器)
const handlePreviewScroll = (e: Event) => {
  if (isScrolling) return
  isScrolling = true

  const target = e.target as HTMLElement
  // 避免除以 0 错误
  if (target.scrollHeight - target.clientHeight <= 0) {
    isScrolling = false
    return
  }

  const percentage = target.scrollTop / (target.scrollHeight - target.clientHeight)

  // 同步左侧编辑器
  if (editorView.value) {
    const scroller = editorView.value.dom.querySelector('.cm-scroller')
    if (scroller) {
      scroller.scrollTop = percentage * (scroller.scrollHeight - scroller.clientHeight)
    }
  }

  requestAnimationFrame(() => {
    isScrolling = false
  })
}

// 监听编辑器实例变化，绑定左侧滚动事件
// 必须这样做是因为 vue-codemirror 组件本身没有暴露 scroll 事件
watch(editorView, (viewInstance) => {
  if (viewInstance) {
    const scroller = viewInstance.dom.querySelector('.cm-scroller')
    if (scroller) {
      // 防止重复绑定
      scroller.removeEventListener('scroll', handleEditorScroll)
      scroller.addEventListener('scroll', handleEditorScroll)
    }
  }
})
</script>

<template>
  <div
    class="flex h-full w-full flex-col overflow-hidden rounded-xl border transition-colors duration-300"
    :class="isDark ? 'border-slate-700 bg-slate-900 [color-scheme:dark]' : 'border-slate-200 bg-white'"
  >
    <!-- 顶部工具栏 -->
    <div
      class="flex items-center justify-between border-b px-4 py-2 transition-colors duration-300"
      :class="isDark ? 'border-slate-700 bg-slate-800' : 'border-slate-100 bg-slate-50'"
    >
      <div class="flex items-center gap-4">
        <span class="text-sm font-bold transition-colors" :class="isDark ? 'text-slate-200' : 'text-slate-700'">
          {{ props.title }}
        </span>
        <div class="hidden text-xs sm:block" :class="isDark ? 'text-slate-400' : 'text-slate-500'">
          支持 LaTeX 公式与实时预览
        </div>
      </div>

      <!-- 功能按钮组 -->
      <div class="flex items-center gap-2">
        <!-- 切换空格显示 -->
        <button
          type="button"
          class="flex h-8 w-8 cursor-pointer items-center justify-center rounded-md transition-[color,background-color,transform] active:scale-95 motion-reduce:transition-none"
          :class="[
            showWhitespace
              ? 'bg-brand-100 text-brand-600'
              : isDark
                ? 'text-slate-400 hover:bg-slate-700'
                : 'text-slate-500 hover:bg-slate-200',
          ]"
          title="显示/隐藏空格"
          aria-label="显示或隐藏空格"
          :aria-pressed="showWhitespace"
          @click="showWhitespace = !showWhitespace"
        >
          <space-icon :size="16" aria-hidden="true" />
        </button>

        <!-- 切换暗色模式 -->
        <button
          type="button"
          class="flex h-8 w-8 cursor-pointer items-center justify-center rounded-md transition-[color,background-color,transform] active:scale-95 motion-reduce:transition-none"
          :class="isDark ? 'bg-slate-700 text-yellow-400' : 'bg-slate-200 text-slate-600 hover:bg-slate-300'"
          title="切换主题"
          :aria-label="isDark ? '切换到浅色主题' : '切换到暗色主题'"
          :aria-pressed="isDark"
          @click="isDark = !isDark"
        >
          <sun v-if="isDark" :size="16" aria-hidden="true" />
          <moon v-else :size="16" aria-hidden="true" />
        </button>
      </div>
    </div>

    <!-- 主体区域 -->
    <div class="flex flex-1 overflow-hidden">
      <!-- 左侧：编辑区 -->
      <div
        class="w-1/2 border-r transition-colors"
        :class="isDark ? 'border-slate-700 bg-[#282c34]' : 'border-slate-200 bg-white'"
      >
        <codemirror
          :model-value="props.modelValue"
          :style="editorStyle"
          :extensions="extensions"
          :indent-with-tab="true"
          @change="handleChange"
          @ready="handleReady"
        />
      </div>

      <!-- 右侧：预览区 -->
      <div
        ref="previewRef"
        class="relative w-1/2 overflow-y-auto p-6 transition-colors duration-300"
        :class="isDark ? 'bg-slate-900' : 'bg-slate-50'"
        @scroll="handlePreviewScroll"
      >
        <markdown-render :content="props.modelValue" :class="{ 'dark prose-invert': isDark }" />
      </div>
    </div>
  </div>
</template>
