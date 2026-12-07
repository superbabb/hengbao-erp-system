import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  getInfoApi,
  getRoutersApi,
  loginApi,
  logoutApi,
  type BackendRouterVo,
  type LoginPayload,
  type UserProfile,
} from '@/api/auth'
import { getToken, removeToken, setToken } from '@/utils/request'

const LAST_USERNAME_KEY = 'erp-atlas-last-username'
const REMEMBER_CREDENTIAL_KEY = 'erp-atlas-remember-credential'

export interface RememberedCredential {
  username: string
  password: string
}

/* 凭据在 localStorage 以 Base64 存放，用于登录页「记住密码」自动填充 */
function encodeCredential(value: string): string {
  return btoa(encodeURIComponent(value))
}

function decodeCredential(value: string): string {
  try {
    return decodeURIComponent(atob(value))
  } catch {
    return ''
  }
}

/** Allowed route paths in the streamlined Vue 3 frontend */
const ALLOWED_COMPONENT_PREFIXES = [
  'fileversion/',
  'system/user/',
  'system/role/',
  'system/project/',
]

function filterAllowedRouters(list: BackendRouterVo[]): BackendRouterVo[] {
  const result: BackendRouterVo[] = []
  for (const item of list) {
    const filteredChildren = item.children?.length ? filterAllowedRouters(item.children) : []
    const comp = item.component || ''
    const isDirectAllowed = ALLOWED_COMPONENT_PREFIXES.some((prefix) => comp.startsWith(prefix))
    if (isDirectAllowed || filteredChildren.length > 0) {
      result.push({
        ...item,
        children: filteredChildren.length > 0 ? filteredChildren : undefined,
      })
    }
  }
  return result
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(getToken())
  const user = ref<UserProfile | null>(null)
  const roles = ref<string[]>([])
  const permissions = ref<string[]>([])
  const backendRouters = ref<BackendRouterVo[]>([])
  const sessionLoaded = ref<boolean>(false)

  const isAuthenticated = computed(() => Boolean(token.value))
  const displayName = computed(
    () => user.value?.nickName || user.value?.userName || 'pigzhu',
  )

  function getLastUsername(): string {
    return localStorage.getItem(LAST_USERNAME_KEY) || ''
  }

  function saveLastUsername(username: string): void {
    const trimmed = username.trim()
    if (trimmed) {
      localStorage.setItem(LAST_USERNAME_KEY, trimmed)
    }
  }

  function getRememberedCredential(): RememberedCredential | null {
    const raw = localStorage.getItem(REMEMBER_CREDENTIAL_KEY)
    if (!raw) return null
    try {
      const parsed = JSON.parse(raw) as { u?: string; p?: string }
      const username = decodeCredential(parsed.u || '')
      const password = decodeCredential(parsed.p || '')
      return username ? { username, password } : null
    } catch {
      return null
    }
  }

  function saveRememberedCredential(username: string, password: string): void {
    const trimmed = username.trim()
    if (!trimmed || !password) return
    localStorage.setItem(
      REMEMBER_CREDENTIAL_KEY,
      JSON.stringify({ u: encodeCredential(trimmed), p: encodeCredential(password) }),
    )
  }

  function clearRememberedCredential(): void {
    localStorage.removeItem(REMEMBER_CREDENTIAL_KEY)
  }

  async function login(payload: LoginPayload): Promise<void> {
    const res = await loginApi({
      username: payload.username.trim(),
      password: payload.password,
    })
    if (!res.token) {
      throw new Error(res.msg || '登录未返回有效凭证，请重试')
    }
    token.value = res.token
    setToken(res.token)
    saveLastUsername(payload.username)
  }

  async function initSession(): Promise<void> {
    if (!token.value) {
      throw new Error('未检测到有效登录凭证')
    }
    const [infoRes, routersRes] = await Promise.all([getInfoApi(), getRoutersApi()])
    user.value = infoRes.user || null
    roles.value = Array.isArray(infoRes.roles) ? infoRes.roles : []
    permissions.value = Array.isArray(infoRes.permissions) ? infoRes.permissions : []
    backendRouters.value = filterAllowedRouters(
      Array.isArray(routersRes.data) ? routersRes.data : [],
    )
    sessionLoaded.value = true
  }

  function clearSession(): void {
    token.value = ''
    user.value = null
    roles.value = []
    permissions.value = []
    backendRouters.value = []
    sessionLoaded.value = false
    removeToken()
  }

  async function logout(): Promise<void> {
    try {
      if (token.value) {
        await logoutApi()
      }
    } catch {
      // Ignore network/401 errors during logout cleanup
    } finally {
      clearSession()
    }
  }

  function hasPermission(perm: string): boolean {
    if (permissions.value.includes('*:*:*')) return true
    return permissions.value.includes(perm)
  }

  return {
    token,
    user,
    roles,
    permissions,
    backendRouters,
    sessionLoaded,
    isAuthenticated,
    displayName,
    getLastUsername,
    getRememberedCredential,
    saveRememberedCredential,
    clearRememberedCredential,
    login,
    initSession,
    clearSession,
    logout,
    hasPermission,
  }
})
