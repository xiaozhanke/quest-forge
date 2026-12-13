<script lang="ts">
import MarkdownIt from 'markdown-it'
import mk from '@traptitech/markdown-it-katex'
import DOMPurify from 'dompurify'
import { preprocessMarkdownForRender } from '@/utils/markdown'

// 创建可复用的 Markdown 解析器单例，避免每个组件实例重复初始化开销
const createMarkdownParser = (disableList: boolean) => {
  const parser = new MarkdownIt({
    html: true, // 允许 HTML 标签
    breaks: true, // 换行符转换为 <br>
    linkify: true, // 自动识别链接
    typographer: true, // 优化排版
  }).use(mk)

  if (disableList) {
    parser.disable(['list'])
  }

  return parser
}

const defaultMd = createMarkdownParser(false)
const noListMd = createMarkdownParser(true)

// 注册一次性 DOMPurify 钩子，防止模块热更新时重复注册
const TARGET_BLANK_HOOK_KEY = Symbol.for('quest-forge.dompurify.target-blank-hook')
const domPurifyWithFlag = DOMPurify as typeof DOMPurify & Record<symbol, boolean | undefined>

if (!domPurifyWithFlag[TARGET_BLANK_HOOK_KEY]) {
  DOMPurify.addHook('afterSanitizeAttributes', (node) => {
    // 强制为所有新窗口打开的外链补充安全属性，防止 tabnabbing 攻击
    if (node.tagName === 'A' && node.getAttribute('target') === '_blank') {
      const relValues = new Set((node.getAttribute('rel') ?? '').split(/\s+/).filter(Boolean))
      relValues.add('noopener')
      relValues.add('noreferrer')
      node.setAttribute('rel', Array.from(relValues).join(' '))
    }
  })
  domPurifyWithFlag[TARGET_BLANK_HOOK_KEY] = true
}
</script>

<script setup lang="ts">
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

const htmlContent = computed(() => {
  // 复用模块级解析器单例将 Markdown 转为原始 HTML（渲染前修复中文标点加粗与损坏 LaTeX 公式）
  const parser = props.disableList ? noListMd : defaultMd
  const prepared = preprocessMarkdownForRender(props.content || '')
  const rawHtml = parser.render(prepared)
  // 使用 DOMPurify 进行清洗（严禁放行 iframe，仅保留安全链接属性 target/rel）
  return DOMPurify.sanitize(rawHtml, {
    ADD_ATTR: ['target', 'rel'],
  })
})
</script>

<template>
  <!-- eslint-disable-next-line vue/no-v-html -- 渲染前已使用 DOMPurify.sanitize 清洗 HTML，防止 XSS 攻击 -->
  <article :class="['relative prose prose-p:leading-relaxed prose-img:max-h-80 prose-table:border prose-table:border-collapse prose-table:text-base prose-th:border prose-td:border max-w-none', themeClass]" v-html="htmlContent"></article>
</template>
