<script setup lang="ts">
import { updateCurrentUserPassword } from '@/api/user'
import type { UpdatePasswordForm } from '@/types/user'
import type { FormInstance, FormRules } from 'element-plus'

const formRef = ref<FormInstance>()
const form = reactive<UpdatePasswordForm>({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const formRules = reactive<FormRules<UpdatePasswordForm>>({
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于6位', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== form.newPassword) {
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
      await updateCurrentUserPassword(form)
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
  <div class="flex flex-col gap-6">
    <el-form
      ref="formRef"
      :model="form"
      :rules="formRules"
      class="flex flex-col gap-6"
      label-position="top"
      hide-required-asterisk
    >
      <el-form-item label="当前密码" prop="oldPassword">
        <template #label>
          <span class="mb-1 block text-xs font-bold text-slate-500 uppercase">当前密码</span>
        </template>
        <el-input v-model="form.oldPassword" type="password" show-password placeholder="请输入当前密码" />
      </el-form-item>

      <el-divider class="m-0!" />

      <el-form-item label="新密码" prop="newPassword">
        <template #label>
          <span class="mb-1 block text-xs font-bold text-slate-500 uppercase">新密码</span>
        </template>
        <el-input v-model="form.newPassword" type="password" show-password placeholder="请输入新密码" />
      </el-form-item>

      <el-form-item label="确认新密码" prop="confirmPassword">
        <template #label>
          <span class="mb-1 block text-xs font-bold text-slate-500 uppercase">确认新密码</span>
        </template>
        <el-input v-model="form.confirmPassword" type="password" show-password placeholder="请再次输入新密码" />
      </el-form-item>
    </el-form>

    <div class="flex justify-end border-t border-slate-100 pt-4">
      <el-button
        class="border-transparent! bg-transparent! text-slate-600! transition-colors! duration-300! hover:border-slate-200! hover:bg-slate-200! active:border-slate-300! active:bg-slate-300!"
        @click="emit('close')"
      >
        关闭
      </el-button>
      <el-button type="primary" size="large" @click="handleChangePassword">更新密码</el-button>
    </div>
  </div>
</template>
