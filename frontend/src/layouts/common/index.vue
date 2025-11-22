<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'
import { useRoute, useRouter } from 'vue-router'
import { LayoutDashboard, Library, FileText, Shield, LogOut } from 'lucide-vue-next'
import logoImg from '@/assets/images/logo.jpeg'

defineOptions({
  name: 'CommonLayout',
})

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const userName = computed(() => authStore.profile?.nickname || '用户')

// Navigation State
const currentPath = computed(() => route.path)

const isDashboard = computed(() => currentPath.value.startsWith('/dashboard'))
const isBank = computed(() => currentPath.value.startsWith('/bank'))
const isStudio = computed(() => currentPath.value.startsWith('/studio'))
const isAdmin = computed(() => currentPath.value.startsWith('/system'))

const handleLogout = async () => {
  await authStore.logout()
  await router.push('/login')
}

const navigateTo = async (path: string) => {
  await router.push(path)
}

// Mock Paper Count
const paperQuestionsCount = ref(0)

// Cached views for keep-alive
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
  <div class="common-layout">
    <!-- Floating Dock / Top Nav -->
    <div class="nav-dock-container">
      <nav class="nav-dock">
        <!-- Logo Area -->
        <div class="logo-section" @click="navigateTo('/dashboard')">
          <img :src="logoImg" alt="Logo" />
          <span class="app-title"> QuestForge <span class="subtitle">试题熔炉</span> </span>
        </div>

        <!-- Navigation Links -->
        <div class="nav-links">
          <button class="nav-item" :class="{ 'is-active': isDashboard }" @click="navigateTo('/dashboard')">
            <LayoutDashboard :size="16" />
            <span class="link-text">工作台</span>
          </button>
          <button class="nav-item" :class="{ 'is-active': isBank }" @click="navigateTo('/bank')">
            <Library :size="16" />
            <span class="link-text">题库</span>
          </button>
          <button class="nav-item" :class="{ 'is-active': isStudio }" @click="navigateTo('/studio')">
            <FileText :size="16" />
            <span class="link-text">组卷</span>
          </button>
          <button class="nav-item" :class="{ 'is-active': isAdmin }" @click="navigateTo('/system/user')">
            <Shield :size="16" />
            <span class="link-text">管理</span>
          </button>
        </div>

        <!-- Right Actions -->
        <div class="action-section">
          <!-- Paper Count Badge -->
          <div
            class="action-btn paper-count"
            :class="{ 'has-count': paperQuestionsCount > 0 }"
            title="当前试卷题目数"
            @click="navigateTo('/studio')"
          >
            <span>{{ paperQuestionsCount }}</span>
          </div>

          <!-- Profile Trigger -->
          <div
            class="action-btn user-profile"
            :class="{ 'no-avatar': !authStore.profile?.avatar }"
            title="个人中心"
            @click="navigateTo('/user/profile')"
          >
            <img v-if="authStore.profile?.avatar" :src="authStore.profile.avatar" />
            <span v-else>{{ userName?.[0]?.toUpperCase() }}</span>
          </div>

          <button class="logout-btn" title="退出登录" @click="handleLogout">
            <LogOut :size="18" />
          </button>
        </div>
      </nav>
    </div>

    <!-- Main Content Area -->
    <main class="main-content">
      <div class="content-wrapper">
        <router-view v-slot="{ Component }">
          <keep-alive :include="cachedViews">
            <component :is="Component" :key="route.fullPath" />
          </keep-alive>
        </router-view>
      </div>
    </main>
  </div>
</template>

<style scoped lang="scss">
.common-layout {
  min-height: 100vh;
  background-color: #f8fafc; // slate-50
  color: #0f172a; // slate-900
  display: flex;
  flex-direction: column;

  ::selection {
    background-color: #dbeafe; // blue-100
    color: #1e3a8a; // blue-900
  }
}

.nav-dock-container {
  position: sticky;
  top: 0;
  z-index: 40;
  display: flex;
  justify-content: center;
  padding-top: 1rem;
  padding-left: 1rem;
  padding-right: 1rem;
  pointer-events: none;
}

.nav-dock {
  pointer-events: auto;
  background-color: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(24px);
  border: 1px solid rgba(255, 255, 255, 0.5);
  box-shadow:
    0 4px 6px -1px rgba(226, 232, 240, 0.5),
    0 2px 4px -1px rgba(226, 232, 240, 0.25); // shadow-slate-200/50
  border-radius: 9999px;
  height: 3.5rem; // 14
  padding: 0 0.5rem;
  display: flex;
  align-items: center;
  gap: 0.25rem;
  width: 100%;
  max-width: 64rem; // max-w-5xl
  justify-content: space-between;
}

.logo-section {
  display: none;
  align-items: center;
  gap: 0.75rem;
  padding-left: 1rem;
  padding-right: 1rem;
  border-right: 1px solid #f1f5f9; // slate-100
  height: 2rem;
  cursor: pointer;
  user-select: none;

  @media (min-width: 640px) {
    display: flex;
  }

  img {
    width: 2rem;
    height: 2rem;
    border-radius: 0.5rem;
    box-shadow:
      0 4px 6px -1px rgba(0, 0, 0, 0.1),
      0 2px 4px -1px rgba(0, 0, 0, 0.06);
    object-fit: cover;
  }

  .app-title {
    font-weight: 700;
    font-size: 1rem;
    letter-spacing: -0.025em;
    color: #1e293b; // slate-800
    display: block;

    .subtitle {
      font-weight: 400;
      color: #94a3b8; // slate-400
    }
  }
}

.nav-links {
  display: flex;
  align-items: center;
  background-color: rgba(241, 245, 249, 0.5); // slate-100/50
  padding: 0.25rem;
  border-radius: 9999px;
}

.nav-item {
  padding: 0.375rem 1.25rem;
  border-radius: 9999px;
  font-size: 0.875rem; // text-sm
  font-weight: 500;
  transition: all 0.2s;
  display: flex;
  align-items: center;
  gap: 0.5rem;
  cursor: pointer;
  border: none;
  background: transparent;
  color: #64748b; // slate-500

  .link-text {
    display: none;
    font-weight: 500;
    @media (min-width: 640px) {
      display: inline;
    }
  }

  &:hover {
    color: #1e293b; // slate-800
    background-color: rgba(255, 255, 255, 0.5);
  }

  &.is-active {
    background-color: #ffffff;
    color: #2563eb; // blue-600
    box-shadow: 0 1px 2px 0 rgba(0, 0, 0, 0.05);
  }
}

.action-section {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding-left: 1rem;
  padding-right: 0.5rem;
  height: 2rem;
  border-left: 1px solid #f1f5f9; // slate-100
}

.action-btn {
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 2rem;
  height: 2rem;
  border-radius: 9999px;
  transition: background-color 0.2s;
  font-size: 0.75rem; // text-xs
  font-weight: 700;

  &.paper-count {
    background-color: #f1f5f9; // slate-100
    color: #94a3b8; // slate-400

    &:hover {
      background-color: #e2e8f0; // slate-200
    }

    &.has-count {
      background-color: #dbeafe; // blue-100
      color: #2563eb; // blue-600
    }
  }

  &.user-profile {
    border: 1px solid #e2e8f0; // slate-200
    overflow: hidden;
    transition: all 0.2s;

    &:hover {
      box-shadow: 0 0 0 2px #bfdbfe; // ring-blue-200
    }

    &.no-avatar {
      color: #64748b; // slate-500
    }

    img {
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
  }
}

.logout-btn {
  margin-left: 0.5rem;
  color: #94a3b8; // slate-400
  border: none;
  background: transparent;
  cursor: pointer;
  display: flex;
  align-items: center;
  padding: 0;
  transition: color 0.2s;

  &:hover {
    color: #475569; // slate-600
  }
}

.main-content {
  flex: 1;
  position: relative;
  z-index: 0;
  padding: 1.5rem;
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.content-wrapper {
  width: 100%;
  max-width: 72rem; // max-w-6xl
}
</style>
