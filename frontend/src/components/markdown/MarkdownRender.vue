<script setup lang="ts">
import MarkdownIt from 'markdown-it'
import mk from '@traptitech/markdown-it-katex'
import DOMPurify from 'dompurify'
import 'katex/dist/katex.min.css'

defineOptions({
  name: 'MarkdownRender',
})

const props = defineProps<{
  // Markdown 文本
  content: string
  // 是否禁用列表渲染（慎用，会导致所有 - point, 1. list 都失效）
  disableList?: boolean
  // 主题配色，默认 slate
  theme?: 'slate' | 'black'
}>()

// 计算主题类名
const themeClass = computed(() => (props.theme === 'black' ? 'prose-black' : 'prose-slate'))

// 初始化 Markdown 解析器
const md = new MarkdownIt({
  html: true, // 允许 HTML 标签
  breaks: true, // 换行符转换为 <br>
  linkify: true, // 自动识别链接
  typographer: true, // 优化排版
})

// 加载 KaTeX 插件
md.use(mk)

// 根据 prop 禁用列表渲染
if (props.disableList) {
  md.disable(['list'])
}

const htmlContent = computed(() => {
  // 先把 Markdown 转为 原始 HTML (此时包含潜在危险代码)
  const rawHtml = md.render(props.content || '')
  // 使用 DOMPurify 进行清洗 (移除 <script> 等危险标签)
  // 配置项说明：
  // ADD_TAGS: 如果公式渲染使用了特殊标签（如 mathml），需要加在这里防止被洗掉
  // ADD_ATTR: 允许 target="_blank" 等属性
  return DOMPurify.sanitize(rawHtml, {
    ADD_TAGS: ['iframe'], // 如果你需要允许视频嵌入，可以在这里加 iframe
    ADD_ATTR: ['target'], // 允许链接在新窗口打开
  })
})
</script>

<template>
  <article
    :class="[
      'prose prose-p:leading-relaxed prose-img:max-h-80 prose-img:inline-block prose-table:border prose-table:border-collapse prose-table:text-sm prose-th:bg-gray-100 prose-th:border prose-th:border-gray-300 prose-td:border prose-td:border-gray-300 max-w-none',
      themeClass,
    ]"
    v-html="htmlContent"
  ></article>
</template>
