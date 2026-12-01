import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const CommonLayout = () => import('@/layouts/common/index.vue')

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) {
      return savedPosition
    }
    if (to.path === from.path) {
      return false
    }
    return { top: 0 }
  },
  routes: [
    {
      path: '/',
      name: 'Home',
      component: CommonLayout,
      redirect: '/dashboard',
      meta: {
        title: '首页',
        requiresAuth: true, // 默认所有页面都需要认证
      },
      children: [
        {
          path: 'dashboard',
          name: 'Dashboard',
          component: () => import('@/views/dashboard/index.vue'),
          meta: {
            title: '仪表盘',
          },
        },
        {
          path: 'bank',
          name: 'Bank',
          component: () => import('@/views/bank/index.vue'),
          meta: {
            title: '资源题库',
          },
        },
        {
          path: 'studio',
          name: 'Studio',
          component: () => import('@/views/studio/index.vue'),
          meta: {
            title: '试卷工坊',
          },
        },
        {
          path: 'papers',
          name: 'PaperManagement',
          component: () => import('@/views/paper/index.vue'),
          meta: {
            title: '试卷管理',
          },
        },
        {
          path: 'system',
          component: () => import('@/views/system/index.vue'),
          redirect: '/system/user',
          children: [
            {
              path: 'user',
              name: 'UserManagement',
              component: () => import('@/views/system/user/index.vue'),
              meta: {
                title: '用户管理',
              },
            },
            {
              path: 'permission',
              name: 'PermissionManagement',
              component: () => import('@/views/system/permission/index.vue'),
              meta: {
                title: '权限配置',
              },
            },
          ],
        },
      ],
    },
    {
      path: '/login',
      name: 'Login',
      redirect: '/login/password',
      component: () => import('@/views/login/index.vue'),
      meta: {
        requiresAuth: false,
      },
      children: [
        {
          path: 'password',
          name: 'PasswordLogin',
          component: () => import('@/views/login/PasswordLogin.vue'),
          meta: {
            title: '账号登录',
          },
        },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

router.beforeEach(async (to) => {
  const authStore = useAuthStore()
  const requiresAuth = to.matched.some((record) => record.meta.requiresAuth)

  if (!authStore.initialized) {
    await authStore.initSession()
  }

  if (requiresAuth && !authStore.isAuthenticated) {
    return {
      name: 'PasswordLogin',
      query: { redirect: to.fullPath },
    }
  }

  if (to.matched.some((record) => record.path === '/login') && authStore.isAuthenticated) {
    const rawRedirect = to.query.redirect
    if (typeof rawRedirect === 'string' && rawRedirect.startsWith('/') && !rawRedirect.startsWith('//') && !rawRedirect.startsWith('/login')) {
      return rawRedirect
    }
    return { name: 'Home' }
  }

  return true
})

export default router
