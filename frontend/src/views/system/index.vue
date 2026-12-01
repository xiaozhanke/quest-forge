<script setup lang="ts">
import { useRouter, useRoute } from 'vue-router'
import { Users, ShieldCheck } from 'lucide-vue-next'

defineOptions({
  name: 'SystemIndex',
})

const router = useRouter()
const route = useRoute()

const tabs = [
  { name: '用户管理', path: '/system/user', icon: Users },
  { name: '权限配置', path: '/system/permission', icon: ShieldCheck },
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
  <div class="animate-slide-up mx-auto flex w-full flex-1 flex-col gap-3 pt-6 pb-4">
    <!-- 顶部胶囊切换 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="inline-flex rounded-xl border border-slate-200 bg-white p-1 shadow-2xs">
        <button
          v-for="tab in tabs"
          :key="tab.path"
          type="button"
          :aria-current="isActive(tab.path) ? 'page' : undefined"
          class="flex cursor-pointer items-center gap-1.5 rounded-lg border-none px-4 py-2 text-sm font-medium whitespace-nowrap transition-all"
          :class="[
            isActive(tab.path)
              ? 'bg-brand-600 text-white shadow-sm'
              : 'bg-transparent text-slate-600 hover:bg-slate-50',
          ]"
          @click="router.push(tab.path)"
        >
          <component :is="tab.icon" :size="15" aria-hidden="true" />
          <span>{{ tab.name }}</span>
        </button>
      </div>
      <div id="system-header-actions" class="flex flex-wrap items-center gap-3"></div>
    </div>

    <!-- 子路由视图 -->
    <router-view v-slot="{ Component }">
      <transition mode="out-in" enter-active-class="animate-slide-up" leave-active-class="animate-fade-out">
        <component :is="Component" />
      </transition>
    </router-view>
  </div>
</template>
