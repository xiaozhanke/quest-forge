<script setup lang="ts">
import { useRoute } from 'vue-router'
import { Users, ShieldCheck } from 'lucide-vue-next'

defineOptions({
  name: 'SystemIndex',
})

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
      <nav
        aria-label="系统管理导航"
        class="sys-nav-track relative inline-flex rounded-xl border border-slate-200 bg-white p-1 shadow-2xs"
      >
        <router-link
          v-for="tab in tabs"
          :key="tab.path"
          :to="tab.path"
          :aria-current="isActive(tab.path) ? 'page' : undefined"
          class="sys-nav-item group relative z-10 flex cursor-pointer items-center rounded-lg border border-transparent px-4 py-2 text-sm font-medium whitespace-nowrap no-underline transition-colors duration-200 focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-1 focus-visible:outline-none"
          :class="[
            isActive(tab.path)
              ? 'text-white'
              : 'bg-transparent text-slate-600 hover:bg-slate-50 hover:text-slate-900',
          ]"
        >
          <span
            class="flex items-center gap-1.5 motion-safe:transition-transform motion-safe:duration-150 motion-safe:group-active:scale-95"
          >
            <component :is="tab.icon" :size="15" aria-hidden="true" />
            <span>{{ tab.name }}</span>
          </span>
        </router-link>
      </nav>
      <div id="system-header-actions" class="flex min-h-[38px] flex-wrap items-center gap-3"></div>
    </div>

    <!-- 子路由视图 -->
    <router-view v-slot="{ Component }">
      <transition name="sys-view" mode="out-in">
        <component :is="Component" />
      </transition>
    </router-view>
  </div>
</template>

<style scoped>
/* CSS Anchor Positioning 滑动品牌蓝胶囊 */
.sys-nav-track {
  anchor-scope: --qf-system-tab-active;
}

.sys-nav-item[aria-current='page'] {
  anchor-name: --qf-system-tab-active;
}

.sys-nav-track:has(.sys-nav-item[aria-current='page'])::before {
  content: '';
  position: absolute;
  z-index: 0;
  pointer-events: none;
  position-anchor: --qf-system-tab-active;
  /* 使用逻辑 inset 与 self-start/self-end 贴合锚点四边，避免使用不可过渡的 position-area */
  inset-block-start: anchor(self-start);
  inset-block-end: anchor(self-end);
  inset-inline-start: anchor(self-start);
  inset-inline-end: anchor(self-end);
  border-radius: 0.5rem;
  background-color: var(--color-brand-600);
  /* 透明边框在常规模式不可见，在 forced-colors 高对比度模式下自动渲染为可见选中边框 */
  border: 1px solid transparent;
  box-shadow: 0 1px 2px 0 rgb(0 0 0 / 0.05);
}

@media (prefers-reduced-motion: no-preference) {
  .sys-nav-track:has(.sys-nav-item[aria-current='page'])::before {
    transition: inset 0.25s cubic-bezier(0.32, 0.72, 0, 1);
  }
}

/* 不支持 CSS Anchor Positioning 的浏览器优雅回退至静态品牌蓝胶囊 */
@supports not (position-anchor: --qf-system-tab-active) {
  .sys-nav-track::before {
    content: none;
  }

  .sys-nav-item[aria-current='page'] {
    background-color: var(--color-brand-600);
    box-shadow: 0 1px 2px 0 rgb(0 0 0 / 0.05);
  }
}

/* 轻量化子路由 150ms 淡入淡出过渡 */
.sys-view-enter-active,
.sys-view-leave-active {
  transition: opacity 0.15s ease;
}

.sys-view-enter-from,
.sys-view-leave-to {
  opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
  .sys-view-enter-active,
  .sys-view-leave-active {
    transition: none;
  }
}
</style>
