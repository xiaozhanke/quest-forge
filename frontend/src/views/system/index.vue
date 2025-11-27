<script setup lang="ts">
import { useRouter, useRoute } from 'vue-router'

defineOptions({
  name: 'SystemIndex',
})

const router = useRouter()
const route = useRoute()

const tabs = [
  { name: '用户管理', path: '/system/user' },
  { name: '权限配置', path: '/system/permission' },
]

/**
 * 判断当前路由是否匹配 tab 路径
 * 简单的 startsWith 匹配，防止 /system/user/detail 这种子路径高亮失效（如果未来有的话）
 */
const isActive = (path: string) => {
  return route.path.startsWith(path)
}
</script>

<template>
  <div class="max-w-6xl mx-auto pt-8 px-6 pb-20 min-h-full">
    <!-- Header -->
    <header class="mb-8 flex flex-col sm:flex-row sm:justify-between sm:items-end gap-4 sm:gap-0">
      <div>
        <h1 class="text-3xl font-bold text-slate-900 mb-2 tracking-tight">系统管理</h1>
        <p class="text-slate-500">管理用户权限、角色分配及系统全局设置。</p>
      </div>
      <div class="flex bg-white p-1 rounded-lg border border-slate-200 shadow-sm self-start sm:self-auto">
        <button
          v-for="tab in tabs"
          :key="tab.path"
          class="px-3 sm:px-4 py-2 rounded-md text-sm font-medium border-none cursor-pointer transition-all outline-none whitespace-nowrap"
          :class="[
            isActive(tab.path) ? 'text-blue-700 bg-blue-50' : 'text-slate-500 hover:text-slate-700 bg-transparent',
          ]"
          @click="router.push(tab.path)"
        >
          {{ tab.name }}
        </button>
      </div>
    </header>

    <!-- 子路由视图 -->
    <router-view v-slot="{ Component }">
      <transition name="fade" mode="out-in">
        <component :is="Component" />
      </transition>
    </router-view>
  </div>
</template>

<style scoped>
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
