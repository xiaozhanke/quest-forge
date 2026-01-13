<script setup lang="ts">
import { BrainCircuit, Key, RefreshCw, Wallet } from 'lucide-vue-next'
import { getAiCredential, saveAiCredential, getDeepSeekBalance } from '@/api/ai-credential'
import type { AiCredentialForm, DeepSeekBalance } from '@/types/ai-credential'
import type { FormInstance, FormRules } from 'element-plus'

defineOptions({
  name: 'UserKey',
})

const emit = defineEmits<{
  (e: 'close'): void
}>()

const formRef = ref<FormInstance>()
const form = reactive<AiCredentialForm>({
  apiKey: '',
})
const originalApiKey = ref('')
const saving = ref(false)
const loadingCredential = ref(false)
const loadingBalance = ref(false)
const balance = ref<DeepSeekBalance | null>(null)

// 表单校验规则
const rules = reactive<FormRules<AiCredentialForm>>({
  apiKey: [
    { required: true, message: '请输入 API Key', trigger: 'blur' },
    { min: 10, message: 'API Key 长度不能少于 10 个字符', trigger: 'blur' },
    { pattern: /^sk-/, message: 'API Key 应以 sk- 开头', trigger: 'blur' },
  ],
})

// 是否已配置
const isConfigured = computed(() => !!originalApiKey.value)

// 是否有修改
const hasChanges = computed(() => form.apiKey !== originalApiKey.value)

// 加载凭证
const loadCredential = async () => {
  loadingCredential.value = true
  try {
    const res = await getAiCredential()
    originalApiKey.value = res.apiKey || ''
    form.apiKey = res.apiKey || ''
  } catch {
  } finally {
    loadingCredential.value = false
  }
}

// 加载余额
const loadBalance = async () => {
  loadingBalance.value = true
  try {
    const res = await getDeepSeekBalance()
    balance.value = res
  } catch {
    balance.value = null
  } finally {
    loadingBalance.value = false
  }
}

// 保存配置
const handleSaveConfig = async () => {
  // 表单校验
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    await saveAiCredential(form)
    ElMessage.success('API Key 已保存')

    // 保存成功后重新加载凭证（获取脱敏后的值）和余额
    await loadCredential()
    await loadBalance()
  } catch {
    ElMessage.error('保存失败，请重试')
  } finally {
    saving.value = false
  }
}

// 刷新余额
const handleRefreshBalance = async () => {
  await loadBalance()
}

// 初始化
onMounted(async () => {
  await loadCredential()
  if (isConfigured.value) {
    await loadBalance()
  }
})
</script>

<template>
  <div class="flex flex-col gap-6">
    <!-- API Key 输入 -->
    <div>
      <div class="mb-2 flex items-center gap-2 text-sm font-semibold text-slate-700">
        <brain-circuit :size="16" class="text-brand-600" />
        DeepSeek API Key
      </div>
      <p class="mb-3 text-xs text-slate-500">用于调用 AI 模型进行试题解析和标注。请确保您的 Key 余额充足。</p>
      <el-form ref="formRef" :model="form" :rules="rules" @submit.prevent>
        <el-form-item prop="apiKey" class="mb-0!">
          <el-input
            v-model="form.apiKey"
            :disabled="loadingCredential"
            class="font-mono"
            placeholder="sk-..."
            autocomplete="off"
          >
            <template #prefix>
              <key :size="16" class="text-slate-400" />
            </template>
          </el-input>
        </el-form-item>
      </el-form>
    </div>

    <!-- 余额显示 -->
    <div v-if="isConfigured" class="rounded-xl border border-slate-100 bg-slate-50 p-4">
      <div class="mb-3 flex items-center justify-between">
        <span class="flex items-center gap-2 text-sm font-semibold text-slate-700">
          <wallet :size="16" class="text-green-600" />
          账户余额
        </span>
        <button
          class="hover:text-brand-600 flex cursor-pointer items-center gap-1 border-none bg-transparent text-xs text-slate-400 transition-colors"
          :disabled="loadingBalance"
          @click="handleRefreshBalance"
        >
          <refresh-cw :size="12" :class="{ 'animate-spin': loadingBalance }" />
          刷新
        </button>
      </div>

      <div v-if="loadingBalance" class="py-4 text-center text-sm text-slate-400">加载中...</div>
      <div v-else-if="balance" class="grid grid-cols-3 gap-4">
        <div>
          <div class="mb-1 text-xs text-slate-500">总余额</div>
          <div class="text-xl font-bold text-slate-900">
            ¥{{ balance.totalBalance }} <span class="text-sm font-normal text-slate-400">{{ balance.currency }}</span>
          </div>
        </div>
        <div>
          <div class="mb-1 text-xs text-slate-500">赠金余额</div>
          <div class="text-xl font-bold text-slate-900">
            ¥{{ balance.grantedBalance }} <span class="text-sm font-normal text-slate-400">{{ balance.currency }}</span>
          </div>
        </div>
        <div>
          <div class="mb-1 text-xs text-slate-500">充值余额</div>
          <div class="text-xl font-bold text-slate-900">
            ¥{{ balance.toppedUpBalance }}
            <span class="text-sm font-normal text-slate-400">{{ balance.currency }}</span>
          </div>
        </div>
      </div>
      <div v-else class="py-2 text-center text-sm text-slate-400">暂无余额信息</div>
    </div>

    <!-- 按钮区域 -->
    <div class="flex justify-end gap-3 border-t border-slate-100 pt-4">
      <el-button text @click="emit('close')">关闭</el-button>
      <el-button type="primary" size="large" :loading="saving" :disabled="!hasChanges" @click="handleSaveConfig">
        保存配置
      </el-button>
    </div>
  </div>
</template>
