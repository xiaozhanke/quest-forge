<template>
  <div class="flex flex-col items-center justify-center p-10">
    <loader-2 :size="48" class="text-brand-600 mb-6 animate-spin" />
    <p class="text-lg font-medium text-slate-600">正在验证您的身份，请稍候...</p>
  </div>
</template>

<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'
import { oidcService } from '@/services/oidcService'
import { Loader2 } from 'lucide-vue-next'

onMounted(async () => {
  // 判断当前窗口是否在 iframe 中，这是 oidc-client-ts 进行静默刷新的方式
  const isSilentRenew = window.self !== window.top

  if (isSilentRenew) {
    // 如果是在 iframe 中，说明是静默刷新，调用专门处理静默回调的方法
    try {
      await oidcService.handleSilentCallback()
    } catch (error) {
      console.error('静默刷新回调失败:', error)
    }
  } else {
    // 用户交互式登录的正常回调
    const authStore = useAuthStore()
    await authStore.handleOAuth2Callback()
  }
})
</script>
