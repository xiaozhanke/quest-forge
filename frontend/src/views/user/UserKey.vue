<script setup lang="ts">
import { Lock, Unlock, BrainCircuit, Key } from 'lucide-vue-next'

const showKey = ref(false)
// 模拟数据或从 Store 获取
// TODO: 实现真正管理 API key 功能
const apiKey = ref('sk-************************')

const handleSaveConfig = () => {
  ElMessage.success('系统配置已保存')
}

const emit = defineEmits<{
  (e: 'close'): void
}>()
</script>

<template>
  <div class="flex flex-col gap-6">
    <div>
      <label for="deepseek-api-key" class="mb-2 flex items-center gap-2 text-sm font-semibold text-slate-700">
        <brain-circuit :size="16" class="text-brand-600" />
        DeepSeek API Key
      </label>
      <p class="mb-3 text-xs text-slate-500">用于调用 AI 模型进行试题解析和标注。请确保您的 Key 余额充足。</p>
      <el-input id="deepseek-api-key" v-model="apiKey" :type="showKey ? 'text' : 'password'" class="font-mono">
        <template #prefix>
          <key :size="16" class="text-slate-400" />
        </template>
        <template #suffix>
          <div class="hover:text-brand-600 flex cursor-pointer items-center text-slate-400" @click="showKey = !showKey">
            <unlock v-if="showKey" :size="16" />
            <lock v-else :size="16" />
          </div>
        </template>
      </el-input>
    </div>

    <div class="flex justify-end border-t border-slate-100 pt-4">
      <el-button
        class="border-transparent! bg-transparent! text-slate-600! transition-colors! duration-300! hover:border-slate-200! hover:bg-slate-200! active:border-slate-300! active:bg-slate-300!"
        @click="emit('close')"
      >
        关闭
      </el-button>
      <el-button type="primary" size="large" @click="handleSaveConfig">保存配置</el-button>
    </div>
  </div>
</template>
