<script setup lang="ts">
import { Users, BookOpen, Shield, RefreshCw, Loader2, CheckCircle2 } from 'lucide-vue-next'
import type { Component } from 'vue'
import { getPermissionList, getRoleList, getPermissionMatrix, updateRolePermissions } from '@/api/system'
import type { Permission } from '@/types/system'
import type { UserRole } from '@/types/user'

defineOptions({
  name: 'PermissionManagement',
})

// 页面挂载与加载状态
const isMounted = ref(false)
const loading = ref(false)
const permissions = ref<Permission[]>([])
const roles = ref<UserRole[]>([])

// confirmedMatrix 记录后端已确认的最新快照，matrix 记录前端实时乐观展示状态
const confirmedMatrix = ref<Record<string, string[]>>({})
const matrix = ref<Record<string, string[]>>({})

// 按角色串行合批同步控制状态
const savingRoles = ref<Set<string>>(new Set())
const dirtyRoles = ref<Set<string>>(new Set())
const syncStatus = ref<'idle' | 'syncing' | 'synced'>('idle')
let hasBatchError = false

const isSaving = computed(() => savingRoles.value.size > 0)

// 图标映射
const roleIcons: Record<string, Component> = {
  ADMIN: Shield,
  RESEARCHER: BookOpen,
  TEACHER: Users,
  STUDENT: Users,
}

// 角色排序顺序
const roleOrder = ['TEACHER', 'RESEARCHER', 'ADMIN']

/**
 * 深拷贝矩阵各角色权限数组，防止 confirmedMatrix 与 matrix 共享数组引用
 */
const cloneMatrix = (source: Record<string, string[]>): Record<string, string[]> => {
  const cloned: Record<string, string[]> = {}
  for (const [roleCode, permCodes] of Object.entries(source)) {
    cloned[roleCode] = Array.isArray(permCodes) ? [...permCodes] : []
  }
  return cloned
}

/**
 * 初始化/刷新权限配置数据
 */
const initData = async () => {
  if (isSaving.value) return

  loading.value = true
  try {
    const [permRes, roleRes, matrixRes] = await Promise.all([getPermissionList(), getRoleList(), getPermissionMatrix()])
    permissions.value = permRes

    // 过滤并排序角色
    roles.value = roleRes
      // 排除学生角色
      .filter((r) => r.code !== 'STUDENT')
      .sort((a, b) => {
        const indexA = roleOrder.indexOf(a.code)
        const indexB = roleOrder.indexOf(b.code)
        // 处理未知角色，将其放到最后
        return (indexA === -1 ? 999 : indexA) - (indexB === -1 ? 999 : indexB)
      })

    confirmedMatrix.value = cloneMatrix(matrixRes)
    matrix.value = cloneMatrix(matrixRes)
    dirtyRoles.value.clear()
    savingRoles.value.clear()
    hasBatchError = false
    syncStatus.value = 'idle'
  } catch {
    ElMessage.error('加载权限配置失败')
  } finally {
    loading.value = false
  }
}

/**
 * 按角色串行合批刷新权限：同一角色同时只允许一个在途请求，确保并发点击下状态最终一致
 */
const flushRolePermissions = async (roleCode: string) => {
  // 该角色已有请求在飞时直接返回，待当前请求完成后由 while 循环自动抓取最新快照继续同步
  if (savingRoles.value.has(roleCode)) return

  if (savingRoles.value.size === 0) {
    hasBatchError = false
  }

  savingRoles.value.add(roleCode)
  syncStatus.value = 'syncing'

  try {
    while (dirtyRoles.value.has(roleCode)) {
      dirtyRoles.value.delete(roleCode)
      const targetSnapshot = [...(matrix.value[roleCode] || [])]
      await updateRolePermissions(roleCode, targetSnapshot)
      confirmedMatrix.value = {
        ...confirmedMatrix.value,
        [roleCode]: targetSnapshot,
      }
    }
  } catch {
    hasBatchError = true
    // 仅回滚失败角色至后端已确认快照，绝不影响其他角色状态
    matrix.value = {
      ...matrix.value,
      [roleCode]: [...(confirmedMatrix.value[roleCode] || [])],
    }
    dirtyRoles.value.delete(roleCode)
    ElMessage.closeAll()
    ElMessage.error('权限更新失败，已回滚该角色配置')
  } finally {
    savingRoles.value.delete(roleCode)
  }

  // 所有角色保存均已收敛完毕时，更新顶栏状态并防堆叠提示一次成功轻消息
  if (savingRoles.value.size === 0 && dirtyRoles.value.size === 0) {
    if (!hasBatchError) {
      syncStatus.value = 'synced'
      ElMessage.closeAll()
      ElMessage.success('权限配置已实时同步')
    } else {
      syncStatus.value = 'idle'
    }
  }
}

/**
 * 切换权限（乐观更新 + 标记脏状态 + 触发按角色串行同步）
 */
const handleTogglePermission = (roleCode: string, permCode: string, currentValue: boolean) => {
  // 防止管理员或全量加载期间修改
  if (roleCode === 'ADMIN' || loading.value) return

  const currentPerms = matrix.value[roleCode] || []
  const newPerms = currentValue
    ? currentPerms.filter((code) => code !== permCode)
    : Array.from(new Set([...currentPerms, permCode]))

  matrix.value = {
    ...matrix.value,
    [roleCode]: newPerms,
  }
  dirtyRoles.value.add(roleCode)
  void flushRolePermissions(roleCode)
}

/**
 * 检查角色是否拥有指定权限
 */
const hasPermission = (roleCode: string, permCode: string): boolean => {
  // 管理员在视觉上总是拥有权限
  if (roleCode === 'ADMIN') return true

  const rolePerms = matrix.value[roleCode]
  return rolePerms ? rolePerms.includes(permCode) : false
}

/**
 * 获取角色激活颜色样式
 */
const getRoleActiveColor = (roleCode: string) => {
  switch (roleCode) {
    case 'ADMIN':
      return 'bg-purple-500'
    case 'RESEARCHER':
      return 'bg-brand-500'
    case 'TEACHER':
      return 'bg-green-500'
    default:
      return 'bg-slate-200'
  }
}

onMounted(async () => {
  isMounted.value = true
  await initData()
})

onBeforeUnmount(() => {
  isMounted.value = false
})
</script>

<template>
  <div class="flex flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xs">
    <!-- 系统管理顶栏右侧操作区（同步状态提示胶囊 + 刷新按钮） -->
    <Teleport v-if="isMounted" to="#system-header-actions">
      <div class="flex flex-wrap items-center justify-end gap-2 sm:gap-3">
        <div
          aria-live="polite"
          class="inline-flex items-center gap-1.5 rounded-full border px-3 py-1.5 text-xs font-medium transition-colors sm:text-sm"
          :class="[
            isSaving
              ? 'border-brand-200 bg-brand-50 text-brand-700'
              : syncStatus === 'synced'
                ? 'border-emerald-200 bg-emerald-50 text-emerald-700'
                : 'border-slate-200 bg-white text-slate-600',
          ]"
        >
          <loader2 v-if="isSaving" :size="14" class="text-brand-600 animate-spin" aria-hidden="true" />
          <check-circle2
            v-else-if="syncStatus === 'synced'"
            :size="14"
            class="text-emerald-600"
            aria-hidden="true"
          />
          <span v-else class="h-1.5 w-1.5 rounded-full bg-emerald-500" aria-hidden="true"></span>
          <span>
            {{
              isSaving
                ? '正在同步权限…'
                : syncStatus === 'synced'
                  ? '已实时同步 · 修改即时生效'
                  : '修改即时生效，无需重新登录'
            }}
          </span>
        </div>

        <el-button plain :disabled="loading || isSaving" class="shrink-0" @click="initData">
          <span class="flex items-center gap-1.5">
            <refresh-cw :size="14" :class="{ 'animate-spin': loading }" aria-hidden="true" />
            <span>刷新</span>
          </span>
        </el-button>
      </div>
    </Teleport>

    <!-- 矩阵表格区域 -->
    <div v-loading="loading" class="flex flex-col p-4 sm:px-6 sm:py-5">
      <div v-if="permissions.length > 0" class="w-full overflow-x-auto">
        <table class="min-w-full border-collapse text-left">
          <thead>
            <tr class="border-b border-slate-100">
              <th
                class="min-w-[200px] pb-3 pl-2 align-middle text-base font-bold text-slate-800 sm:min-w-[280px] sm:pb-4 sm:pl-4 sm:text-lg"
              >
                功能模块
              </th>
              <!-- 动态角色表头 -->
              <th
                v-for="role in roles"
                :key="role.code"
                class="w-24 px-1 pb-3 text-center align-middle sm:w-32 sm:px-2 sm:pb-4 lg:w-40"
              >
                <div class="flex flex-col items-center gap-1.5">
                  <div
                    class="flex h-9 w-9 items-center justify-center rounded-xl transition-colors sm:h-11 sm:w-11"
                    :class="[
                      role.code === 'ADMIN'
                        ? 'bg-purple-100 text-purple-600'
                        : role.code === 'RESEARCHER'
                          ? 'bg-brand-100 text-brand-600'
                          : role.code === 'TEACHER'
                            ? 'bg-green-100 text-green-600'
                            : 'bg-slate-100 text-slate-600',
                    ]"
                  >
                    <component :is="roleIcons[role.code] || Users" :size="18" class="sm:h-5 sm:w-5" aria-hidden="true" />
                  </div>
                  <span class="text-sm leading-tight font-bold text-slate-800 sm:text-base">{{ role.name }}</span>
                </div>
              </th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr
              v-for="perm in permissions"
              :key="perm.id"
              class="group transition-colors even:bg-slate-50/40 hover:bg-brand-50/40"
            >
              <!-- 权限信息 -->
              <td class="py-2.5 pr-3 pl-2 align-middle sm:py-3.5 sm:pr-4 sm:pl-4">
                <div class="flex flex-wrap items-center gap-1.5 sm:gap-2">
                  <span class="text-sm font-semibold text-slate-900 sm:text-base">{{ perm.name }}</span>
                  <code class="rounded bg-slate-100 px-2 py-0.5 font-mono text-xs leading-tight text-slate-500">
                    {{ perm.code }}
                  </code>
                </div>
                <p v-if="perm.description" class="mt-0.5 text-xs leading-relaxed text-slate-500 sm:text-sm">
                  {{ perm.description }}
                </p>
              </td>

              <!-- 角色开关 -->
              <td v-for="role in roles" :key="role.code" class="px-1 py-2.5 text-center align-middle sm:px-2 sm:py-3.5">
                <div class="flex justify-center">
                  <button
                    type="button"
                    role="switch"
                    :aria-checked="hasPermission(role.code, perm.code)"
                    :aria-label="`${role.name} - ${perm.name}`"
                    :title="role.code === 'ADMIN' ? '系统管理员默认拥有全部权限且不可修改' : undefined"
                    :disabled="role.code === 'ADMIN'"
                    class="focus-visible:ring-brand-500 relative mx-auto inline-flex h-6 w-10 items-center rounded-full border border-transparent transition-colors focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:outline-none sm:h-7 sm:w-12"
                    :class="[
                      role.code === 'ADMIN' ? 'cursor-not-allowed opacity-50' : 'cursor-pointer',
                      hasPermission(role.code, perm.code) ? getRoleActiveColor(role.code) : 'bg-slate-200',
                    ]"
                    @click="handleTogglePermission(role.code, perm.code, hasPermission(role.code, perm.code))"
                  >
                    <span
                      aria-hidden="true"
                      class="pointer-events-none block h-4 w-4 rounded-full border border-transparent bg-white shadow-sm motion-safe:transition-transform motion-safe:duration-200 sm:h-5 sm:w-5"
                      :class="[
                        hasPermission(role.code, perm.code)
                          ? 'translate-x-5 sm:translate-x-6'
                          : 'translate-x-0.5',
                      ]"
                    ></span>
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 初次加载占位，避免 v-loading 遮罩塌陷 -->
      <div v-else-if="loading" class="min-h-[240px]"></div>

      <!-- 统一空状态 -->
      <page-empty-state
        v-else
        :icon="Shield"
        title="暂无权限定义数据"
        description="请检查系统权限初始化配置或尝试重新加载"
      >
        <template #actions>
          <el-button type="primary" plain @click="initData">
            <span class="flex items-center gap-1.5">
              <refresh-cw :size="14" aria-hidden="true" />
              <span>重新加载</span>
            </span>
          </el-button>
        </template>
      </page-empty-state>
    </div>
  </div>
</template>
