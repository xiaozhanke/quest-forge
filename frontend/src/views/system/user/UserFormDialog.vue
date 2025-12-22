<script setup lang="ts">
import { UserCog, Check, X } from 'lucide-vue-next'
import { createUser, updateUser } from '@/api/user'
import type { FormInstance, FormRules } from 'element-plus'
import type { UserForm, UserRole } from '@/types/user'

const props = defineProps<{
  title: string
  editMode: boolean
  formData: UserForm
  roleList: UserRole[]
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'success'): void
}>()

const formRef = ref<FormInstance>()
const form = reactive<UserForm>({ ...props.formData })

watch(
  () => props.formData,
  (newVal) => {
    Object.assign(form, newVal)
  },
  { deep: true },
)

const rules = reactive<FormRules<UserForm>>({
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  nickname: [{ required: true, message: '请输入用户昵称', trigger: 'blur' }],
  password: [
    {
      validator: (rule, value, callback) => {
        if (!props.editMode && !value) {
          callback(new Error('创建用户时密码不能为空'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' }],
  roles: [{ type: 'array', required: true, message: '请至少选择一个角色', trigger: 'change' }],
})

const handleClose = () => {
  emit('update:modelValue', false)
}

const handleSubmit = async () => {
  await formRef.value?.validate(async (valid) => {
    if (valid) {
      const submitData = { ...form }
      if (props.editMode && form.id) {
        if (!submitData.password) delete submitData.password
        await updateUser(form.id, submitData)
        ElMessage.success('更新成功')
      } else {
        await createUser(submitData)
        ElMessage.success('创建成功')
      }
      emit('success')
      handleClose()
    }
  })
}

const toggleRole = async (roleCode: string) => {
  const roles = form.roles || []
  if (roles.includes(roleCode)) {
    form.roles = roles.filter((c) => c !== roleCode)
  } else {
    form.roles = [...roles, roleCode]
  }
  await formRef.value?.validateField('roles')
}
</script>

<template>
  <el-dialog
    class="user-form-dialog max-h-[90vh]! w-[calc(100%-2rem)]! max-w-lg!"
    header-class="p-0!"
    body-class="p-0!"
    footer-class="p-0!"
    align-center
    :show-close="false"
    @close="handleClose"
  >
    <template #header>
      <div class="flex shrink-0 items-center justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
        <h3 class="flex items-center gap-2 text-base font-bold text-slate-800">
          <user-cog :size="18" class="text-slate-500" />
          {{ title }}
        </h3>
        <button
          class="flex cursor-pointer border-none bg-transparent p-0 text-slate-400 transition-colors hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" />
        </button>
      </div>
    </template>

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      class="flex flex-col gap-3 p-6"
      autocomplete="off"
    >
      <div class="flex gap-4">
        <el-form-item prop="username" class="flex-1">
          <template #label>
            <span class="text-sm font-bold text-slate-700">用户名</span>
            <span class="ml-1 text-xs font-normal text-slate-400">(登录账号)</span>
          </template>
          <el-input
            v-model="form.username"
            :disabled="editMode"
            placeholder="e.g. john_doe"
            class="font-mono"
            autocomplete="off"
            name="username_input"
          />
        </el-form-item>
        <el-form-item prop="nickname" class="flex-1">
          <template #label>
            <span class="text-sm font-bold text-slate-700">用户昵称</span>
            <span class="ml-1 text-xs font-normal text-slate-400">(显示名)</span>
          </template>
          <el-input v-model="form.nickname" placeholder="e.g. 张三" autocomplete="off" />
        </el-form-item>
      </div>

      <div class="flex gap-4">
        <el-form-item prop="phone" class="flex-1">
          <template #label> <span class="text-sm font-bold text-slate-700">手机号码</span> </template>
          <el-input v-model="form.phone" placeholder="11位手机号" autocomplete="off" />
        </el-form-item>
        <el-form-item prop="email" class="flex-1">
          <template #label> <span class="text-sm font-bold text-slate-700">电子邮箱</span> </template>
          <el-input v-model="form.email" placeholder="电子邮箱地址" autocomplete="off" />
        </el-form-item>
      </div>

      <!-- 角色选择 -->
      <el-form-item prop="roles">
        <template #label>
          <span class="text-sm font-bold text-slate-700">角色分配</span>
          <span class="ml-1 text-xs font-normal text-slate-400">(可多选)</span>
        </template>
        <div class="flex w-full gap-3">
          <button
            v-for="role in roleList"
            :key="role.code"
            type="button"
            class="flex flex-1 cursor-pointer items-center justify-center gap-1.5 rounded-lg border px-3 py-1.5 text-sm font-medium transition-all"
            :class="[
              form.roles?.includes(role.code)
                ? 'bg-brand-50 border-brand-200 text-brand-700 ring-brand-200 shadow-sm ring-1'
                : 'border-slate-200 bg-white text-slate-500 hover:bg-slate-50',
            ]"
            @click="toggleRole(role.code)"
          >
            <check v-if="form.roles?.includes(role.code)" :size="14" />
            {{ role.name }}
          </button>
        </div>
      </el-form-item>

      <el-form-item v-if="!editMode" prop="password">
        <template #label> <span class="text-sm font-bold text-slate-700">登录密码</span> </template>
        <el-input
          v-model="form.password"
          type="password"
          show-password
          placeholder="设置初始密码"
          autocomplete="new-password"
          name="password_input"
        />
      </el-form-item>

      <el-form-item v-if="editMode" prop="status">
        <template #label> <span class="text-sm font-bold text-slate-700">账户状态</span> </template>
        <div class="w-full">
          <el-radio-group v-model="form.status" class="flex w-full">
            <el-radio-button value="ENABLED" class="status-btn-enabled flex-1">正常</el-radio-button>
            <el-radio-button value="DISABLED" class="status-btn-disabled flex-1">停用</el-radio-button>
            <el-radio-button value="LOCKED" class="status-btn-locked flex-1">锁定</el-radio-button>
          </el-radio-group>
        </div>
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="flex w-full justify-end gap-2 border-t border-slate-100 bg-slate-50 px-6 py-4">
        <el-button text @click="handleClose">取消</el-button>
        <el-button type="primary" @click="handleSubmit">保存用户</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style lang="scss">
.user-form-dialog {
  .el-radio-group {
    display: flex;
    .el-radio-button {
      flex: 1;
      .el-radio-button__inner {
        width: 100%;
        border-radius: 0;
        padding: 0.625rem;
      }
      &:first-child .el-radio-button__inner {
        border-radius: 0.5rem 0 0 0.5rem;
      }
      &:last-child .el-radio-button__inner {
        border-radius: 0 0.5rem 0.5rem 0;
      }

      &.status-btn-enabled.is-active .el-radio-button__inner {
        background-color: var(--color-emerald-500);
        border-color: var(--color-emerald-500);
        color: #ffffff;
        box-shadow: none;
      }
      &.status-btn-disabled.is-active .el-radio-button__inner {
        background-color: var(--color-slate-400);
        border-color: var(--color-slate-400);
        color: #ffffff;
        box-shadow: none;
      }
      &.status-btn-locked.is-active .el-radio-button__inner {
        background-color: var(--color-orange-500);
        border-color: var(--color-orange-500);
        color: #ffffff;
        box-shadow: none;
      }
    }
  }
}
</style>
