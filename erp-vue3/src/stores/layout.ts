import { defineStore } from 'pinia'
import { ref } from 'vue'

const SIDEBAR_HIDDEN_KEY = 'erp-aura-sidebar-hidden'
const NAV_EXPANDED_KEY = 'erp-aura-nav-expanded'
const THEME_KEY = 'erp-atlas-theme'

export type AppThemeMode = 'light' | 'dark'

function readTheme(): AppThemeMode {
  try {
    return localStorage.getItem(THEME_KEY) === 'dark' ? 'dark' : 'light'
  } catch {
    return 'light'
  }
}

function readBoolean(key: string, fallback: boolean): boolean {
  try {
    const raw = localStorage.getItem(key)
    return raw === null ? fallback : raw === 'true'
  } catch {
    return fallback
  }
}

function readStringArray(key: string, fallback: string[]): string[] {
  try {
    const raw = localStorage.getItem(key)
    if (!raw) return fallback
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed.filter((x): x is string => typeof x === 'string') : fallback
  } catch {
    return fallback
  }
}

export const useLayoutStore = defineStore('layout', () => {
  const sidebarHidden = ref<boolean>(readBoolean(SIDEBAR_HIDDEN_KEY, false))
  const expandedKeys = ref<string[]>(readStringArray(NAV_EXPANDED_KEY, ['dispatch']))
  const theme = ref<AppThemeMode>(readTheme())

  if (typeof document !== 'undefined') {
    document.documentElement.dataset.theme = theme.value
  }

  function setTheme(mode: AppThemeMode) {
    theme.value = mode
    if (typeof document !== 'undefined') {
      document.documentElement.dataset.theme = mode
    }
    try {
      localStorage.setItem(THEME_KEY, mode)
    } catch {
      // Ignore storage errors
    }
  }

  function setSidebarHidden(hidden: boolean) {
    sidebarHidden.value = hidden
    try {
      localStorage.setItem(SIDEBAR_HIDDEN_KEY, String(hidden))
    } catch {
      // Ignore storage quota / privacy mode errors
    }
  }

  function toggleSidebar() {
    setSidebarHidden(!sidebarHidden.value)
  }

  function persistExpanded() {
    try {
      localStorage.setItem(NAV_EXPANDED_KEY, JSON.stringify(expandedKeys.value))
    } catch {
      // Ignore storage errors
    }
  }

  function toggleGroup(key: string) {
    if (expandedKeys.value.includes(key)) {
      expandedKeys.value = expandedKeys.value.filter((k) => k !== key)
    } else {
      expandedKeys.value = [...expandedKeys.value, key]
    }
    persistExpanded()
  }

  function ensureGroupExpanded(key: string) {
    if (!expandedKeys.value.includes(key)) {
      expandedKeys.value = [...expandedKeys.value, key]
      persistExpanded()
    }
  }

  return {
    sidebarHidden,
    expandedKeys,
    theme,
    setTheme,
    setSidebarHidden,
    toggleSidebar,
    toggleGroup,
    ensureGroupExpanded,
  }
})
