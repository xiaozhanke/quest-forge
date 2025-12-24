import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const CommonLayout = () => import('@/layouts/common/index.vue')

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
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
          component: () => import('@/views/login/password/PasswordLogin.vue'),
        },
        {
          path: 'oauth2',
          name: 'OAuth2Login',
          component: () => import('@/views/login/oauth2/OAuth2Login.vue'),
        },
        {
          path: 'callback',
          name: 'OAuth2Callback',
          component: () => import('@/views/login/oauth2/OAuth2Callback.vue'),
        },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

router.beforeEach(async (to, from, next) => {
  const authStore = useAuthStore()
  // 目标路由是否需要认证？（通过 meta 字段判断）
  const requiresAuth = to.matched.some((record) => record.meta.requiresAuth)

  // 确保 OIDC 用户信息已加载（或尝试加载）
  // 这一步很重要，首先检查 sessionStorage 中是否已有登录状态
  if (!authStore.oidcEventsInitialized) {
    await authStore.loadUser()
  }

  if (requiresAuth && !authStore.isAuthenticated) {
    // 需要认证，但 OIDC 令牌无效
    // 保存用户想去的页面，登录后可以跳转回去
    const redirectPath = to.fullPath
    // 重定向到我们自己的前端登录页
    next({ name: 'PasswordLogin', query: { redirect: redirectPath } })
  } else if (to.name === 'PasswordLogin' && authStore.isAuthenticated) {
    // 已登录用户访问登录页，路由到首页
    next({ name: 'Home' })
  } else {
    // 无需认证，或者已认证，直接放行
    next()
  }
})

export default router
