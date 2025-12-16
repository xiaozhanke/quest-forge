<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'
import type { LoginRequest } from '@/types/auth'
import { User, Lock, AlertCircle, ArrowRight } from 'lucide-vue-next'

const authStore = useAuthStore()

const loginForm = reactive<LoginRequest>({
  username: '',
  password: '',
})

const isLoading = ref(false)
const errorMessage = ref('')

const handleLogin = async () => {
  errorMessage.value = ''
  if (!loginForm.username || !loginForm.password) {
    errorMessage.value = '用户名和密码不能为空'
    return
  }

  isLoading.value = true
  try {
    // 用户名密码登录
    await authStore.passwordLogin(loginForm)
    // 登录成功后，触发 OAuth2 授权流程
    await authStore.oauth2Authorize()
  } catch {
    // 基于简化逻辑或 Store 错误的错误处理
    errorMessage.value = '用户名或密码错误'
  } finally {
    isLoading.value = false
  }
}
</script>

<template>
  <div class="w-full">
    <div class="mb-10">
      <h2 class="mb-2 text-3xl font-bold text-slate-900">欢迎回来</h2>
      <p class="text-slate-500">请登录您的账户以继续</p>
    </div>

    <form class="space-y-6" @submit.prevent="handleLogin">
      <div>
        <label class="mb-2 block text-sm font-bold text-slate-700">用户名</label>
        <div class="relative">
          <div class="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
            <user :size="18" />
          </div>
          <input
            v-model="loginForm.username"
            type="text"
            class="ring-brand-100 focus:border-brand-400 w-full rounded-xl border border-slate-200 bg-white py-3 pr-4 pl-10 text-sm text-slate-900 transition-all outline-none placeholder:text-slate-400 focus:ring-2"
            placeholder="请输入用户名"
            required
          />
        </div>
      </div>

      <div>
        <label class="mb-2 block text-sm font-bold text-slate-700">密码</label>
        <div class="relative">
          <div class="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
            <lock :size="18" />
          </div>
          <input
            v-model="loginForm.password"
            type="password"
            class="ring-brand-100 focus:border-brand-400 w-full rounded-xl border border-slate-200 bg-white py-3 pr-4 pl-10 text-sm text-slate-900 transition-all outline-none placeholder:text-slate-400 focus:ring-2"
            placeholder="请输入密码"
            required
          />
        </div>
      </div>

      <div
        v-if="errorMessage"
        class="animate-slide-up flex items-center gap-2 rounded-lg border border-red-100 bg-red-50 p-3 text-sm text-red-600"
      >
        <alert-circle :size="16" />
        {{ errorMessage }}
      </div>

      <button
        type="submit"
        :disabled="isLoading"
        class="bg-brand-600 hover:bg-brand-700 shadow-brand-200 flex w-full transform cursor-pointer items-center justify-center gap-2 rounded-xl border-none py-3 text-sm font-bold text-white shadow-lg transition-all active:scale-95 disabled:cursor-not-allowed disabled:opacity-70"
      >
        <div v-if="isLoading" class="h-5 w-5 animate-spin rounded-full border-2 border-white/30 border-t-white"></div>
        <template v-else> 登录系统 <arrow-right :size="18" /> </template>
      </button>
    </form>
  </div>
</template>
