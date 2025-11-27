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
  <div class="space-y-6 animate-fade-in">
    <div>
      <label class="block text-sm font-semibold text-slate-700 mb-2 flex items-center gap-2">
        <brain-circuit :size="16" class="text-brand-600" />
        DeepSeek API Key
      </label>
      <p class="text-xs text-slate-500 mb-3">用于调用 AI 模型进行试题解析和标注。请确保您的 Key 余额充足。</p>
      <div class="relative">
        <div class="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-slate-400">
          <key :size="16" />
        </div>
        <input
          v-model="apiKey"
          :type="showKey ? 'text' : 'password'"
          class="block w-full pl-10 pr-10 py-2.5 bg-slate-50 border border-slate-200 rounded-lg text-sm focus:ring-2 ring-brand-100 focus:border-brand-400 outline-none transition-all font-mono text-slate-600"
        />
        <button
          class="absolute inset-y-0 right-0 pr-3 flex items-center text-slate-400 hover:text-brand-600 border-none bg-transparent cursor-pointer"
          @click="showKey = !showKey"
        >
          <unlock v-if="showKey" :size="16" />
          <lock v-else :size="16" />
        </button>
      </div>
    </div>

    <!-- 底部按钮 -->
    <div class="mt-6 pt-4 border-t border-slate-100 flex justify-end gap-3">
      <button
        class="px-4 py-2 text-slate-600 rounded-lg text-sm font-medium hover:bg-slate-200 transition-colors bg-transparent border border-transparent hover:border-slate-200 cursor-pointer"
        @click="emit('close')"
      >
        关闭
      </button>
      <button
        class="px-6 py-2 bg-brand-600 text-white rounded-lg text-sm font-medium hover:bg-brand-700 shadow-lg shadow-brand-200 border-none cursor-pointer transition-all"
        @click="handleSaveConfig"
      >
        保存配置
      </button>
    </div>
  </div>
</template>
