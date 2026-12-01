<script setup lang="ts">
import { Users, BookOpen, Shield } from 'lucide-vue-next'
import type { Component } from 'vue'
import { getPermissionList, getRoleList, getPermissionMatrix, updateRolePermissions } from '@/api/system'
import type { Permission } from '@/types/system'
import type { UserRole } from '@/types/user'

defineOptions({
  name: 'PermissionManagement',
})

// 数据状态
const loading = ref(false)
const permissions = ref<Permission[]>([])
const roles = ref<UserRole[]>([])
// 矩阵数据: { "ADMIN": ["perm_code_1", ...], "TEACHER": [...] }
const matrix = ref<Record<string, string[]>>({})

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
 * 初始化数据
 */
const initData = async () => {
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

    matrix.value = matrixRes
  } catch {
    ElMessage.error('加载权限配置失败')
  } finally {
    loading.value = false
  }
}

/**
 * 切换权限
 */
const handleTogglePermission = async (roleCode: string, permCode: string, currentValue: boolean) => {
  // 防止管理员修改
  if (roleCode === 'ADMIN') return

  // 乐观 UI 更新
  const currentPerms = matrix.value[roleCode] || []
  let newPerms: string[]

  if (currentValue) {
    newPerms = currentPerms.filter((c) => c !== permCode)
  } else {
    newPerms = [...currentPerms, permCode]
  }

  matrix.value = {
    ...matrix.value,
    [roleCode]: newPerms,
  }

  try {
    await updateRolePermissions(roleCode, newPerms)
    ElMessage.success('权限配置已更新')
  } catch {
    ElMessage.error('更新失败')
    // 回滚
    matrix.value = {
      ...matrix.value,
      [roleCode]: currentPerms,
    }
  }
}

/**
 * 检查权限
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
  await initData()
})
</script>

<template>
  <div class="flex flex-1 flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xs">
    <!-- 卡片头部 -->
    <div class="border-b border-slate-200 bg-slate-50 p-4 sm:p-6">
      <h3 class="mb-1 text-base font-bold text-slate-800">权限矩阵</h3>
      <p class="text-sm text-slate-500">配置不同角色的系统访问权限。点击开关可实时切换权限。</p>
    </div>

    <!-- 矩阵表格 -->
    <div v-loading="loading" class="flex flex-1 flex-col p-4 sm:p-6">
      <div class="w-full overflow-x-auto">
        <table class="min-w-full border-collapse text-left">
          <thead>
            <tr>
              <th
                class="w-auto pb-4 pl-1 text-xs font-bold tracking-wider text-slate-500 uppercase sm:pb-6 sm:pl-4 sm:text-sm"
              >
                功能模块
              </th>
              <!-- 动态角色表头 -->
              <th v-for="role in roles" :key="role.code" class="w-12 pb-4 text-center sm:w-24 sm:pb-6">
                <div class="flex flex-col items-center gap-2">
                  <div
                    class="flex h-8 w-8 items-center justify-center rounded-xl transition-colors sm:h-10 sm:w-10"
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
                    <component :is="roleIcons[role.code] || Users" :size="16" class="sm:h-5 sm:w-5" />
                  </div>
                  <span class="hidden text-[10px] font-bold text-slate-800 sm:block sm:text-sm">{{ role.name }}</span>
                </div>
              </th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr v-for="perm in permissions" :key="perm.id" class="group transition-colors hover:bg-slate-50">
              <!-- 权限信息 -->
              <td class="py-3 pl-1 sm:py-4 sm:pl-4">
                <p class="text-xs font-bold text-slate-800 sm:text-sm">{{ perm.name }}</p>
                <p class="hidden text-[10px] text-slate-500 sm:block sm:text-xs">{{ perm.description }}</p>
              </td>

              <!-- 角色开关 -->
              <td v-for="role in roles" :key="role.code" class="px-1 text-center">
                <div class="flex justify-center">
                  <button
                    type="button"
                    :aria-label="`${role.name} - ${perm.name}`"
                    :aria-pressed="hasPermission(role.code, perm.code)"
                    class="relative mx-auto h-5 w-8 rounded-full border-none transition-colors focus:outline-none sm:h-6 sm:w-10"
                    :class="[
                      role.code === 'ADMIN' ? 'cursor-not-allowed opacity-50' : 'cursor-pointer',
                      hasPermission(role.code, perm.code) ? getRoleActiveColor(role.code) : 'bg-slate-200',
                    ]"
                    :disabled="role.code === 'ADMIN'"
                    @click="handleTogglePermission(role.code, perm.code, hasPermission(role.code, perm.code))"
                  >
                    <div
                      class="absolute top-1 h-3 w-3 rounded-full bg-white shadow-sm transition-transform duration-300 sm:h-4 sm:w-4"
                      :class="[
                        hasPermission(role.code, perm.code)
                          ? 'translate-x-4 sm:translate-x-5'
                          : 'translate-x-0.5 sm:translate-x-1',
                      ]"
                    ></div>
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>

        <!-- 空状态 -->
        <div
          v-if="!loading && permissions.length === 0"
          class="flex min-h-[240px] flex-1 items-center justify-center text-sm text-slate-500"
        >
          暂无权限定义数据
        </div>
      </div>
    </div>
  </div>
</template>
