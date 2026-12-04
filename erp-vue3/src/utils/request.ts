import axios, { type AxiosRequestConfig } from 'axios'

export interface ApiResponse<T = unknown> {
  code: number
  msg?: string
  data?: T
  token?: string
  [key: string]: unknown
}

export interface RequestConfig extends AxiosRequestConfig {
  headers?: Record<string, string | boolean | undefined> & {
    isToken?: boolean
  }
}

const TOKEN_KEY = 'erp-aura-token'

export function getToken(): string {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setToken(token: string): void {
  localStorage.setItem(TOKEN_KEY, token)
}

export function removeToken(): void {
  localStorage.removeItem(TOKEN_KEY)
}

type UnauthorizedHandler = () => void
let unauthorizedHandler: UnauthorizedHandler | null = null
let isHandlingUnauthorized = false

export function registerUnauthorizedHandler(handler: UnauthorizedHandler): void {
  unauthorizedHandler = handler
}

function triggerUnauthorized(): void {
  if (isHandlingUnauthorized) return
  isHandlingUnauthorized = true
  try {
    unauthorizedHandler?.()
  } finally {
    setTimeout(() => {
      isHandlingUnauthorized = false
    }, 600)
  }
}

const service = axios.create({
  baseURL: import.meta.env.VITE_APP_BASE_API || '/dev-api',
  timeout: 20000,
  headers: {
    'Content-Type': 'application/json;charset=utf-8',
  },
})

service.interceptors.request.use((config) => {
  const isToken = config.headers?.isToken !== false
  const token = getToken()
  if (token && isToken) {
    config.headers.Authorization = `Bearer ${token}`
  }
  if (config.headers && 'isToken' in config.headers) {
    delete config.headers.isToken
  }
  return config
})

service.interceptors.response.use(
  async (response) => {
    const isBlob = response.data instanceof Blob
    if (isBlob && !response.data.type.includes('json')) return response
    const res = (isBlob ? JSON.parse(await response.data.text()) : response.data) as ApiResponse
    const code = res?.code ?? 200
    if (code === 401) {
      triggerUnauthorized()
      return Promise.reject(new Error(res?.msg || '登录状态已过期，请重新登录'))
    }
    if (code !== 200) {
      return Promise.reject(new Error(res?.msg || '请求处理失败'))
    }
    if (isBlob) return Promise.reject(new Error(res?.msg || '未收到下载文件'))
    return response.data
  },
  (error) => {
    const status = error?.response?.status
    if (status === 401) {
      triggerUnauthorized()
      return Promise.reject(new Error('登录状态已过期，请重新登录'))
    }
    const msg =
      error?.response?.data?.msg ||
      (error?.code === 'ECONNABORTED' ? '请求超时，请检查网络连接' : '网络连接异常，请重试')
    return Promise.reject(new Error(msg))
  },
)

export default service
