<template>
  <div class="w-full">
    <div class="mb-10">
      <h2 class="text-3xl font-bold text-slate-900 mb-2">统一认证</h2>
      <p class="text-slate-500">通过统一身份认证账户安全登录</p>
    </div>

    <div
      v-if="loginError"
      class="p-3 bg-red-50 border border-red-100 text-red-600 text-sm rounded-lg flex items-center gap-2 animate-slide-up mb-6"
    >
      <alert-circle :size="16" />
      {{ loginError }}
    </div>

    <button
      :disabled="isLoading"
      class="w-full py-3 bg-brand-600 hover:bg-brand-700 text-white rounded-xl font-bold text-sm shadow-lg shadow-brand-200 transition-all transform active:scale-95 flex items-center justify-center gap-2 disabled:opacity-70 disabled:cursor-not-allowed border-none cursor-pointer"
      @click="handleLogin"
    >
      <div v-if="isLoading" class="w-5 h-5 border-2 border-white/30 border-t-white rounded-full animate-spin"></div>
      <template v-else> 安全登录 <arrow-right :size="18" /> </template>
    </button>
  </div>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { AlertCircle, ArrowRight } from 'lucide-vue-next'

const authStore = useAuthStore()
const router = useRouter()
const isLoading = ref(false)
const loginError = ref<string | null>(null)

onMounted(async () => {
  // 确保用户信息已加载
  if (!authStore.oidcUser) {
    await authStore.loadUser()
  }
  if (authStore.isAuthenticated) {
    // 如果已授权，重定向到首页
    await router.replace('/')
  }
})

const handleLogin = async () => {
  isLoading.value = true
  loginError.value = null
  try {
    await authStore.oauth2Authorize()
  } catch (error) {
    if (error instanceof Error) {
      if (error.message.includes('Failed to fetch')) {
        loginError.value = '无法连接到认证服务器，请检查网络。'
      } else {
        loginError.value = '授权流程时发生未知错误: ' + error.message
      }
    } else {
      loginError.value = '授权流程时发生未知错误。'
    }
    isLoading.value = false
  }
}
</script>
