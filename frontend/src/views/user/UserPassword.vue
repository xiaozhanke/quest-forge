<script setup lang="ts">
import { updateCurrentUserPassword } from '@/api/user'
import type { FormInstance, FormRules } from 'element-plus'

const formRef = ref<FormInstance>()
const passwords = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const rules = reactive<FormRules>({
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于6位', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== passwords.newPassword) {
          callback(new Error('两次输入的密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
})

const handleChangePassword = async () => {
  await formRef.value?.validate(async (valid) => {
    if (valid) {
      await updateCurrentUserPassword({
        oldPassword: passwords.oldPassword,
        newPassword: passwords.newPassword,
        confirmPassword: passwords.confirmPassword,
      })
      ElMessage.success('密码修改成功')
      formRef.value?.resetFields()
    }
  })
}

const emit = defineEmits<{
  (e: 'close'): void
}>()
</script>

<template>
  <div class="space-y-6 animate-fade-in">
    <el-form ref="formRef" :model="passwords" :rules="rules" label-position="top" hide-required-asterisk>
      <el-form-item label="当前密码" prop="oldPassword">
        <template #label>
          <span class="block text-xs font-bold text-slate-500 uppercase mb-1">当前密码</span>
        </template>
        <el-input
          v-model="passwords.oldPassword"
          type="password"
          show-password
          class="custom-input"
          placeholder="请输入当前密码"
        />
      </el-form-item>

      <div class="pt-4 border-t border-slate-100">
        <el-form-item label="新密码" prop="newPassword" class="mb-4">
          <template #label>
            <span class="block text-xs font-bold text-slate-500 uppercase mb-1">新密码</span>
          </template>
          <el-input
            v-model="passwords.newPassword"
            type="password"
            show-password
            class="custom-input"
            placeholder="请输入新密码"
          />
        </el-form-item>

        <el-form-item label="确认新密码" prop="confirmPassword">
          <template #label>
            <span class="block text-xs font-bold text-slate-500 uppercase mb-1">确认新密码</span>
          </template>
          <el-input
            v-model="passwords.confirmPassword"
            type="password"
            show-password
            class="custom-input"
            placeholder="请再次输入新密码"
          />
        </el-form-item>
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
        @click="handleChangePassword"
      >
        更新密码
      </button>
    </div>
  </div>
</template>

<style lang="scss" scoped>
/* 自定义输入框样式 */
:deep(.custom-input) {
  .el-input__wrapper {
    background-color: #f8fafc; // bg-slate-50
    box-shadow: 0 0 0 1px #e2e8f0 inset; // border-slate-200
    border-radius: 0.5rem; // rounded-lg
    padding: 0.5rem 0.75rem; // p-2 (reduced from 0.625rem to match UI)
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
    height: auto; // Ensure height adapts to padding
    line-height: 1.5;
  }
}
</style>
