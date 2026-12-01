<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { ArrowRight, Lock, User } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import type { LoginForm } from '@/types/auth'

defineOptions({
  name: 'PasswordLogin',
})

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const loginFormRef = ref<FormInstance>()

const loginForm = reactive<LoginForm>({
  username: '',
  password: '',
})

const loginRules = reactive<FormRules<LoginForm>>({
  username: [{ required: true, message: '用户名不能为空', trigger: 'blur' }],
  password: [{ required: true, message: '密码不能为空', trigger: 'blur' }],
})

const isLoading = ref(false)

/** 校验并归一化登录成功后的跳转路径，拒绝外链与 /login 死循环 */
function resolveSafeRedirectPath(rawPath: unknown): string {
  if (
    typeof rawPath !== 'string' ||
    !rawPath.startsWith('/') ||
    rawPath.startsWith('//') ||
    rawPath.startsWith('/login')
  ) {
    return '/'
  }
  return rawPath
}

const handleLogin = async () => {
  if (isLoading.value || !loginFormRef.value) {
    return
  }

  const valid = await loginFormRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }

  isLoading.value = true
  try {
    await authStore.login({
      username: loginForm.username.trim(),
      password: loginForm.password,
    })
    await router.replace(resolveSafeRedirectPath(route.query.redirect))
  } catch {
    // 认证与网络异常已由 request.ts 全局响应拦截器统一提示
  } finally {
    isLoading.value = false
  }
}
</script>

<template>
  <div class="w-full">
    <div class="mb-10">
      <h2 class="mb-2 text-3xl font-bold text-slate-900">试题熔炉</h2>
      <p class="text-slate-500">请登录您的账户以继续</p>
    </div>

    <el-form
      ref="loginFormRef"
      :model="loginForm"
      :rules="loginRules"
      label-position="top"
      hide-required-asterisk
      class="flex flex-col gap-6"
      @submit.prevent="handleLogin"
    >
      <el-form-item prop="username">
        <template #label>
          <span class="text-sm font-bold text-slate-700">用户名</span>
        </template>
        <el-input
          v-model="loginForm.username"
          name="username"
          autocomplete="username"
          autocapitalize="none"
          autocorrect="off"
          spellcheck="false"
          enterkeyhint="next"
          placeholder="请输入用户名"
          size="large"
          clearable
        >
          <template #prefix>
            <user :size="18" class="text-slate-500" aria-hidden="true" />
          </template>
        </el-input>
      </el-form-item>

      <el-form-item prop="password">
        <template #label>
          <span class="text-sm font-bold text-slate-700">密码</span>
        </template>
        <el-input
          v-model="loginForm.password"
          name="password"
          type="password"
          autocomplete="current-password"
          enterkeyhint="done"
          placeholder="请输入密码"
          size="large"
          show-password
          clearable
        >
          <template #prefix>
            <lock :size="18" class="text-slate-500" aria-hidden="true" />
          </template>
        </el-input>
      </el-form-item>

      <el-button type="primary" size="large" native-type="submit" :loading="isLoading" class="w-full font-bold!">
        <div class="flex items-center gap-2">
          <span class="inline">登录系统</span>
          <arrow-right :size="18" aria-hidden="true" />
        </div>
      </el-button>
    </el-form>
  </div>
</template>
