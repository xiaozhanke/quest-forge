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
  <div class="animate-fade-in">
    <!-- 主要内容 -->
    <div class="bg-white rounded-3xl border border-slate-200 shadow-sm overflow-hidden">
      <!-- 卡片头部 -->
      <div class="p-4 sm:p-6 lg:p-8 bg-slate-50 border-b border-slate-200">
        <h3 class="text-lg font-bold text-slate-800 mb-2">权限矩阵</h3>
        <p class="text-slate-500 text-sm">配置不同角色的系统访问权限。点击开关可实时切换权限。</p>
      </div>

      <!-- 矩阵表格 -->
      <div v-loading="loading" class="p-4 sm:p-8">
        <div class="w-full overflow-x-auto">
          <table class="min-w-full border-collapse text-left">
            <thead>
              <tr>
                <th
                  class="pb-4 sm:pb-6 pl-1 sm:pl-4 text-xs sm:text-sm font-bold text-slate-400 uppercase tracking-wider w-auto"
                >
                  功能模块
                </th>
                <!-- 动态角色表头 -->
                <th v-for="role in roles" :key="role.code" class="pb-4 sm:pb-6 text-center w-12 sm:w-24">
                  <div class="flex flex-col items-center gap-2">
                    <div
                      class="w-8 h-8 sm:w-10 sm:h-10 rounded-xl flex items-center justify-center transition-colors"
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
                      <component :is="roleIcons[role.code] || Users" :size="16" class="sm:w-5 sm:h-5" />
                    </div>
                    <span class="text-slate-800 font-bold text-[10px] sm:text-sm hidden sm:block">{{ role.name }}</span>
                  </div>
                </th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100">
              <tr v-for="perm in permissions" :key="perm.id" class="group hover:bg-slate-50 transition-colors">
                <!-- 权限信息 -->
                <td class="py-3 sm:py-4 pl-1 sm:pl-4">
                  <p class="font-bold text-slate-800 text-xs sm:text-sm">{{ perm.name }}</p>
                  <p class="text-[10px] sm:text-xs text-slate-400 hidden sm:block">{{ perm.description }}</p>
                </td>

                <!-- 角色开关 -->
                <td v-for="role in roles" :key="role.code" class="text-center px-1">
                  <div class="flex justify-center">
                    <button
                      class="w-8 h-5 sm:w-10 sm:h-6 rounded-full relative transition-colors focus:outline-none mx-auto border-none"
                      :class="[
                        role.code === 'ADMIN' ? 'cursor-not-allowed opacity-50' : 'cursor-pointer',
                        hasPermission(role.code, perm.code) ? getRoleActiveColor(role.code) : 'bg-slate-200',
                      ]"
                      :disabled="role.code === 'ADMIN'"
                      @click="handleTogglePermission(role.code, perm.code, hasPermission(role.code, perm.code))"
                    >
                      <div
                        class="absolute top-1 w-3 h-3 sm:w-4 sm:h-4 bg-white rounded-full shadow-sm transition-transform duration-300"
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
          <div v-if="!loading && permissions.length === 0" class="text-center py-10 text-slate-400">
            暂无权限定义数据
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
