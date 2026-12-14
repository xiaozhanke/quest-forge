<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notification'
import { usePaperStore } from '@/stores/paper'
import { useRoute, useRouter } from 'vue-router'
import { LayoutDashboard, Library, FileText, Shield, LogOut, FileCheck, ShoppingBag } from 'lucide-vue-next'
import logoImg from '@/assets/images/logo.svg'
import BackToTop from '@/components/common/BackToTop.vue'
import NotificationCenter from '@/components/common/NotificationCenter.vue'
import ImportProofreadDialog from '@/views/paper/ImportProofreadDialog.vue'
import UserCenter from '@/views/user/index.vue'
import type { UserNotification } from '@/types/notification'

defineOptions({
  name: 'CommonLayout',
})

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const notificationStore = useNotificationStore()

const userName = computed(() => authStore.profile?.nickname || '用户')
const userCenterVisible = ref(false)
const userCenterInitialTab = ref<'profile' | 'security' | 'api'>('profile')

// 全局校对弹窗（供顶部通知中心与工作台一键唤起）
const globalProofreadVisible = ref(false)
const globalProofreadJobId = ref('')

const openImportProofread = (jobId: string) => {
  if (!jobId) return
  globalProofreadJobId.value = jobId
  globalProofreadVisible.value = true
}

const handleNotificationNavigate = (notification: UserNotification) => {
  const bizId = notification.bizId ? String(notification.bizId) : ''
  const metaJobId =
    typeof notification.metadata?.jobId === 'string' ? notification.metadata.jobId : ''
  const metaPaperId =
    typeof notification.metadata?.paperId === 'string' ? notification.metadata.paperId : ''

  if (notification.bizType === 'IMPORT_JOB' && (bizId || metaJobId)) {
    openImportProofread(bizId || metaJobId)
    return
  }
  if (notification.bizType === 'PAPER' && (bizId || metaPaperId)) {
    void router.push({ path: '/studio', query: { paperId: bizId || metaPaperId } })
    return
  }
  if (notification.bizType === 'QUESTION' || notification.bizType === 'QUESTION_GROUP') {
    void router.push('/bank')
    return
  }
  void router.push({ path: '/papers', query: { openImports: '1' } })
}

watch(
  () => authStore.isAuthenticated,
  (authenticated) => {
    if (authenticated) {
      notificationStore.registerActionHandler(handleNotificationNavigate)
      notificationStore.connect()
    } else {
      notificationStore.registerActionHandler(null)
      notificationStore.disconnect()
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  notificationStore.registerActionHandler(null)
})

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
provide('OPEN_IMPORT_PROOFREAD', openImportProofread)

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

const visibleNavItems = computed(() => navItems.value.filter((item) => item.show))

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

// 缓存视图 (keep-alive)
const mainRef = ref<HTMLElement | null>(null)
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
  <div class="selection:bg-brand-100 selection:text-brand-900 flex min-h-dvh w-full flex-col bg-slate-50 text-slate-900">
    <!-- 主内容区域 -->
    <main ref="mainRef" tabindex="-1" class="relative flex w-full flex-1 flex-col items-center overflow-x-clip outline-none">
      <back-to-top :threshold="380" :focus-target="mainRef" />
      <!-- 顶部导航栏 -->
      <div class="pointer-events-none sticky top-0 z-40 flex w-full shrink-0 justify-center px-4 pt-4">
        <nav
          aria-label="主导航"
          class="pointer-events-auto flex h-14 w-full max-w-6xl items-center justify-between gap-1 rounded-full border border-white/50 bg-white/90 px-2 shadow-lg shadow-slate-200/50 backdrop-blur-xl"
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
              class="h-8 w-8 object-contain drop-shadow-xs"
            />
            <span class="hidden text-base font-bold tracking-tight whitespace-nowrap text-slate-800 md:block">
              QuestForge <span class="hidden font-normal text-slate-500 min-[900px]:inline">试题熔炉</span>
            </span>
          </button>

          <!-- 导航链接 -->
          <div
            class="nav-pill-track relative flex flex-1 items-center justify-between rounded-full bg-slate-100/50 p-1 sm:flex-none sm:justify-start"
          >
            <button
              v-for="item in visibleNavItems"
              :key="item.path"
              type="button"
              :aria-current="item.isActive ? 'page' : undefined"
              class="nav-pill-item group relative z-10 flex flex-1 cursor-pointer items-center justify-center rounded-full border border-transparent bg-transparent px-1 py-1.5 text-sm font-medium whitespace-nowrap transition-colors duration-200 sm:flex-none sm:px-3 lg:px-5"
              :class="[
                item.isActive
                  ? 'text-brand-600'
                  : 'text-slate-500 hover:bg-white/50 hover:text-slate-800',
              ]"
              @click="navigateTo(item.path)"
            >
              <span
                class="flex items-center justify-center gap-2 motion-safe:transition-transform motion-safe:duration-150 motion-safe:group-active:scale-95"
              >
                <!-- 动态组件渲染图标 -->
                <component :is="item.icon" :size="16" aria-hidden="true" />
                <span class="hidden sm:inline">{{ item.label }}</span>
              </span>
            </button>
          </div>

          <!-- 右侧操作区 -->
          <div class="flex h-8 shrink-0 items-center gap-2.5 border-l border-slate-100 pr-2 pl-2 lg:pl-4">
            <!-- 消息通知中心 -->
            <notification-center @navigate="handleNotificationNavigate" />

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

      <div class="mx-auto flex w-full max-w-screen-2xl flex-1 flex-col px-4">
        <router-view v-slot="{ Component }">
          <keep-alive :include="cachedViews">
            <component :is="Component" />
          </keep-alive>
        </router-view>
      </div>
    </main>

    <user-center v-model="userCenterVisible" :initial-tab="userCenterInitialTab" />
    <import-proofread-dialog v-model="globalProofreadVisible" :job-id="globalProofreadJobId" />

    <!-- 首屏常驻的无障碍播报回退容器（作为 ariaNotify() 的兼容降级方案） -->
    <div class="sr-only">
      <p>系统通知播报</p>
      <div aria-live="polite" aria-atomic="true">{{ notificationStore.politeAnnouncement }}</div>
      <div aria-live="assertive" aria-atomic="true">{{ notificationStore.assertiveAnnouncement }}</div>
    </div>
  </div>
</template>

<style scoped>
.nav-pill-track {
  anchor-scope: --qf-primary-nav-active;
}

.nav-pill-item[aria-current='page'] {
  anchor-name: --qf-primary-nav-active;
}

.nav-pill-track:has(.nav-pill-item[aria-current='page'])::before {
  content: '';
  position: absolute;
  z-index: 0;
  pointer-events: none;
  position-anchor: --qf-primary-nav-active;
  /* 使用逻辑 inset 与 self-start/self-end 贴合锚点四边，避免使用不可过渡的 position-area */
  inset-block-start: anchor(self-start);
  inset-block-end: anchor(self-end);
  inset-inline-start: anchor(self-start);
  inset-inline-end: anchor(self-end);
  border-radius: 9999px;
  background-color: #ffffff;
  /* 透明边框在常规模式不可见，在 forced-colors 高对比度模式下自动渲染为可见选中边框 */
  border: 1px solid transparent;
  box-shadow: 0 1px 2px 0 rgb(0 0 0 / 0.05);
}

@media (prefers-reduced-motion: no-preference) {
  .nav-pill-track:has(.nav-pill-item[aria-current='page'])::before {
    transition: inset 0.3s cubic-bezier(0.32, 0.72, 0, 1);
  }
}

/* 不支持 CSS Anchor Positioning 的浏览器优雅回退至静态白底胶囊 */
@supports not (position-anchor: --qf-primary-nav-active) {
  .nav-pill-track::before {
    content: none;
  }

  .nav-pill-item[aria-current='page'] {
    background-color: #ffffff;
    border: 1px solid transparent;
    box-shadow: 0 1px 2px 0 rgb(0 0 0 / 0.05);
  }
}
</style>
