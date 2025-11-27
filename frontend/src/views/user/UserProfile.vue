<script setup lang="ts">
import { Camera } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { updateCurrentUserProfile } from '@/api/user'
import type { UserForm } from '@/types/user'
import type { FormInstance, FormRules, UploadProps } from 'element-plus'

const authStore = useAuthStore()

// 个人资料数据
const formRef = ref<FormInstance>()
const form = reactive<Partial<UserForm>>({})

// 初始化数据
const initData = () => {
  if (authStore.profile) {
    const { roles, ...rest } = authStore.profile
    Object.assign(form, {
      ...rest,
      roles: roles.map((r) => r.code),
    })
  }
}

onMounted(() => {
  initData()
})

// 监听 Store 变化，确保数据同步
watch(
  () => authStore.profile,
  (val) => {
    if (val) {
      const { roles, ...rest } = val
      Object.assign(form, {
        ...rest,
        roles: roles.map((r) => r.code),
      })
    }
  },
  { deep: true },
)

const rules = reactive<FormRules>({
  nickname: [{ required: true, message: '用户昵称不能为空', trigger: 'blur' }],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '请输入有效的手机号码', trigger: 'blur' }],
  email: [{ type: 'email', message: '请输入有效的电子邮箱地址', trigger: 'blur' }],
})

// 头像颜色逻辑
const getAvatarColorClass = (str: string) => {
  const colors = [
    'bg-blue-500',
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
      await updateCurrentUserProfile(form as UserForm)
      ElMessage.success('个人信息已更新')
      // 更新本地 Store
      if (authStore.profile) {
        authStore.profile.nickname = form.nickname || authStore.profile.nickname
        authStore.profile.email = form.email
        authStore.profile.phone = form.phone
        authStore.profile.avatar = form.avatar
      }
    }
  })
}

const emit = defineEmits<{
  (e: 'close'): void
}>()
</script>

<template>
  <div class="space-y-6 animate-fade-in">
    <div class="flex items-center gap-4 mb-6">
      <el-upload
        class="avatar-uploader w-20 h-20 rounded-full overflow-hidden relative group cursor-pointer"
        :auto-upload="true"
        :show-file-list="false"
        :before-upload="beforeAvatarUpload"
        :http-request="handleAvatarUpload"
        accept="image/jpeg,image/png"
      >
        <img
          v-if="form.avatar || authStore.profile?.avatar"
          :src="form.avatar || authStore.profile?.avatar"
          class="w-full h-full object-cover transition-opacity group-hover:opacity-75"
        />
        <div
          v-else
          class="w-full h-full flex items-center justify-center text-3xl text-white font-bold shrink-0 transition-opacity group-hover:opacity-75"
          :class="avatarColor"
        >
          {{ (form.nickname || authStore.profile?.nickname)?.[0]?.toUpperCase() }}
        </div>

        <!-- 悬停遮罩 -->
        <div
          class="absolute inset-0 flex items-center justify-center bg-black/30 opacity-0 group-hover:opacity-100 transition-opacity"
        >
          <camera class="text-white w-6 h-6" />
        </div>
      </el-upload>

      <div>
        <h4 class="font-bold text-slate-800 text-lg">
          {{ form.nickname || authStore.profile?.nickname }}
        </h4>
        <p class="text-slate-500 text-sm font-mono">@{{ form.username || authStore.profile?.username }}</p>
        <div class="flex gap-1 mt-1">
          <span
            v-for="role in authStore.profile?.roles"
            :key="role.code"
            class="px-2 py-0.5 rounded-md text-[10px] uppercase tracking-wider font-bold border bg-slate-100 text-slate-600 border-slate-200"
          >
            {{ role.name }}
          </span>
        </div>
      </div>
    </div>

    <el-form ref="formRef" :model="form" :rules="rules" label-position="top" hide-required-asterisk>
      <div class="grid grid-cols-1 gap-5">
        <el-form-item label="昵称 (显示名)" prop="nickname">
          <template #label>
            <span class="block text-xs font-bold text-slate-500 uppercase mb-1">昵称 (显示名)</span>
          </template>
          <el-input v-model="form.nickname" class="custom-input" />
        </el-form-item>

        <el-form-item label="个人简介" prop="description">
          <template #label>
            <span class="block text-xs font-bold text-slate-500 uppercase mb-1">个人简介</span>
          </template>
          <el-input
            v-model="form.description"
            type="textarea"
            :autosize="{ minRows: 2 }"
            placeholder="介绍一下自己..."
            class="custom-textarea"
            resize="none"
          />
        </el-form-item>

        <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <el-form-item label="手机号码" prop="phone">
            <template #label>
              <span class="block text-xs font-bold text-slate-500 uppercase mb-1">手机号码</span>
            </template>
            <el-input v-model="form.phone" class="custom-input" />
          </el-form-item>

          <el-form-item label="电子邮箱" prop="email">
            <template #label>
              <span class="block text-xs font-bold text-slate-500 uppercase mb-1">电子邮箱</span>
            </template>
            <el-input v-model="form.email" class="custom-input" />
          </el-form-item>
        </div>
      </div>
    </el-form>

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
        @click="handleSaveProfile"
      >
        保存资料
      </button>
    </div>
  </div>
</template>

<style lang="scss" scoped>
:deep(.el-upload) {
  width: 100%;
  height: 100%;
  border-radius: 9999px; /* rounded-full */
  display: block;
  border: none;
  background: transparent;
}

/* 自定义输入框样式 */
:deep(.custom-input) {
  .el-input__wrapper {
    background-color: #f8fafc; // bg-slate-50
    box-shadow: 0 0 0 1px #e2e8f0 inset; // border-slate-200
    border-radius: 0.5rem; // rounded-lg
    padding: 0.5rem 0.75rem; // p-2
    transition: all 0.2s;

    &:hover {
      background-color: #ffffff;
      box-shadow: 0 0 0 1px #cbd5e1 inset; // slate-300
    }

    &.is-focus {
      background-color: #ffffff;
      box-shadow: 0 0 0 2px #dbeafe inset !important; // ring-brand-100
    }
  }

  .el-input__inner {
    font-size: 0.875rem; // text-sm
    color: #0f172a; // slate-900
    height: auto;
    line-height: 1.5;
  }
}

/* 自定义文本域样式 */
:deep(.custom-textarea) {
  .el-textarea__inner {
    background-color: #f8fafc;
    box-shadow: 0 0 0 1px #e2e8f0 inset;
    border-radius: 0.5rem;
    padding: 0.5rem 0.75rem;
    font-size: 0.875rem;
    color: #0f172a;
    transition: all 0.2s;

    &:hover {
      background-color: #ffffff;
      box-shadow: 0 0 0 1px #cbd5e1 inset;
    }

    &:focus {
      background-color: #ffffff;
      box-shadow: 0 0 0 2px #dbeafe inset !important;
    }
  }
}
</style>
