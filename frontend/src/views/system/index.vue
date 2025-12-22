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
  <div class="animate-slide-up mx-auto max-w-6xl py-6 sm:px-4">
    <!-- Header -->
    <header class="mb-8 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between sm:gap-0">
      <div>
        <h1 class="mb-2 text-3xl font-bold tracking-tight text-slate-900">系统管理</h1>
        <p class="text-slate-500">管理用户权限、角色分配及系统全局设置。</p>
      </div>
      <div class="flex self-start rounded-lg border border-slate-200 bg-white p-1 shadow-sm sm:self-auto">
        <button
          v-for="tab in tabs"
          :key="tab.path"
          class="cursor-pointer rounded-md border-none px-3 py-2 text-sm font-medium whitespace-nowrap transition-all outline-none sm:px-4"
          :class="[
            isActive(tab.path) ? 'bg-brand-50 text-brand-700' : 'bg-transparent text-slate-500 hover:text-slate-700',
          ]"
          @click="router.push(tab.path)"
        >
          {{ tab.name }}
        </button>
      </div>
    </header>

    <!-- 子路由视图 -->
    <router-view v-slot="{ Component }">
      <transition mode="out-in" enter-active-class="animate-slide-up" leave-active-class="animate-fade-out">
        <component :is="Component" />
      </transition>
    </router-view>
  </div>
</template>
