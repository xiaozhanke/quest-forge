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
const total = ref(0)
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
      total.value = response.totalElements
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

const scrollContainer = inject<Ref<HTMLElement | null>>('SCROLL_CONTAINER')
useInfiniteScroll(
  scrollContainer,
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
  <div>
    <!-- 筛选栏 -->
    <div class="mb-6 flex items-center justify-between rounded-2xl border border-slate-100 bg-white p-4 shadow-sm">
      <div
        class="ring-brand-100 mr-4 flex w-full items-center gap-3 rounded-xl bg-slate-50 px-4 py-2 transition-all focus-within:ring-2 sm:w-96"
      >
        <search :size="18" class="text-slate-400" />
        <input
          v-model="searchKey"
          type="text"
          placeholder="搜索用户名、昵称、邮箱..."
          class="w-full flex-1 border-none bg-transparent text-sm text-slate-900 outline-none placeholder:text-slate-400"
          @keyup.enter="handleSearch"
          @blur="handleSearch"
        />
      </div>
      <button
        class="flex shrink-0 cursor-pointer items-center gap-2 rounded-xl border-none bg-blue-600 px-4 py-2 text-sm font-medium whitespace-nowrap text-white shadow-lg shadow-blue-200 transition-colors hover:bg-blue-700"
        @click="handleUserAdd"
      >
        <plus :size="16" />
        <span class="hidden sm:inline">添加用户</span>
      </button>
    </div>

    <!-- Results Header -->
    <div class="mb-4 flex items-end justify-between px-2">
      <p class="text-sm font-medium text-slate-500">
        共找到 <span class="font-bold text-blue-600">{{ total }}</span> 位用户
      </p>
    </div>

    <div class="min-h-[200px]">
      <div class="grid grid-cols-1 gap-6 py-1 md:grid-cols-2 lg:grid-cols-3">
        <div
          v-for="user in userList"
          :key="user.id"
          class="hover:border-brand-200 group relative overflow-hidden rounded-2xl border border-slate-100 bg-white p-6 shadow-sm transition-all hover:shadow-md"
        >
          <!-- 装饰背景 -->
          <div
            class="pointer-events-none absolute top-0 right-0 -mt-4 -mr-4 h-24 w-24 rounded-bl-full bg-linear-to-bl from-slate-50 to-transparent transition-transform group-hover:scale-150"
          ></div>

          <!-- 卡片头部 -->
          <div class="relative z-10 mb-4 flex items-start justify-between">
            <div class="flex items-center gap-4">
              <img
                v-if="user.avatar"
                :src="user.avatar"
                class="h-12 w-12 rounded-full object-cover shadow-md"
                alt="avatar"
              />
              <div
                v-else
                class="flex h-12 w-12 items-center justify-center rounded-full text-lg font-bold text-white shadow-md"
                :class="getAvatarColorClass(user.nickname)"
              >
                {{ user.nickname.charAt(0).toUpperCase() }}
              </div>
              <div>
                <h3 class="font-bold text-slate-800">{{ user.nickname }}</h3>
                <p class="font-mono text-xs text-slate-400">@{{ user.username }}</p>
              </div>
            </div>
            <button
              class="cursor-pointer border-none bg-transparent p-1 text-slate-300 transition-colors hover:text-red-500"
              title="删除用户"
              @click.stop="handleUserDelete(user)"
            >
              <trash-2 :size="18" />
            </button>
          </div>

          <!-- 卡片主体 -->
          <div class="relative z-10 space-y-3">
            <!-- 角色 -->
            <div class="flex items-start justify-between text-sm">
              <span class="mt-1 text-slate-500">角色</span>
              <div class="flex max-w-[70%] flex-wrap justify-end gap-1">
                <span
                  v-for="role in user.roles"
                  :key="role.code"
                  class="rounded-md border px-2 py-0.5 text-[10px] font-bold tracking-wider uppercase"
                  :class="[
                    role.code === 'ADMIN'
                      ? 'border-purple-100 bg-purple-50 text-purple-700'
                      : role.code === 'RESEARCHER'
                        ? 'border-blue-100 bg-blue-50 text-blue-700'
                        : 'border-emerald-100 bg-emerald-50 text-emerald-700',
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
                  class="h-2 w-2 rounded-full"
                  :class="[
                    user.status === 'ENABLED'
                      ? 'bg-emerald-500'
                      : user.status === 'LOCKED'
                        ? 'bg-orange-500'
                        : 'bg-slate-300',
                  ]"
                ></span>
                <span
                  class="text-xs font-medium"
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
            <div class="space-y-2 border-t border-slate-50 pt-2">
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
          <div class="mt-6 flex gap-2 border-t border-slate-50 pt-4">
            <button
              class="hover:bg-brand-50 hover:text-brand-600 flex flex-1 cursor-pointer items-center justify-center gap-1 rounded-lg border-none bg-slate-50 py-2 text-xs font-medium text-slate-600 transition-colors"
              @click="handleUserEdit(user)"
            >
              <user-cog :size="14" /> 编辑
            </button>
            <button
              class="flex flex-1 cursor-pointer items-center justify-center gap-1 rounded-lg border-none bg-slate-50 py-2 text-xs font-medium text-slate-600 transition-colors hover:bg-red-50 hover:text-red-600"
              @click="handleResetPassword(user)"
            >
              <lock :size="14" /> 重置密码
            </button>
          </div>
        </div>
      </div>

      <!-- 加载中 / 结束状态 -->
      <div v-if="loading" class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-400">
        <loader-2 :size="24" class="animate-spin" />
        <span>正在加载更多...</span>
      </div>
      <div
        v-if="!hasMore && userList.length > 0"
        class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-400"
      >
        没有更多数据了
      </div>

      <!-- 空状态 -->
      <div
        v-if="!loading && userList.length === 0"
        class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-400"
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
          class="fixed inset-0 z-60 flex items-center justify-center bg-slate-900/40 p-4 backdrop-blur-sm"
          @click="resetPasswordDialogVisible = false"
        >
          <div class="dialog-content w-full max-w-md overflow-hidden rounded-2xl bg-white shadow-2xl" @click.stop>
            <div class="p-6">
              <div class="text-center">
                <div
                  class="mx-auto mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-red-50 text-red-500"
                >
                  <lock :size="32" />
                </div>
                <h3 class="mb-2 text-xl font-bold text-slate-900">重置密码</h3>
                <p class="mb-6 text-sm text-slate-500">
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

              <div class="mt-8 flex justify-center gap-3">
                <button
                  class="flex-1 cursor-pointer rounded-xl border border-slate-200 bg-white py-2.5 text-sm font-medium text-slate-600 transition-colors hover:bg-slate-50"
                  @click="resetPasswordDialogVisible = false"
                >
                  取消
                </button>
                <button
                  class="flex-1 cursor-pointer rounded-xl border-none bg-red-500 py-2.5 text-sm font-medium text-white shadow-lg shadow-red-200 transition-colors hover:bg-red-600"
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
          class="fixed inset-0 z-60 flex items-center justify-center bg-slate-900/40 p-4 backdrop-blur-sm"
          @click="deleteUserDialogVisible = false"
        >
          <div class="dialog-content w-full max-w-md overflow-hidden rounded-2xl bg-white shadow-2xl" @click.stop>
            <div class="p-6 text-center">
              <div class="mx-auto mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-red-50 text-red-500">
                <div
                  v-if="isDeleting"
                  class="h-6 w-6 animate-spin rounded-full border-2 border-red-200 border-t-red-500"
                ></div>
                <alert-triangle v-else :size="32" />
              </div>
              <h3 class="mb-2 text-xl font-bold text-slate-900">
                {{ isDeleting ? '正在删除...' : '删除用户?' }}
              </h3>
              <p class="mb-6 text-sm text-slate-500">
                您确定要删除用户
                <span class="font-mono font-bold text-slate-700">{{ deleteUserTarget?.username }}</span>
                吗？<br />
                此操作将永久删除该账户且无法撤销。
              </p>
              <div class="flex gap-3">
                <button
                  :disabled="isDeleting"
                  class="flex-1 cursor-pointer rounded-xl border border-slate-200 bg-white py-2.5 text-sm font-medium text-slate-600 transition-colors hover:bg-slate-50 disabled:opacity-50"
                  @click="deleteUserDialogVisible = false"
                >
                  取消
                </button>
                <button
                  :disabled="isDeleting"
                  class="flex-1 cursor-pointer rounded-xl border-none bg-red-500 py-2.5 text-sm font-medium text-white shadow-lg shadow-red-200 transition-colors hover:bg-red-600 disabled:opacity-50"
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
