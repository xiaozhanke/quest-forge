<script setup lang="ts">
import { Search as SearchIcon, Plus, Mail, Phone, UserCog, Lock, Loader2, Trash2, Users } from 'lucide-vue-next'
import { WarningFilled } from '@element-plus/icons-vue'
import { useInfiniteScroll } from '@vueuse/core'
import { getUserPage, deleteUser, resetUserPassword } from '@/api/user'
import { getRoleList } from '@/api/system'
import type { User, UserForm, UserRole } from '@/types/user'
import type { PageParams } from '@/types/api'
import type { FormInstance, FormRules } from 'element-plus'
import PageEmptyState from '@/components/common/PageEmptyState.vue'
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
    { required: true, message: '新密码不能为空', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于6位', trigger: 'blur' },
  ],
})

// 头像颜色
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
 * 判断是否处于输入法组合输入状态（拦截 IME 选词回车）
 */
const isImeComposing = (event: KeyboardEvent | Event): boolean => {
  if ('isComposing' in event && event.isComposing) {
    return true
  }
  return 'keyCode' in event && event.keyCode === 229
}

/**
 * 处理搜索
 */
const handleSearch = async () => {
  await loadUserList(true)
}

/**
 * 搜索框 IME 安全回车处理
 */
const handleSearchKeydown = (event: KeyboardEvent | Event) => {
  if (isImeComposing(event)) return
  void handleSearch()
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
const handleUserDelete = (user: User) => {
  ElMessageBox.confirm(
    h('div', [
      h('p', { class: 'text-sm text-slate-500' }, [
        '您确定要删除用户 ',
        h('span', { class: 'font-mono font-bold text-slate-700' }, user.username),
        ' 吗？',
      ]),
    ]),
    '确认删除用户',
    {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger',
      cancelButtonClass: 'is-text',
      beforeClose: (action, instance, done) => {
        if (action === 'confirm') {
          instance.confirmButtonLoading = true
          instance.confirmButtonText = '删除中...'
          deleteUser(user.id)
            .then(() => {
              ElMessage.success('删除成功')
              done()
              void loadUserList(true)
            })
            .catch(() => {
              ElMessage.error('删除失败')
              instance.confirmButtonLoading = false
              instance.confirmButtonText = '确认删除'
            })
        } else {
          done()
        }
      },
    },
  ).catch(() => {})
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

/**
 * 重置密码框 IME 安全回车处理
 */
const handleResetPasswordKeydown = (event: KeyboardEvent | Event) => {
  if (isImeComposing(event)) return
  void handleResetPasswordSubmit()
}

useInfiniteScroll(
  window,
  () => {
    void loadUserList()
  },
  { distance: 50 },
)

const isMounted = ref(false)

onMounted(async () => {
  isMounted.value = true
  await loadUserList(true)
})
</script>

<template>
  <div class="flex flex-1 flex-col gap-3">
    <!-- 顶部筛选与新建（融入系统管理顶栏右侧） -->
    <Teleport v-if="isMounted" to="#system-header-actions">
      <search aria-label="用户筛选" class="flex w-full items-center gap-3 sm:w-auto">
        <div class="min-w-0 flex-1 sm:w-64 sm:flex-none">
          <el-input
            v-model="searchKey"
            name="search_keyword"
            placeholder="搜索用户名、昵称、邮箱..."
            class="w-full [--el-input-bg-color:var(--color-white)]"
            autocomplete="off"
            clearable
            @keydown.enter="handleSearchKeydown"
            @clear="handleSearch"
            @blur="handleSearch"
          >
            <template #prefix>
              <search-icon :size="18" class="text-slate-500" aria-hidden="true" />
            </template>
          </el-input>
        </div>
        <el-button type="primary" class="shrink-0 px-3! sm:px-4!" @click="handleUserAdd">
          <div class="flex items-center">
            <plus :size="16" aria-hidden="true" />
            <span class="ml-1 hidden sm:inline">添加用户</span>
          </div>
        </el-button>
      </search>
    </Teleport>

    <!-- 查询结果 -->
    <div class="flex items-end justify-between px-1">
      <p class="text-sm font-medium text-slate-500">
        共 <span class="text-brand-600 font-mono font-bold tabular-nums">{{ total }}</span> 位用户
      </p>
    </div>

    <div class="flex flex-1 flex-col">
      <!-- 骨架屏 -->
      <div v-if="loading && userList.length === 0" class="grid grid-cols-1 gap-6 py-1 md:grid-cols-2 lg:grid-cols-3">
        <el-card v-for="i in 6" :key="i" shadow="never">
          <el-skeleton animated>
            <template #template>
              <div class="flex flex-col gap-4">
                <div class="flex items-center gap-4">
                  <!-- 头像 -->
                  <el-skeleton-item variant="circle" class="h-12! w-12!" />
                  <div class="flex flex-col gap-2">
                    <!-- 昵称 -->
                    <el-skeleton-item variant="text" class="h-4! w-20!" />
                    <!-- 用户名-->
                    <el-skeleton-item variant="text" class="h-3! w-20!" />
                  </div>
                </div>
                <div class="space-y-3">
                  <!-- 角色 -->
                  <el-skeleton-item variant="text" class="flex! h-5!" />
                  <!-- 状态 -->
                  <el-skeleton-item variant="text" class="flex! h-5!" />
                  <!-- 联系方式 -->
                  <div class="space-y-2 border-t border-slate-50 pt-2">
                    <el-skeleton-item variant="text" class="flex! h-4!" />
                    <el-skeleton-item variant="text" class="flex! h-4!" />
                  </div>
                </div>
                <!-- 底部按钮 -->
                <div class="flex gap-2 border-t border-slate-50 pt-4">
                  <el-skeleton-item variant="button" class="h-8! flex-1 rounded-lg!" />
                  <el-skeleton-item variant="button" class="h-8! flex-1 rounded-lg!" />
                </div>
              </div>
            </template>
          </el-skeleton>
        </el-card>
      </div>

      <div v-if="userList.length > 0" class="grid grid-cols-1 gap-6 md:grid-cols-2 lg:grid-cols-3">
        <el-card v-for="user in userList" :key="user.id" class="hover:border-brand-200!" shadow="hover">
          <div class="flex flex-col gap-4">
            <div class="flex items-start justify-between">
              <div class="flex items-center gap-4">
                <!-- 头像 -->
                <img
                  v-if="user.avatar"
                  :src="user.avatar"
                  width="48"
                  height="48"
                  loading="lazy"
                  class="h-12 w-12 rounded-full object-cover shadow-md"
                  :alt="`${user.nickname} 的头像`"
                />
                <div
                  v-else
                  class="flex h-12 w-12 items-center justify-center rounded-full text-lg font-bold text-white shadow-md"
                  :class="getAvatarColorClass(user.nickname)"
                >
                  {{ user.nickname.charAt(0).toUpperCase() }}
                </div>
                <div>
                  <!-- 昵称 -->
                  <h3 class="font-bold text-slate-800">{{ user.nickname }}</h3>
                  <!-- 用户名 -->
                  <p class="font-mono text-xs text-slate-500">@{{ user.username }}</p>
                </div>
              </div>
              <button
                type="button"
                :aria-label="`删除用户 ${user.nickname || user.username}`"
                class="cursor-pointer border-none bg-transparent p-1 text-slate-500 transition-colors hover:text-red-500"
                title="删除用户"
                @click.stop="handleUserDelete(user)"
              >
                <trash2 :size="18" aria-hidden="true" />
              </button>
            </div>

            <div class="space-y-3">
              <!-- 角色 -->
              <div class="flex items-center justify-between text-sm">
                <span class="text-slate-500">角色</span>
                <div class="flex items-center gap-1.5">
                  <el-tag
                    v-for="role in user.roles"
                    :key="role.code"
                    :disable-transitions="true"
                    class="h-auto! rounded-md! border! px-2! py-0.75! text-xs font-medium"
                    :class="[
                      role.code === 'ADMIN'
                        ? 'border-purple-100! bg-purple-50! text-purple-700!'
                        : role.code === 'RESEARCHER'
                          ? 'border-brand-100! bg-brand-50! text-brand-700!'
                          : 'border-emerald-100! bg-emerald-50! text-emerald-700!',
                    ]"
                  >
                    {{ role.name }}
                  </el-tag>
                  <span v-if="!user.roles || user.roles.length === 0" class="text-xs text-slate-500">无</span>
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
            <div class="flex gap-2 border-t border-slate-50 pt-4">
              <button
                type="button"
                :aria-label="`编辑用户 ${user.nickname || user.username}`"
                class="hover:bg-brand-50 hover:text-brand-600 flex flex-1 cursor-pointer items-center justify-center gap-1 rounded-lg border-none bg-slate-50 py-2 text-xs font-medium text-slate-600 transition-colors"
                @click="handleUserEdit(user)"
              >
                <user-cog :size="14" aria-hidden="true" /> 编辑
              </button>
              <button
                type="button"
                :aria-label="`重置用户 ${user.nickname || user.username} 的密码`"
                class="flex flex-1 cursor-pointer items-center justify-center gap-1 rounded-lg border-none bg-slate-50 py-2 text-xs font-medium text-slate-600 transition-colors hover:bg-red-50 hover:text-red-600"
                @click="handleResetPassword(user)"
              >
                <lock :size="14" aria-hidden="true" /> 重置密码
              </button>
            </div>
          </div>
        </el-card>
      </div>

      <!-- 加载中 / 结束状态 -->
      <div
        v-if="loading && userList.length > 0"
        class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-500"
      >
        <loader2 :size="24" class="animate-spin" aria-hidden="true" />
        <span>正在加载更多...</span>
      </div>
      <div
        v-if="!hasMore && userList.length > 0"
        class="flex w-full items-center justify-center gap-2 py-4 text-center text-sm text-slate-500"
      >
        没有更多数据了
      </div>

      <!-- 空状态 -->
      <page-empty-state
        v-if="!loading && userList.length === 0"
        :icon="searchKey.trim() ? SearchIcon : Users"
        :title="searchKey.trim() ? '未找到匹配的用户' : '暂无用户数据'"
        :description="searchKey.trim() ? '请尝试更换用户名、昵称或邮箱关键词' : '点击下方按钮创建第一位系统用户'"
      >
        <template #actions>
          <el-button
            v-if="searchKey.trim()"
            plain
            @click="
              searchKey = '';
              handleSearch()
            "
          >
            清空搜索条件
          </el-button>
          <el-button v-else type="primary" @click="handleUserAdd">
            <span class="flex items-center gap-1"><plus :size="15" /> 添加用户</span>
          </el-button>
        </template>
      </page-empty-state>
    </div>

    <!-- 用户表单对话框 -->
    <user-form-dialog
      v-model="dataDialogVisible"
      :title="dataDialogTitle"
      :edit-mode="dataEditMode"
      :form-data="dataForm"
      :role-list="roleList"
      @success="handleFormSuccess"
    />

    <!-- 重置密码对话框 -->
    <el-dialog
      v-model="resetPasswordDialogVisible"
      title="重置用户密码"
      width="400px"
      class="max-w-[calc(100%-2rem)]!"
      align-center
      destroy-on-close
    >
      <div class="mb-4 flex items-center gap-3">
        <el-icon class="el-message-box__status el-message-box-icon--warning" aria-hidden="true">
          <warning-filled />
        </el-icon>
        <p class="text-sm text-slate-500">
          您确定要重置用户
          <span class="font-mono font-bold text-slate-700">{{ resetPasswordForm.username }}</span>
          的密码吗？
        </p>
      </div>

      <el-form ref="resetPasswordFormRef" :model="resetPasswordForm" :rules="resetPasswordRules" @submit.prevent>
        <el-form-item prop="password">
          <el-input
            v-model="resetPasswordForm.password"
            type="password"
            show-password
            placeholder="请输入新密码"
            autocomplete="new-password"
            @keydown.enter="handleResetPasswordKeydown"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button text @click="resetPasswordDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleResetPasswordSubmit">确认重置</el-button>
      </template>
    </el-dialog>
  </div>
</template>
