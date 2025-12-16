<script setup lang="ts">
import { UserCog, Check, X } from 'lucide-vue-next'
import { createUser, updateUser } from '@/api/user'
import type { FormInstance, FormRules } from 'element-plus'
import type { UserForm, UserRole } from '@/types/user'

const props = defineProps<{
  modelValue: boolean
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
  <teleport to="body">
    <transition name="dialog-fade">
      <div
        v-if="modelValue"
        class="fixed inset-0 z-60 flex items-center justify-center bg-slate-900/40 p-4 backdrop-blur-sm"
        @click="handleClose"
      >
        <div
          class="dialog-content user-form-dialog flex max-h-[90vh] w-full max-w-lg flex-col overflow-hidden rounded-2xl bg-white shadow-2xl"
          @click.stop
        >
          <div class="flex shrink-0 items-center justify-between border-b border-slate-100 bg-slate-50 p-6">
            <h3 class="flex items-center gap-2 text-base font-bold text-slate-800">
              <user-cog :size="18" class="text-brand-600" />
              {{ title }}
            </h3>
            <button
              class="flex cursor-pointer border-none bg-transparent p-0 text-slate-400 transition-colors hover:text-slate-600"
              @click="handleClose"
            >
              <x :size="20" />
            </button>
          </div>

          <div class="flex-1 overflow-y-auto">
            <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="p-6" autocomplete="off">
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
                    class="custom-input font-mono"
                    autocomplete="off"
                    name="username_input"
                  />
                </el-form-item>
                <el-form-item prop="nickname" class="flex-1">
                  <template #label>
                    <span class="text-sm font-bold text-slate-700">用户昵称</span>
                    <span class="ml-1 text-xs font-normal text-slate-400">(显示名)</span>
                  </template>
                  <el-input v-model="form.nickname" placeholder="e.g. 张三" class="custom-input" autocomplete="off" />
                </el-form-item>
              </div>

              <div class="flex gap-4">
                <el-form-item prop="phone" class="flex-1">
                  <template #label> <span class="text-sm font-bold text-slate-700">手机号码</span> </template>
                  <el-input v-model="form.phone" placeholder="11位手机号" class="custom-input" autocomplete="off" />
                </el-form-item>
                <el-form-item prop="email" class="flex-1">
                  <template #label> <span class="text-sm font-bold text-slate-700">电子邮箱</span> </template>
                  <el-input v-model="form.email" placeholder="电子邮箱地址" class="custom-input" autocomplete="off" />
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
                  class="custom-input"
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
          </div>

          <div class="flex shrink-0 justify-end gap-3 border-t border-slate-100 bg-slate-50 p-4">
            <button
              class="cursor-pointer rounded-lg border border-slate-200 bg-white px-4 py-2 text-sm font-medium text-slate-600 transition-colors hover:bg-slate-200"
              @click="handleClose"
            >
              取消
            </button>
            <button
              class="bg-brand-600 hover:bg-brand-700 shadow-brand-200 cursor-pointer rounded-lg border-none px-4 py-2 text-sm font-medium text-white shadow-lg transition-colors"
              @click="handleSubmit"
            >
              保存用户
            </button>
          </div>
        </div>
      </div>
    </transition>
  </teleport>
</template>

<style lang="scss">
.user-form-dialog {
  overflow: hidden;
  box-shadow:
    0 20px 25px -5px rgba(0, 0, 0, 0.1),
    0 10px 10px -5px rgba(0, 0, 0, 0.04);
  --el-dialog-padding-primary: 0;
  padding: 0;

  .el-dialog__header {
    margin: 0;
    padding: 0;
  }
  .el-dialog__body {
    padding: 0;
  }
  .el-dialog__footer {
    padding: 0;
  }

  /* 自定义输入框样式 */
  .custom-input {
    .el-input__wrapper {
      background-color: #f8fafc; // bg-slate-50
      box-shadow: 0 0 0 1px #e2e8f0 inset; // border-slate-200
      border-radius: 0.5rem; // rounded-lg
      padding: 0.625rem 0.75rem; // p-2.5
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
    }
  }

  /* 单选按钮组样式 */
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

      // Status Colors
      &.status-btn-enabled.is-active .el-radio-button__inner {
        background-color: #10b981; // bg-emerald-500
        border-color: #10b981;
        color: #ffffff;
        box-shadow: none;
      }
      &.status-btn-disabled.is-active .el-radio-button__inner {
        background-color: #94a3b8; // slate-400 (greyish)
        border-color: #94a3b8;
        color: #ffffff;
        box-shadow: none;
      }
      &.status-btn-locked.is-active .el-radio-button__inner {
        background-color: #f97316; // orange-500
        border-color: #f97316;
        color: #ffffff;
        box-shadow: none;
      }
    }
  }
}
</style>
