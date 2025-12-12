<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'
import { useRoute, useRouter } from 'vue-router'
import { LayoutDashboard, Library, FileText, Shield, LogOut, FileCheck } from 'lucide-vue-next'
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

// 导航状态
const currentPath = computed(() => route.path)

const isDashboard = computed(() => currentPath.value.startsWith('/dashboard'))
const isBank = computed(() => currentPath.value.startsWith('/bank'))
const isStudio = computed(() => currentPath.value.startsWith('/studio'))
const isPaper = computed(() => currentPath.value.startsWith('/papers'))
const isAdmin = computed(() => currentPath.value.startsWith('/system'))

const hasAdminPermission = computed(() => {
  return authStore.profile?.roles?.some((role) => role.code === 'ADMIN')
})

const handleLogout = async () => {
  await authStore.logout()
  await router.push('/login')
}

const navigateTo = async (path: string) => {
  await router.push(path)
}

// 模拟试卷计数
const paperQuestionsCount = ref(0)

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
  <div class="h-screen w-screen overflow-hidden bg-slate-50 text-slate-900 flex flex-col selection:bg-blue-100 selection:text-blue-900">
    <!-- 主内容区域 (滚动容器) -->
    <main class="flex-1 relative w-full overflow-y-scroll overflow-x-hidden flex flex-col items-center">
      <!-- 顶部导航栏 (在滚动容器内部，sticky 才能生效) -->
      <div class="sticky top-0 z-40 flex justify-center pt-4 px-4 pointer-events-none w-full">
        <nav
          class="pointer-events-auto bg-white/90 backdrop-blur-xl border border-white/50 shadow-lg shadow-slate-200/50 rounded-full h-14 px-2 flex items-center gap-1 w-full max-w-5xl justify-between"
        >
          <!-- Logo -->
          <div
            class="hidden sm:flex items-center gap-3 pl-4 pr-4 border-r border-slate-100 h-8 cursor-pointer select-none shrink-0"
            @click="navigateTo('/dashboard')"
          >
            <img :src="logoImg" alt="Logo" class="w-8 h-8 rounded-lg shadow-sm object-cover" />
            <span class="hidden md:block font-bold text-base tracking-tight text-slate-800 whitespace-nowrap">
              QuestForge <span class="hidden min-[900px]:inline font-normal text-slate-400">试题熔炉</span>
            </span>
          </div>

          <!-- 导航链接 -->
          <div
            class="flex items-center bg-slate-100/50 p-1 rounded-full flex-1 sm:flex-none sm:justify-start justify-between"
          >
            <button
              class="flex-1 sm:flex-none flex items-center justify-center gap-2 px-1 py-1.5 sm:px-3 lg:px-5 rounded-full text-sm font-medium transition-all cursor-pointer border-none bg-transparent hover:bg-white/50 active:scale-95 whitespace-nowrap"
              :class="[isDashboard ? 'bg-white text-blue-600 shadow-sm' : 'text-slate-500 hover:text-slate-800']"
              @click="navigateTo('/dashboard')"
            >
              <layout-dashboard :size="16" />
              <span class="hidden sm:inline">工作台</span>
            </button>
            <button
              class="flex-1 sm:flex-none flex items-center justify-center gap-2 px-1 py-1.5 sm:px-3 lg:px-5 rounded-full text-sm font-medium transition-all cursor-pointer border-none bg-transparent hover:bg-white/50 active:scale-95 whitespace-nowrap"
              :class="[isBank ? 'bg-white text-blue-600 shadow-sm' : 'text-slate-500 hover:text-slate-800']"
              @click="navigateTo('/bank')"
            >
              <library :size="16" />
              <span class="hidden sm:inline">题库</span>
            </button>
            <button
              class="flex-1 sm:flex-none flex items-center justify-center gap-2 px-1 py-1.5 sm:px-3 lg:px-5 rounded-full text-sm font-medium transition-all cursor-pointer border-none bg-transparent hover:bg-white/50 active:scale-95 whitespace-nowrap"
              :class="[isStudio ? 'bg-white text-blue-600 shadow-sm' : 'text-slate-500 hover:text-slate-800']"
              @click="navigateTo('/studio')"
            >
              <file-text :size="16" />
              <span class="hidden sm:inline">组卷</span>
            </button>
            <button
              class="flex-1 sm:flex-none flex items-center justify-center gap-2 px-1 py-1.5 sm:px-3 lg:px-5 rounded-full text-sm font-medium transition-all cursor-pointer border-none bg-transparent hover:bg-white/50 active:scale-95 whitespace-nowrap"
              :class="[isPaper ? 'bg-white text-blue-600 shadow-sm' : 'text-slate-500 hover:text-slate-800']"
              @click="navigateTo('/papers')"
            >
              <file-check :size="16" />
              <span class="hidden sm:inline">试卷</span>
            </button>
            <button
              v-if="hasAdminPermission"
              class="flex-1 sm:flex-none flex items-center justify-center gap-2 px-1 py-1.5 sm:px-3 lg:px-5 rounded-full text-sm font-medium transition-all cursor-pointer border-none bg-transparent hover:bg-white/50 active:scale-95 whitespace-nowrap"
              :class="[isAdmin ? 'bg-white text-blue-600 shadow-sm' : 'text-slate-500 hover:text-slate-800']"
              @click="navigateTo('/system/user')"
            >
              <shield :size="16" />
              <span class="hidden sm:inline">管理</span>
            </button>
          </div>

          <!-- 右侧操作区 -->
          <div class="flex items-center gap-3 pl-2 lg:pl-4 pr-2 h-8 border-l border-slate-100 shrink-0">
            <!-- 试卷计数徽标 -->
            <div
              class="cursor-pointer flex items-center justify-center w-8 h-8 rounded-full transition-colors text-xs font-bold"
              :class="[
                paperQuestionsCount > 0 ? 'bg-blue-100 text-blue-600' : 'bg-slate-100 text-slate-400 hover:bg-slate-200',
              ]"
              title="当前试卷题目数"
              @click="navigateTo('/studio')"
            >
              {{ paperQuestionsCount }}
            </div>

            <!-- 个人中心 -->
            <div
              class="cursor-pointer w-8 h-8 rounded-full border-2 border-white shadow-sm hover:ring-2 ring-blue-200 transition-all overflow-hidden text-slate-500"
              :class="{ 'text-slate-400': !authStore.profile?.avatar }"
              title="个人中心"
              @click="userCenterVisible = true"
            >
              <img v-if="authStore.profile?.avatar" :src="authStore.profile.avatar" class="w-full h-full object-cover" />
              <div
                v-else
                class="w-full h-full flex items-center justify-center font-bold text-white text-xs"
                :class="getAvatarColorClass(userName)"
              >
                {{ userName?.[0]?.toUpperCase() }}
              </div>
            </div>

            <button
              class="ml-2 text-slate-400 hover:text-slate-600 border-none bg-transparent cursor-pointer flex items-center p-0 transition-colors"
              title="退出登录"
              @click="handleLogout"
            >
              <log-out :size="18" />
            </button>
          </div>
        </nav>
      </div>

      <div class="max-w-screen-2xl mx-auto px-2 w-full">
        <router-view v-slot="{ Component }">
          <keep-alive :include="cachedViews">
            <component :is="Component" :key="route.fullPath" />
          </keep-alive>
        </router-view>
      </div>
    </main>

    <user-center v-model="userCenterVisible" />
  </div>
</template>
