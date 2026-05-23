<script setup lang="ts">
defineOptions({
  name: 'StudioIndex',
})

import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import MarkdownEditor from '@/components/markdown/MarkdownEditor.vue'

const content = ref('')
const loading = ref(true)

onMounted(async () => {
  try {
    // 请求静态资源
    const res = await fetch('/ui/1.md')
    content.value = await res.text()
  } finally {
    loading.value = false
  }
})

const handleSave = () => {
  console.log('保存内容:', content.value)
  // 调用后端 API 保存...
}
</script>

<!-- <template>
  <div class="h-full w-full p-6">
    <div class="mx-auto max-w-4xl">
      <div class="mb-6">
        <h2 class="text-2xl font-bold text-slate-800">试卷工坊</h2>
        <p class="text-slate-500">渲染效果预览测试</p>
      </div>

      <div class="rounded-xl border border-slate-200 bg-white p-10 shadow-sm">
        <markdown-render :content="content" />
      </div>
    </div>
  </div>
</template> -->

<template>
  <div class="flex h-full flex-col p-6">
    <div class="mb-4 flex items-center justify-between">
      <h2 class="text-2xl font-bold text-slate-800">试题编辑工坊</h2>
      <button
        class="bg-brand-600 hover:bg-brand-700 rounded-lg px-4 py-2 text-sm font-medium text-white"
        @click="handleSave"
      >
        保存试卷
      </button>
    </div>

    <!-- 编辑器区域：必须给一个高度，否则可能撑不开 -->
    <div class="h-[calc(100vh-120px)]">
      <markdown-editor v-model="content" />
    </div>
  </div>
</template>
