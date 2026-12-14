import router from '@/router'
import { defineStore } from 'pinia'
import type { LoginForm, UserProfile } from '@/types/auth'
import * as AuthApi from '@/api/auth'
import { useNotificationStore } from '@/stores/notification'

interface AuthStoreState {
  userProfile: UserProfile | null
  initialized: boolean
  isLoading: boolean
  sessionAbortController: AbortController | null
}

/** 判断浏览器 Cookie 中是否已存在 XSRF-TOKEN */
function hasXsrfCookie(): boolean {
  if (typeof document === 'undefined' || !document.cookie) {
    return false
  }
  return document.cookie.split(';').some((entry) => entry.trim().startsWith('XSRF-TOKEN='))
}

let inflightInitPromise: Promise<void> | null = null
let inflightProfilePromise: Promise<void> | null = null

export const useAuthStore = defineStore('auth', {
  state: (): AuthStoreState => ({
    userProfile: null,
    initialized: false,
    isLoading: false,
    sessionAbortController: null,
  }),

  getters: {
    isAuthenticated: (state) => !!state.userProfile,
    profile: (state): UserProfile | null => state.userProfile,
  },

  actions: {
    /** 初始化会话：单次请求同步 CSRF Cookie 并静默探测登录态（支持并发去重，未登录零 401） */
    async initSession() {
      if (inflightInitPromise) {
        return inflightInitPromise
      }
      inflightInitPromise = (async () => {
        this.isLoading = true
        try {
          const session = await AuthApi.getAuthSession()
          if (session.authenticated && session.user) {
            this.userProfile = session.user
            this.sessionAbortController = null
          } else {
            this.userProfile = null
          }
        } catch {
          this.userProfile = null
        } finally {
          this.initialized = true
          this.isLoading = false
          inflightInitPromise = null
        }
      })()
      return inflightInitPromise
    },

    /** 刷新当前已登录用户的资料（用于个人资料修改后同步状态） */
    async fetchUserProfile() {
      if (!this.isAuthenticated) {
        this.userProfile = null
        return
      }
      if (inflightProfilePromise) {
        return inflightProfilePromise
      }
      inflightProfilePromise = (async () => {
        try {
          this.userProfile = await AuthApi.getCurrentUser()
        } catch (error) {
          ElNotification.error('获取用户信息失败:' + String(error))
          this.userProfile = null
        } finally {
          inflightProfilePromise = null
        }
      })()
      return inflightProfilePromise
    },

    /** 用户名密码登录：确保已获取 CSRF Cookie，登录成功后再次同步最新 CSRF Cookie */
    async login(params: LoginForm) {
      this.sessionAbortController = null
      if (!hasXsrfCookie()) {
        await AuthApi.fetchCsrfToken()
      }
      const user = await AuthApi.login(params)
      this.userProfile = user
      this.initialized = true
      await AuthApi.fetchCsrfToken()
      return user
    },

    /** 退出登录：销毁服务端 Session，清理本地状态并跳转到登录页 */
    async logout() {
      this.sessionAbortController = null
      useNotificationStore().disconnect()
      try {
        await AuthApi.logout()
      } finally {
        this.userProfile = null
        if (router.currentRoute.value.name !== 'PasswordLogin') {
          await router.replace('/login')
        }
      }
    },

    /** 会话过期处理：中止在途请求、清理用户信息、弹窗提示并跳转登录页 */
    async handleSessionExpired() {
      if (this.sessionAbortController) {
        return
      }
      useNotificationStore().disconnect()
      this.sessionAbortController = new AbortController()
      this.sessionAbortController.abort('由于会话过期，请求被取消。')
      this.userProfile = null
      await ElMessageBox.alert('登录状态已失效或被撤销，请重新登录', '认证失败', {
        type: 'error',
        confirmButtonText: '前往登录',
      })
      await router.replace('/login')
    },
  },
})
