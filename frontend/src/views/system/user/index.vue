<script setup lang="ts">
import { Search, Plus, Mail, Phone, UserCog, Lock, Loader2, Trash2, AlertTriangle } from 'lucide-vue-next'
import { useInfiniteScroll } from '@vueuse/core'
import { getUserPage, deleteUser, resetUserPassword } from '@/api/user'
import { getRoleList } from '@/api/system'
import type { User, UserForm, UserRole } from '@/types/user'
import type { PageParams } from '@/types/api'
import type { FormInstance, FormRules } from 'element-plus'
import UserFormDialog from './UserFormDialog.vue'

defineOptions({
  name: 'UserManagement',
})

const loading = ref(false)
const userList = ref<User[]>([])
const currentPage = ref(0)
const pageSize = ref(12)
const hasMore = ref(true)
const initialLoadDone = ref(false)

// 搜索
const searchKey = ref('')

// 对话框
const dataDialogVisible = ref(false)
const dataDialogTitle = ref('')
const dataEditMode = ref(false)
const dataForm = reactive<UserForm>({} as UserForm)

const roleList = ref<UserRole[]>([])

const resetPasswordDialogVisible = ref(false)
const resetPasswordForm = reactive({
  id: '',
  username: '',
  password: '',
})
const resetPasswordFormRef = ref<FormInstance>()
const resetPasswordRules = reactive<FormRules>({
  password: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于6位', trigger: 'blur' },
  ],
})

// 删除用户对话框状态
const deleteUserDialogVisible = ref(false)
const deleteUserTarget = ref<User | null>(null)
const isDeleting = ref(false)

// 头像颜色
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

/**
 * 加载用户列表
 */
const loadUserList = async (reset = false) => {
  if (reset) {
    currentPage.value = 0
    hasMore.value = true
    userList.value = []
  }

  if (loading.value || !hasMore.value) return

  loading.value = true
  try {
    const params: PageParams = {
      page: currentPage.value,
      size: pageSize.value,
      sort: 'createTime,desc',
    }

    const queryParams: PageParams & { searchKey?: string } = { ...params }
    if (searchKey.value) {
      queryParams.searchKey = searchKey.value
    }

    const response = await getUserPage(queryParams)

    if (response.content) {
      userList.value.push(...response.content)
      currentPage.value++
    }
    hasMore.value = response.hasNext
  } catch {
    ElMessage.error('加载用户列表失败')
  } finally {
    loading.value = false
    initialLoadDone.value = true
  }
}

/**
 * 处理搜索
 */
const handleSearch = async () => {
  await loadUserList(true)
}

/**
 * 加载角色
 */
const loadRoleList = async () => {
  if (roleList.value.length === 0) {
    const roles = await getRoleList()
    roleList.value = roles.filter((role) => role.code !== 'STUDENT')
  }
}

/**
 * 添加用户
 */
const handleUserAdd = async () => {
  await loadRoleList()
  dataEditMode.value = false
  dataDialogTitle.value = '添加新用户'
  Object.assign(dataForm, {
    id: undefined,
    username: '',
    nickname: '',
    email: undefined,
    phone: undefined,
    password: '',
    status: 'ENABLED',
    roles: [],
  })
  dataDialogVisible.value = true
}

/**
 * 编辑用户
 */
const handleUserEdit = async (row: User) => {
  await loadRoleList()
  dataEditMode.value = true
  dataDialogTitle.value = '编辑用户'
  Object.assign(dataForm, { ...row })
  if (row.roles) {
    dataForm.roles = row.roles.map((role) => role.code)
  } else {
    dataForm.roles = []
  }
  dataDialogVisible.value = true
}

const handleFormSuccess = async () => {
  await loadUserList(true)
}

/**
 * 删除用户
 */
const handleUserDelete = (row: User) => {
  deleteUserTarget.value = row
  deleteUserDialogVisible.value = true
}

/**
 * 删除用户提交
 */
const handleUserDeleteSubmit = async () => {
  if (!deleteUserTarget.value) return
  isDeleting.value = true
  try {
    await deleteUser(deleteUserTarget.value.id)
    ElMessage.success('删除成功')
    deleteUserDialogVisible.value = false
    await loadUserList(true)
  } catch {
    ElMessage.error('删除失败')
  } finally {
    isDeleting.value = false
  }
}

/**
 * 重置密码
 */
const handleResetPassword = async (row: User) => {
  resetPasswordForm.id = row.id
  resetPasswordForm.username = row.username
  resetPasswordForm.password = ''
  resetPasswordDialogVisible.value = true
  await nextTick(() => {
    resetPasswordFormRef.value?.clearValidate()
  })
}

/**
 * 重置密码提交
 */
const handleResetPasswordSubmit = async () => {
  await resetPasswordFormRef.value?.validate(async (valid) => {
    if (valid) {
      await resetUserPassword(resetPasswordForm.id, resetPasswordForm.password)
      ElMessage.success('重置密码成功')
      resetPasswordDialogVisible.value = false
    }
  })
}

useInfiniteScroll(
  window,
  () => {
    void loadUserList()
  },
  { distance: 50 },
)

onMounted(async () => {
  await loadUserList(true)
})
</script>

<template>
  <div class="animate-fade-in">
    <!-- 筛选栏 -->
    <div class="flex justify-between items-center mb-6 bg-white p-4 rounded-2xl border border-slate-100 shadow-sm">
      <div
        class="flex items-center gap-3 w-full sm:w-96 bg-slate-50 px-4 py-2 rounded-xl focus-within:ring-2 ring-brand-100 transition-all mr-4"
      >
        <search :size="18" class="text-slate-400" />
        <input
          v-model="searchKey"
          type="text"
          placeholder="搜索用户名、昵称、邮箱..."
          class="bg-transparent border-none outline-none text-sm flex-1 w-full text-slate-900 placeholder:text-slate-400"
          @keyup.enter="handleSearch"
          @blur="handleSearch"
        />
      </div>
      <button
        class="flex items-center gap-2 bg-blue-600 text-white px-4 py-2 rounded-xl text-sm font-medium hover:bg-blue-700 transition-colors shadow-lg shadow-blue-200 whitespace-nowrap shrink-0 cursor-pointer border-none"
        @click="handleUserAdd"
      >
        <plus :size="16" />
        <span class="hidden sm:inline">添加用户</span>
      </button>
    </div>

    <div class="min-h-[200px]">
      <div class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6 p-1">
        <div
          v-for="user in userList"
          :key="user.id"
          class="bg-white rounded-2xl p-6 border border-slate-100 shadow-sm hover:shadow-md hover:border-brand-200 transition-all group relative overflow-hidden"
        >
          <!-- 装饰背景 -->
          <div
            class="absolute top-0 right-0 w-24 h-24 bg-linear-to-bl from-slate-50 to-transparent rounded-bl-full -mr-4 -mt-4 transition-transform group-hover:scale-150 pointer-events-none"
          ></div>

          <!-- 卡片头部 -->
          <div class="relative z-10 flex items-start justify-between mb-4">
            <div class="flex items-center gap-4">
              <img
                v-if="user.avatar"
                :src="user.avatar"
                class="w-12 h-12 rounded-full object-cover shadow-md"
                alt="avatar"
              />
              <div
                v-else
                class="w-12 h-12 rounded-full text-white flex items-center justify-center text-lg font-bold shadow-md"
                :class="getAvatarColorClass(user.nickname)"
              >
                {{ user.nickname.charAt(0).toUpperCase() }}
              </div>
              <div>
                <h3 class="font-bold text-slate-800">{{ user.nickname }}</h3>
                <p class="text-xs text-slate-400 font-mono">@{{ user.username }}</p>
              </div>
            </div>
            <button
              class="text-slate-300 hover:text-red-500 p-1 transition-colors border-none bg-transparent cursor-pointer"
              title="删除用户"
              @click.stop="handleUserDelete(user)"
            >
              <trash-2 :size="18" />
            </button>
          </div>

          <!-- 卡片主体 -->
          <div class="space-y-3 relative z-10">
            <!-- 角色 -->
            <div class="flex items-start justify-between text-sm">
              <span class="text-slate-500 mt-1">角色</span>
              <div class="flex flex-wrap gap-1 justify-end max-w-[70%]">
                <span
                  v-for="role in user.roles"
                  :key="role.code"
                  class="px-2 py-0.5 rounded-md text-[10px] uppercase tracking-wider font-bold border"
                  :class="[
                    role.code === 'ADMIN'
                      ? 'bg-purple-50 text-purple-700 border-purple-100'
                      : role.code === 'RESEARCHER'
                        ? 'bg-blue-50 text-blue-700 border-blue-100'
                        : 'bg-emerald-50 text-emerald-700 border-emerald-100',
                  ]"
                >
                  {{ role.name }}
                </span>
                <span v-if="!user.roles || user.roles.length === 0" class="text-xs text-slate-400">无</span>
              </div>
            </div>

            <!-- 状态 -->
            <div class="flex items-center justify-between text-sm">
              <span class="text-slate-500">状态</span>
              <div class="flex items-center gap-1.5">
                <span
                  class="w-2 h-2 rounded-full"
                  :class="[
                    user.status === 'ENABLED'
                      ? 'bg-emerald-500'
                      : user.status === 'LOCKED'
                        ? 'bg-orange-500'
                        : 'bg-slate-300',
                  ]"
                ></span>
                <span
                  class="font-medium text-xs"
                  :class="[
                    user.status === 'ENABLED'
                      ? 'text-emerald-700'
                      : user.status === 'LOCKED'
                        ? 'text-orange-700'
                        : 'text-slate-500',
                  ]"
                >
                  {{ user.status === 'ENABLED' ? '正常' : user.status === 'LOCKED' ? '锁定' : '停用' }}
                </span>
              </div>
            </div>

            <!-- 联系信息 -->
            <div class="pt-2 border-t border-slate-50 space-y-2">
              <div class="flex items-center gap-2 text-xs text-slate-500">
                <mail :size="12" />
                <span class="truncate">{{ user.email || '未设置邮箱' }}</span>
              </div>
              <div class="flex items-center gap-2 text-xs text-slate-500">
                <phone :size="12" />
                <span>{{ user.phone || '未设置手机' }}</span>
              </div>
            </div>
          </div>

          <!-- 卡片底部 -->
          <div class="mt-6 pt-4 border-t border-slate-50 flex gap-2">
            <button
              class="flex-1 py-2 text-xs font-medium text-slate-600 bg-slate-50 rounded-lg hover:bg-brand-50 hover:text-brand-600 transition-colors flex items-center justify-center gap-1 border-none cursor-pointer"
              @click="handleUserEdit(user)"
            >
              <user-cog :size="14" /> 编辑
            </button>
            <button
              class="flex-1 py-2 text-xs font-medium text-slate-600 bg-slate-50 rounded-lg hover:bg-red-50 hover:text-red-600 transition-colors flex items-center justify-center gap-1 border-none cursor-pointer"
              @click="handleResetPassword(user)"
            >
              <lock :size="14" /> 重置密码
            </button>
          </div>
        </div>
      </div>

      <!-- 加载中 / 结束状态 -->
      <div
        v-if="loading"
        class="text-center py-12 text-slate-400 text-sm flex items-center justify-center gap-2 w-full"
      >
        <loader-2 :size="24" class="animate-spin" />
        <span>正在加载更多...</span>
      </div>
      <div
        v-if="!hasMore && userList.length > 0"
        class="text-center py-12 text-slate-400 text-sm flex items-center justify-center gap-2 w-full"
      >
        没有更多数据了
      </div>

      <!-- 空状态 -->
      <div
        v-if="!loading && userList.length === 0"
        class="text-center py-12 text-slate-400 text-sm flex items-center justify-center gap-2 w-full"
      >
        暂无用户数据
      </div>
    </div>

    <user-form-dialog
      v-model="dataDialogVisible"
      :title="dataDialogTitle"
      :edit-mode="dataEditMode"
      :form-data="dataForm"
      :role-list="roleList"
      @success="handleFormSuccess"
    />

    <!-- 重置密码对话框 -->
    <teleport to="body">
      <transition name="dialog-fade">
        <div
          v-if="resetPasswordDialogVisible"
          class="fixed inset-0 z-60 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm p-4"
          @click="resetPasswordDialogVisible = false"
        >
          <div class="dialog-content bg-white w-full max-w-md rounded-2xl shadow-2xl overflow-hidden" @click.stop>
            <div class="p-6">
              <div class="text-center">
                <div
                  class="w-16 h-16 bg-red-50 text-red-500 rounded-full flex items-center justify-center mx-auto mb-4"
                >
                  <lock :size="32" />
                </div>
                <h3 class="text-xl font-bold text-slate-900 mb-2">重置密码</h3>
                <p class="text-sm text-slate-500 mb-6">
                  确定要重置用户
                  <span class="font-mono font-bold text-slate-700">{{ resetPasswordForm.username }}</span>
                  的密码吗？
                </p>
              </div>

              <el-form ref="resetPasswordFormRef" :model="resetPasswordForm" :rules="resetPasswordRules" class="mt-4">
                <el-form-item prop="password">
                  <el-input
                    v-model="resetPasswordForm.password"
                    type="password"
                    show-password
                    placeholder="请输入新密码"
                    autocomplete="new-password"
                    name="password_input"
                  />
                </el-form-item>
              </el-form>

              <div class="flex justify-center gap-3 mt-8">
                <button
                  class="flex-1 py-2.5 border border-slate-200 rounded-xl text-sm font-medium text-slate-600 hover:bg-slate-50 transition-colors bg-white cursor-pointer"
                  @click="resetPasswordDialogVisible = false"
                >
                  取消
                </button>
                <button
                  class="flex-1 py-2.5 bg-red-500 text-white rounded-xl text-sm font-medium hover:bg-red-600 transition-colors shadow-lg shadow-red-200 border-none cursor-pointer"
                  @click="handleResetPasswordSubmit"
                >
                  确认重置
                </button>
              </div>
            </div>
          </div>
        </div>
      </transition>
    </teleport>

    <!-- 删除用户对话框 -->
    <teleport to="body">
      <transition name="dialog-fade">
        <div
          v-if="deleteUserDialogVisible"
          class="fixed inset-0 z-60 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm p-4"
          @click="deleteUserDialogVisible = false"
        >
          <div class="dialog-content bg-white w-full max-w-md rounded-2xl shadow-2xl overflow-hidden" @click.stop>
            <div class="text-center p-6">
              <div class="w-16 h-16 bg-red-50 text-red-500 rounded-full flex items-center justify-center mx-auto mb-4">
                <div
                  v-if="isDeleting"
                  class="w-6 h-6 border-2 border-red-200 border-t-red-500 rounded-full animate-spin"
                ></div>
                <alert-triangle v-else :size="32" />
              </div>
              <h3 class="text-xl font-bold text-slate-900 mb-2">
                {{ isDeleting ? '正在删除...' : '删除用户?' }}
              </h3>
              <p class="text-sm text-slate-500 mb-6">
                您确定要删除用户
                <span class="font-mono font-bold text-slate-700">{{ deleteUserTarget?.username }}</span>
                吗？<br />
                此操作将永久删除该账户且无法撤销。
              </p>
              <div class="flex gap-3">
                <button
                  :disabled="isDeleting"
                  class="flex-1 py-2.5 border border-slate-200 rounded-xl text-sm font-medium text-slate-600 hover:bg-slate-50 transition-colors bg-white cursor-pointer disabled:opacity-50"
                  @click="deleteUserDialogVisible = false"
                >
                  取消
                </button>
                <button
                  :disabled="isDeleting"
                  class="flex-1 py-2.5 bg-red-500 text-white rounded-xl text-sm font-medium hover:bg-red-600 transition-colors shadow-lg shadow-red-200 border-none cursor-pointer disabled:opacity-50"
                  @click="handleUserDeleteSubmit"
                >
                  {{ isDeleting ? '删除中...' : '确认删除' }}
                </button>
              </div>
            </div>
          </div>
        </div>
      </transition>
    </teleport>
  </div>
</template>
