<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'
import { usePaperStore } from '@/stores/paper'
import { useRoute, useRouter } from 'vue-router'
import { LayoutDashboard, Library, FileText, Shield, LogOut, FileCheck, ShoppingBag } from 'lucide-vue-next'
import logoImg from '@/assets/images/logo.jpeg'
import UserCenter from '@/views/user/index.vue'

defineOptions({
  name: 'CommonLayout',
})

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const userName = computed(() => authStore.profile?.nickname || '用户')
const userCenterVisible = ref(false)
const userCenterInitialTab = ref<'profile' | 'security' | 'api'>('profile')

// 用户中心关闭时的回调函数列表
const userCenterCloseCallbacks = ref<Array<() => void>>([])

// 打开用户中心（可指定初始页签）
const openUserCenter = (tab: 'profile' | 'security' | 'api' = 'profile') => {
  userCenterInitialTab.value = tab
  userCenterVisible.value = true
}

// 关闭用户中心时触发所有回调
watch(userCenterVisible, (visible) => {
  if (!visible) {
    userCenterCloseCallbacks.value.forEach((callback) => callback())
  }
})

// 注册用户中心关闭时的回调
const onUserCenterClosed = (callback: () => void) => {
  userCenterCloseCallbacks.value.push(callback)
}

// 提供给子组件使用
provide('OPEN_USER_CENTER', openUserCenter)
provide('ON_USER_CENTER_CLOSED', onUserCenterClosed)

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

// 当前路径
const currentPath = computed(() => route.path)

// 是否有管理员权限
const hasAdminPermission = computed(() => {
  return authStore.profile?.roles?.some((role) => role.code === 'ADMIN')
})

// 导航项
const navItems = computed(() => [
  {
    label: '工作台',
    path: '/dashboard',
    icon: LayoutDashboard,
    isActive: currentPath.value.startsWith('/dashboard'),
    show: true,
  },
  {
    label: '题库',
    path: '/bank',
    icon: Library,
    isActive: currentPath.value.startsWith('/bank'),
    show: true,
  },
  {
    label: '组卷',
    path: '/studio',
    icon: FileText,
    isActive: currentPath.value.startsWith('/studio'),
    show: true,
  },
  {
    label: '试卷',
    path: '/papers',
    icon: FileCheck,
    isActive: currentPath.value.startsWith('/papers'),
    show: true,
  },
  {
    label: '管理',
    path: '/system/user',
    icon: Shield,
    isActive: currentPath.value.startsWith('/system'),
    show: hasAdminPermission.value, // 权限控制
  },
])

const handleLogout = async () => {
  await authStore.logout()
  await router.push('/login')
}

const navigateTo = async (path: string) => {
  await router.push(path)
}

// 试卷计数
const paperStore = usePaperStore()
const paperQuestionsCount = computed(() => paperStore.count)

// 滚动容器 Ref
const mainContentRef = ref<HTMLElement | null>(null)
provide('SCROLL_CONTAINER', mainContentRef)

// 缓存视图 (keep-alive)
const cachedViews = ref<string[]>([])
watch(
  () => route.matched,
  (matched) => {
    const matchedRoute = matched[matched.length - 1]
    if (matchedRoute?.name && matchedRoute?.meta?.keepAlive) {
      const name = matchedRoute.name as string
      if (!cachedViews.value.includes(name)) {
        cachedViews.value.push(name)
      }
    }
  },
  { immediate: true },
)
</script>

<template>
  <div
    class="selection:bg-brand-100 selection:text-brand-900 flex h-dvh w-screen flex-col overflow-hidden bg-slate-50 text-slate-900"
  >
    <!-- 主内容区域 (滚动容器) -->
    <main
      ref="mainContentRef"
      class="relative flex w-full flex-1 flex-col items-center overflow-x-hidden overflow-y-scroll"
    >
      <!-- 顶部导航栏 (在滚动容器内部，sticky 才能生效) -->
      <div class="pointer-events-none sticky top-0 z-40 flex w-full justify-center px-4 pt-4">
        <nav
          aria-label="主导航"
          class="pointer-events-auto flex h-14 w-full max-w-5xl items-center justify-between gap-1 rounded-full border border-white/50 bg-white/90 px-2 shadow-lg shadow-slate-200/50 backdrop-blur-xl"
        >
          <!-- Logo -->
          <button
            type="button"
            aria-label="返回工作台"
            class="hidden h-8 shrink-0 cursor-pointer items-center gap-3 border-y-0 border-r border-l-0 border-slate-100 bg-transparent pr-4 pl-4 text-left select-none sm:flex"
            @click="navigateTo('/dashboard')"
          >
            <img
              :src="logoImg"
              width="32"
              height="32"
              alt="QuestForge 徽标"
              class="h-8 w-8 rounded-lg object-cover shadow-sm"
            />
            <span class="hidden text-base font-bold tracking-tight whitespace-nowrap text-slate-800 md:block">
              QuestForge <span class="hidden font-normal text-slate-500 min-[900px]:inline">试题熔炉</span>
            </span>
          </button>

          <!-- 导航链接 -->
          <div
            class="flex flex-1 items-center justify-between rounded-full bg-slate-100/50 p-1 sm:flex-none sm:justify-start"
          >
            <template v-for="item in navItems" :key="item.path">
              <button
                v-if="item.show"
                type="button"
                :aria-current="item.isActive ? 'page' : undefined"
                class="flex flex-1 cursor-pointer items-center justify-center gap-2 rounded-full border-none bg-transparent px-1 py-1.5 text-sm font-medium whitespace-nowrap transition-all active:scale-95 sm:flex-none sm:px-3 lg:px-5"
                :class="[
                  item.isActive
                    ? 'text-brand-600 bg-white shadow-sm'
                    : 'text-slate-500 hover:bg-white/50 hover:text-slate-800',
                ]"
                @click="navigateTo(item.path)"
              >
                <!-- 动态组件渲染图标 -->
                <component :is="item.icon" :size="16" aria-hidden="true" />
                <span class="hidden sm:inline">{{ item.label }}</span>
              </button>
            </template>
          </div>

          <!-- 右侧操作区 -->
          <div class="flex h-8 shrink-0 items-center gap-3 border-l border-slate-100 pr-2 pl-2 lg:pl-4">
            <!-- 试卷计数徽标 -->
            <button
              type="button"
              aria-label="前往试卷工坊"
              class="flex h-8 w-8 cursor-pointer items-center justify-center rounded-full border-none p-0 text-xs font-bold tabular-nums transition-colors"
              :class="[
                paperQuestionsCount > 0
                  ? 'bg-brand-100 text-brand-600'
                  : 'bg-slate-100 text-slate-500 hover:bg-slate-200',
              ]"
              title="当前试卷题目数"
              @click="navigateTo('/studio')"
            >
              <transition mode="out-in" enter-active-class="animate-switch-in" leave-active-class="animate-switch-out">
                <span v-if="paperQuestionsCount > 0" :key="paperQuestionsCount">{{ paperQuestionsCount }}</span>
                <shopping-bag v-else key="empty" :size="16" aria-hidden="true" />
              </transition>
            </button>

            <!-- 个人中心 -->
            <button
              type="button"
              aria-label="打开个人中心"
              class="ring-brand-200 h-8 w-8 cursor-pointer overflow-hidden rounded-full border-2 border-white bg-transparent p-0 text-slate-500 shadow-sm transition-all hover:ring-2"
              title="个人中心"
              @click="userCenterVisible = true"
            >
              <img
                v-if="authStore.profile?.avatar"
                :src="authStore.profile.avatar"
                width="32"
                height="32"
                alt="用户头像"
                class="h-full w-full object-cover"
              />
              <span
                v-else
                class="flex h-full w-full items-center justify-center text-xs font-bold text-white"
                :class="getAvatarColorClass(userName)"
              >
                {{ userName?.[0]?.toUpperCase() }}
              </span>
            </button>

            <button
              type="button"
              aria-label="退出登录"
              class="ml-2 flex cursor-pointer items-center border-none bg-transparent p-0 text-slate-500 transition-colors hover:text-slate-700"
              title="退出登录"
              @click="handleLogout"
            >
              <log-out :size="18" aria-hidden="true" />
            </button>
          </div>
        </nav>
      </div>

      <div class="mx-auto w-full max-w-screen-2xl px-4">
        <router-view v-slot="{ Component }">
          <keep-alive :include="cachedViews">
            <component :is="Component" />
          </keep-alive>
        </router-view>
      </div>
    </main>

    <user-center v-model="userCenterVisible" :initial-tab="userCenterInitialTab" />
  </div>
</template>
