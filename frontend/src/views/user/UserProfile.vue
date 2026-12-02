<script setup lang="ts">
import { Camera } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { updateCurrentUserProfile } from '@/api/user'
import type { FormInstance, FormRules, UploadProps } from 'element-plus'
import type { UserProfile } from '@/types/auth'

const authStore = useAuthStore()

const formRef = ref<FormInstance>()
const form = reactive<UserProfile>({} as UserProfile)
const formRules = reactive<FormRules>({
  nickname: [{ required: true, message: '用户昵称不能为空', trigger: 'blur' }],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '请输入有效的手机号码', trigger: 'blur' }],
  email: [{ type: 'email', message: '请输入有效的电子邮箱地址', trigger: 'blur' }],
})

// 初始化数据
const initData = () => {
  if (authStore.profile) {
    Object.assign(form, {
      ...authStore.profile,
      roles: authStore.profile?.roles?.map((role) => role.code) || [],
    })
  }
}

// 监听 Store 变化，确保数据同步
watch(
  () => authStore.profile,
  (val) => {
    if (val) {
      Object.assign(form, {
        ...val,
        roles: val.roles?.map((role) => role.code) || [],
      })
    }
  },
  { deep: true },
)

// 头像颜色逻辑
const getAvatarColorClass = (str: string) => {
  const colors = [
    'bg-brand-500',
    'bg-purple-500',
    'bg-green-500',
    'bg-orange-500',
    'bg-indigo-500',
    'bg-pink-500',
    'bg-teal-500',
    'bg-cyan-500',
  ]
  let hash = 0
  for (let i = 0; i < str.length; i++) {
    hash = str.charCodeAt(i) + ((hash << 5) - hash)
  }
  return colors[Math.abs(hash) % colors.length]
}

const avatarColor = computed(() => {
  const nickname = form.nickname || authStore.profile?.nickname
  return nickname ? getAvatarColorClass(nickname) : 'bg-slate-500'
})

// 头像上传
const handleAvatarUpload: UploadProps['httpRequest'] = (options) => {
  const file = options.file
  return new Promise<void>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = (event) => {
      if (form) {
        form.avatar = event.target?.result as string
      }
      resolve()
    }
    reader.onerror = () => {
      ElMessage.error('图片读取失败')
      reject(new Error('Read file error'))
    }
    reader.readAsDataURL(file)
  })
}

const beforeAvatarUpload: UploadProps['beforeUpload'] = (rawFile) => {
  if (rawFile.type !== 'image/jpeg' && rawFile.type !== 'image/png') {
    ElMessage.error('头像图片必须是 JPG 或 PNG 格式！')
    return false
  } else if (rawFile.size / 1024 / 1024 > 5) {
    ElMessage.error('头像图片大小不能超过 5MB！')
    return false
  }
  return true
}

const handleSaveProfile = async () => {
  if (!authStore.profile?.id) return
  await formRef.value?.validate(async (valid) => {
    if (valid) {
      const payload = { ...form }
      if (!payload.phone) payload.phone = null
      if (!payload.email) payload.email = null
      await updateCurrentUserProfile(payload)
      ElMessage.success('个人信息已更新')
      await authStore.fetchUserProfile()
    }
  })
}

const emit = defineEmits<{
  (e: 'close'): void
}>()

onMounted(() => {
  initData()
})
</script>

<template>
  <div class="flex flex-col gap-6">
    <div class="flex items-center gap-4">
      <el-upload
        class="avatar-uploader group relative h-20 w-20 shrink-0 cursor-pointer overflow-hidden rounded-full [&_.el-upload]:h-full [&_.el-upload]:w-full"
        :auto-upload="true"
        :show-file-list="false"
        :before-upload="beforeAvatarUpload"
        :http-request="handleAvatarUpload"
        accept="image/jpeg,image/png"
      >
        <div class="relative flex h-20 w-20 items-center justify-center overflow-hidden rounded-full">
          <img
            v-if="form.avatar || authStore.profile?.avatar"
            :src="form.avatar || authStore.profile?.avatar"
            width="80"
            height="80"
            alt="用户头像"
            class="h-full w-full object-cover transition-opacity group-hover:opacity-75 group-has-[:focus-visible]:opacity-75"
          />
          <div
            v-else
            class="flex h-full w-full shrink-0 items-center justify-center text-3xl leading-none font-bold text-white transition-opacity select-none group-hover:opacity-75 group-has-[:focus-visible]:opacity-75"
            :class="avatarColor"
          >
            {{ (form.nickname || authStore.profile?.nickname)?.[0]?.toUpperCase() }}
          </div>

          <div
            class="absolute inset-0 flex items-center justify-center bg-black/30 opacity-0 transition-opacity group-hover:opacity-100 group-has-[:focus-visible]:opacity-100 [@media(hover:none)]:opacity-100"
          >
            <camera class="h-6 w-6 text-white" aria-hidden="true" />
          </div>
        </div>
      </el-upload>

      <div>
        <h4 class="text-lg font-bold text-slate-800">
          {{ form.nickname || authStore.profile?.nickname }}
        </h4>
        <p class="font-mono text-sm text-slate-500">@{{ form.username || authStore.profile?.username }}</p>
        <div class="mt-1 flex gap-1">
          <span
            v-for="role in authStore.profile?.roles"
            :key="role.code"
            class="rounded-md border border-slate-200 bg-slate-100 px-2 py-0.5 text-[10px] font-bold tracking-wider text-slate-600"
          >
            {{ role.name }}
          </span>
        </div>
      </div>
    </div>

    <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" hide-required-asterisk>
      <div class="grid grid-cols-1 gap-6">
        <el-form-item label="昵称 (显示名)" prop="nickname">
          <template #label>
            <span class="block text-xs font-bold text-slate-500">昵称 (显示名)</span>
          </template>
          <el-input v-model="form.nickname" placeholder="昵称 (显示名)" clearable />
        </el-form-item>

        <div class="grid grid-cols-1 gap-6 sm:grid-cols-2">
          <el-form-item label="手机号码" prop="phone">
            <template #label>
              <span class="block text-xs font-bold text-slate-500">手机号码</span>
            </template>
            <el-input v-model="form.phone" placeholder="手机号码" clearable />
          </el-form-item>

          <el-form-item label="电子邮箱" prop="email">
            <template #label>
              <span class="block text-xs font-bold text-slate-500">电子邮箱</span>
            </template>
            <el-input v-model="form.email" placeholder="电子邮箱" clearable />
          </el-form-item>
        </div>

        <el-form-item label="个人简介" prop="description">
          <template #label>
            <span class="block text-xs font-bold text-slate-500">个人简介</span>
          </template>
          <el-input
            v-model="form.description"
            type="textarea"
            :autosize="{ minRows: 2 }"
            placeholder="介绍一下自己..."
            resize="none"
          />
        </el-form-item>
      </div>
    </el-form>

    <div class="flex justify-end gap-3 border-t border-slate-100 pt-4">
      <el-button text @click="emit('close')">关闭</el-button>
      <el-button type="primary" size="large" @click="handleSaveProfile">保存资料</el-button>
    </div>
  </div>
</template>
