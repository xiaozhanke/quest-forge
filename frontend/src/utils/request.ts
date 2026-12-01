import axios, { type AxiosRequestConfig } from 'axios'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from '@/types/error'
import type { FieldViolation, RestErrorResponse } from '@/types/api'

// 拓展 AxiosRequestConfig 类型
declare module 'axios' {
  interface AxiosRequestConfig {
    // 是否开启全局遮罩
    showLoading?: boolean
    // 是否跳过认证过期处理
    noAuth?: boolean
    // 是否静默异常（不触发全局 ElNotification）
    silent?: boolean
  }
}

const CSRF_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE'])

/** 从 document.cookie 中读取并解码指定名称的 Cookie 值 */
function readCookie(name: string): string | null {
  if (typeof document === 'undefined' || !document.cookie) {
    return null
  }
  const prefix = `${name}=`
  for (const rawEntry of document.cookie.split(';')) {
    const entry = rawEntry.trim()
    if (entry.startsWith(prefix)) {
      return decodeURIComponent(entry.slice(prefix.length))
    }
  }
  return null
}

const instance = axios.create({
  timeout: 30000,
  withCredentials: true,
  xsrfCookieName: 'XSRF-TOKEN',
  xsrfHeaderName: 'X-XSRF-TOKEN',
  baseURL: import.meta.env.VITE_API_ROOT,
  // 自定义参数序列化逻辑，处理 GET 请求空参数
  paramsSerializer: {
    serialize(params) {
      const searchParams = new URLSearchParams()
      Object.entries(params).forEach(([key, value]) => {
        // 过滤空值
        if (value !== undefined && value !== null && value !== '') {
          searchParams.append(key, String(value))
        }
      })
      return searchParams.toString()
    },
  },
})

// 加载状态变量
let loadingInstance: ReturnType<typeof ElLoading.service>
let activeRequests = 0

// 请求拦截器
instance.interceptors.request.use(
  (config) => {
    // 显示 loading
    if (config.showLoading === true) {
      activeRequests++
      if (activeRequests === 1) {
        loadingInstance = ElLoading.service({
          lock: true,
          fullscreen: true,
          text: '加载中...',
          background: 'rgba(255, 255, 255, 0.5)',
          customClass: 'global-request-loading',
        })
      }
    }
    const authStore = useAuthStore()
    if (authStore.sessionAbortController) {
      // 将中止信号附加到请求上
      config.signal = authStore.sessionAbortController.signal
    }
    // 对变更类请求兜底写入 X-XSRF-TOKEN，配合 Spring Security csrf.spa()
    const method = (config.method || 'GET').toUpperCase()
    if (CSRF_METHODS.has(method)) {
      const xsrfToken = readCookie('XSRF-TOKEN')
      if (xsrfToken) {
        config.headers['X-XSRF-TOKEN'] = xsrfToken
      }
    }
    return config
  },
  (error) => {
    if (error.config?.showLoading === true) {
      activeRequests--
      if (activeRequests <= 0) {
        activeRequests = 0
        loadingInstance?.close()
      }
    }
    return Promise.reject(error instanceof Error ? error : new Error(String(error)))
  },
)

// 响应拦截器
instance.interceptors.response.use(
  (response) => {
    // 关闭 loading
    if (response.config.showLoading === true) {
      activeRequests--
      if (activeRequests <= 0) {
        activeRequests = 0
        loadingInstance?.close()
      }
    }
    // 如果是下载文件的响应，直接返回
    if (response.config.responseType === 'blob') {
      return response
    }
    return response.data
  },
  async (error) => {
    // 关闭 loading
    if (error.config?.showLoading === true) {
      activeRequests--
      if (activeRequests <= 0) {
        activeRequests = 0
        loadingInstance?.close()
      }
    }

    // 优先处理中止错误
    if (axios.isCancel(error)) {
      return Promise.reject(error)
    }

    // 异常信息对象，用于承载处理过的异常信息
    const errorInfo = {
      // HTTP 状态码
      code: 0,
      // 业务状态码
      status: 'UNKNOWN_ERROR',
      // 用于通知的标题
      title: '请求异常',
      // 用于通知和业务代码 catch 的消息
      message: '发生未知错误',
    }

    if (error.response) {
      // 服务器返回了响应，但 HTTP 状态码非 2xx
      const { status: httpStatusCode, data: { error: restError = {} } = {} } = error.response
      const { status: backendStatus, message: backendMessage, details: backendDetails } = restError
      errorInfo.code = httpStatusCode
      errorInfo.status = backendStatus ?? 'HTTP_ERROR'
      // 根据 HTTP 状态码进行异常处理
      switch (httpStatusCode) {
        case 400:
          errorInfo.title = '参数错误'
          errorInfo.message = backendMessage || '请求参数错误'
          if (Array.isArray(backendDetails) && backendDetails.length > 0) {
            const detailMsg = backendDetails
              .map((detail: FieldViolation) => detail.description)
              .filter(Boolean)
              .join('；')
            if (detailMsg) {
              errorInfo.message += `：${detailMsg}`
            }
          }
          break
        case 401:
          if (error.config?.noAuth !== true) {
            // 401 Unauthorized 需要清理本地会话并触发过期提示
            await useAuthStore().handleSessionExpired()
            // 中断 Promise 链，防止业务代码的 catch 继续执行
            return new Promise(() => {})
          }
          errorInfo.title = '认证失败'
          errorInfo.message = backendMessage || '身份认证失败'
          break
        case 403:
          errorInfo.title = '禁止访问'
          errorInfo.message = backendMessage || '您没有权限执行此操作'
          break
        case 404:
          errorInfo.title = '资源未找到'
          errorInfo.message = backendMessage || '请求的资源未找到'
          break
        case 500:
          errorInfo.title = '服务器错误'
          errorInfo.message = backendMessage || '服务器内部错误，请联系管理员'
          break
        default:
          errorInfo.title = '请求错误'
          errorInfo.message = backendMessage || `HTTP 请求错误，状态码: ${httpStatusCode}`
      }
    } else if (error.request) {
      // 请求已发出，但没有收到响应 (网络错误)
      errorInfo.status = error.code || 'NETWORK_ERROR'
      errorInfo.title = '网络异常'
      switch (error.code) {
        case 'ECONNABORTED':
          errorInfo.title = '请求超时'
          errorInfo.message = '请求超时，请检查您的网络或联系管理员'
          break
        case 'ERR_NETWORK':
          errorInfo.message = '网络连接中断，请检查您的网络设置'
          if (error.message && error.message.toLowerCase().includes('cors')) {
            errorInfo.message += ' (可能存在跨域问题)'
          }
          break
        case 'ECONNREFUSED':
          errorInfo.title = '连接被拒绝'
          errorInfo.message = '无法连接到服务器，请确认服务是否正常运行'
          break
        default:
          errorInfo.message = '无法发送请求，请检查您的网络连接'
      }
    } else {
      // 请求在准备阶段就失败了 (例如，配置错误)
      errorInfo.status = 'SETUP_ERROR'
      errorInfo.title = '请求设置错误'
      errorInfo.message = error.message
    }

    // 全局异常通知（静默探测请求跳过弹窗）
    if (error.config?.silent !== true) {
      ElNotification.error({
        title: errorInfo.title,
        message: errorInfo.message,
      })
    }

    // 将处理过的异常信息封装成 ApiError 抛出，供业务代码 catch 使用
    return Promise.reject(
      new ApiError(
        errorInfo.code,
        errorInfo.status,
        errorInfo.message,
        (error.response?.data as RestErrorResponse)?.error?.details,
      ),
    )
  },
)

const request = {
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  get<T = any, D = any>(url: string, config?: AxiosRequestConfig<D>): Promise<T> {
    return instance.get(url, config)
  },

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  post<T = any, D = any>(url: string, data?: D, config?: AxiosRequestConfig<D>): Promise<T> {
    return instance.post(url, data, config)
  },

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  put<T = any, D = any>(url: string, data?: D, config?: AxiosRequestConfig<D>): Promise<T> {
    return instance.put(url, data, config)
  },

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  patch<T = any, D = any>(url: string, data?: D, config?: AxiosRequestConfig<D>): Promise<T> {
    return instance.patch(url, data, config)
  },

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  delete<T = any, D = any>(url: string, config?: AxiosRequestConfig<D>): Promise<T> {
    return instance.delete(url, config)
  },
}

export default request
