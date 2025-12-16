<script setup lang="ts">
import { Lock, Unlock, BrainCircuit, Key } from 'lucide-vue-next'

const showKey = ref(false)
const apiKey = ref('sk-************************') // 模拟数据或从 Store 获取（如果有）

const handleSaveConfig = () => {
  ElMessage.success('系统配置已保存')
}

const emit = defineEmits<{
  (e: 'close'): void
}>()
</script>

<template>
  <div class="space-y-6">
    <div>
      <label class="mb-2 flex items-center gap-2 text-sm font-semibold text-slate-700">
        <brain-circuit :size="16" class="text-brand-600" />
        DeepSeek API Key
      </label>
      <p class="mb-3 text-xs text-slate-500">用于调用 AI 模型进行试题解析和标注。请确保您的 Key 余额充足。</p>
      <div class="relative">
        <div class="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
          <key :size="16" />
        </div>
        <input
          v-model="apiKey"
          :type="showKey ? 'text' : 'password'"
          class="ring-brand-100 focus:border-brand-400 block w-full rounded-lg border border-slate-200 bg-slate-50 py-2.5 pr-10 pl-10 font-mono text-sm text-slate-600 transition-all outline-none focus:ring-2"
        />
        <button
          class="hover:text-brand-600 absolute inset-y-0 right-0 flex cursor-pointer items-center border-none bg-transparent pr-3 text-slate-400"
          @click="showKey = !showKey"
        >
          <unlock v-if="showKey" :size="16" />
          <lock v-else :size="16" />
        </button>
      </div>
    </div>

    <!-- 底部按钮 -->
    <div class="mt-6 flex justify-end gap-3 border-t border-slate-100 pt-4">
      <button
        class="cursor-pointer rounded-lg border border-transparent bg-transparent px-4 py-2 text-sm font-medium text-slate-600 transition-colors hover:border-slate-200 hover:bg-slate-200"
        @click="emit('close')"
      >
        关闭
      </button>
      <button
        class="bg-brand-600 hover:bg-brand-700 shadow-brand-200 cursor-pointer rounded-lg border-none px-6 py-2 text-sm font-medium text-white shadow-lg transition-all"
        @click="handleSaveConfig"
      >
        保存配置
      </button>
    </div>
  </div>
</template>
