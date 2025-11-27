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
      <h2 class="text-3xl font-bold text-slate-900 mb-2">欢迎回来</h2>
      <p class="text-slate-500">请登录您的账户以继续</p>
    </div>

    <form class="space-y-6" @submit.prevent="handleLogin">
      <div>
        <label class="block text-sm font-bold text-slate-700 mb-2">用户名</label>
        <div class="relative">
          <div class="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-slate-400">
            <user :size="18" />
          </div>
          <input
            v-model="loginForm.username"
            type="text"
            class="w-full pl-10 pr-4 py-3 bg-white border border-slate-200 rounded-xl text-sm focus:ring-2 ring-brand-100 focus:border-brand-400 outline-none transition-all placeholder:text-slate-400 text-slate-900"
            placeholder="请输入用户名"
            required
          />
        </div>
      </div>

      <div>
        <label class="block text-sm font-bold text-slate-700 mb-2">密码</label>
        <div class="relative">
          <div class="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-slate-400">
            <lock :size="18" />
          </div>
          <input
            v-model="loginForm.password"
            type="password"
            class="w-full pl-10 pr-4 py-3 bg-white border border-slate-200 rounded-xl text-sm focus:ring-2 ring-brand-100 focus:border-brand-400 outline-none transition-all placeholder:text-slate-400 text-slate-900"
            placeholder="请输入密码"
            required
          />
        </div>
      </div>

      <div
        v-if="errorMessage"
        class="p-3 bg-red-50 border border-red-100 text-red-600 text-sm rounded-lg flex items-center gap-2 animate-slide-up"
      >
        <alert-circle :size="16" />
        {{ errorMessage }}
      </div>

      <button
        type="submit"
        :disabled="isLoading"
        class="w-full py-3 bg-brand-600 hover:bg-brand-700 text-white rounded-xl font-bold text-sm shadow-lg shadow-brand-200 transition-all transform active:scale-95 flex items-center justify-center gap-2 disabled:opacity-70 disabled:cursor-not-allowed border-none cursor-pointer"
      >
        <div v-if="isLoading" class="w-5 h-5 border-2 border-white/30 border-t-white rounded-full animate-spin"></div>
        <template v-else> 登录系统 <arrow-right :size="18" /> </template>
      </button>
    </form>
  </div>
</template>
