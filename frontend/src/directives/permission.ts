import { useAuthStore } from '@/stores/auth'
import type { App, Directive, DirectiveBinding } from 'vue'

/**
 * 权限指令 v-permission
 * 使用方式：
 * <button v-permission="['ADMIN']">删除</button>
 * <button v-permission="['ADMIN', 'TEACHER']">编辑</button>
 */
const permission: Directive = {
  mounted(el: HTMLElement, binding: DirectiveBinding) {
    const { value } = binding
    const authStore = useAuthStore()
    const userRoles = authStore.userProfile?.roles?.map((r) => r.code) || []

    if (value && value instanceof Array && value.length > 0) {
      const requiredRoles = value
      const hasPermission = userRoles.some((role) => requiredRoles.includes(role))

      if (!hasPermission) {
        if (el.parentNode) {
          el.parentNode.removeChild(el)
        }
      }
    } else {
      throw new Error(`need roles! Like v-permission="['ADMIN','TEACHER']"`)
    }
  },
}

export function setupPermission(app: App) {
  app.directive('permission', permission)
}
