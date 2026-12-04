<script setup lang="ts">
import { computed, watch, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { AnimatePresence, Motion } from 'motion-v'
import {
  ChevronDown,
  FileSpreadsheet,
  FolderKanban,
  LayoutDashboard,
  ListTodo,
  Send,
  Settings,
  ShieldCheck,
} from 'lucide-vue-next'
import sidebarBgUrl from '@/assets/sidebar-abstract-tech.jpg'
import companyLogoUrl from '@/assets/logo.png'
import { useLayoutStore } from '@/stores/layout'
import { useAuthStore } from '@/stores/auth'
import { canOpenRoute } from '@/router/access'

interface NavChild {
  key: string
  label: string
  to: string
}

interface NavItem {
  key: string
  label: string
  icon: Component
  to?: string
  children?: NavChild[]
}

const NAV_ITEMS: NavItem[] = [
  {
    key: 'dashboard',
    label: '首页总览',
    icon: LayoutDashboard,
    to: '/dashboard',
  },
  {
    key: 'manage',
    label: '需求管理',
    icon: FileSpreadsheet,
    to: '/requirements/manage',
  },
  {
    key: 'mysubmit',
    label: '我的提交',
    icon: FileSpreadsheet,
    to: '/requirements/mysubmit',
  },
  {
    key: 'mytask',
    label: '我的任务',
    icon: ListTodo,
    to: '/requirements/mytask',
  },
  {
    key: 'dispatch',
    label: '派发管理',
    icon: Send,
    children: [
      { key: 'dispatch-send', label: '需求派发', to: '/requirements/dispatch' },
      { key: 'dispatch-overview', label: '所有派发', to: '/requirements/dispatch-overview' },
    ],
  },
  {
    key: 'audit',
    label: '审批中心',
    icon: ShieldCheck,
    to: '/requirements/audit',
  },
  {
    key: 'project',
    label: '项目管理',
    icon: FolderKanban,
    to: '/project',
  },
  {
    key: 'system',
    label: '系统管理',
    icon: Settings,
    children: [
      { key: 'system-user', label: '用户管理', to: '/system/user' },
      { key: 'system-role', label: '角色管理', to: '/system/role' },
    ],
  },
  {
    key: 'file-log',
    label: '文件业务日志',
    icon: ListTodo,
    to: '/requirements/log',
  },
]

const route = useRoute()
const router = useRouter()
const layoutStore = useLayoutStore()
const authStore = useAuthStore()
function allowed(path?: string) {
  return !path || canOpenRoute(router.resolve(path).meta, authStore)
}
const navItems = computed(() => NAV_ITEMS.flatMap((item) => {
  if (item.children) {
    const children = item.children.filter((child) => allowed(child.to))
    return children.length ? [{ ...item, children }] : []
  }
  return allowed(item.to) ? [item] : []
}))

const isPathActive = (to?: string) => Boolean(to && route.path === to)

const isGroupActive = (item: NavItem) =>
  Boolean(item.children?.some((child) => route.path === child.to))

const isExpanded = (key: string) => layoutStore.expandedKeys.includes(key)

watch(
  () => route.path,
  () => {
    for (const item of NAV_ITEMS) {
      if (item.children?.some((child) => child.to === route.path)) {
        layoutStore.ensureGroupExpanded(item.key)
      }
    }
  },
  { immediate: true },
)

function handleParentClick(item: NavItem) {
  if (item.children?.length) {
    layoutStore.toggleGroup(item.key)
    return
  }
  if (item.to && route.path !== item.to) {
    router.push(item.to)
  }
}

function handleChildClick(to: string) {
  if (route.path !== to) {
    router.push(to)
  }
}
</script>

<template>
  <aside
    class="app-sidebar relative flex h-full w-[var(--sidebar-width)] shrink-0 flex-col select-none overflow-hidden"
    aria-label="主导航栏"
  >
    <!-- 2K Violet Abstract Tech full-bleed backdrop -->
    <img
      :src="sidebarBgUrl"
      alt=""
      aria-hidden="true"
      draggable="false"
      class="pointer-events-none absolute inset-0 h-full w-full object-cover object-bottom"
    />
    <!-- Gentle readability veil keeping rich violet hue intact -->
    <div
      class="pointer-events-none absolute inset-0"
      style="background: var(--sidebar-overlay)"
    />

    <!-- Section 1: Brand header -->
    <div class="relative z-10 flex items-center gap-3 px-5 pt-6 pb-5">
      <div class="sidebar-logo-badge flex h-[38px] w-[38px] shrink-0 items-center justify-center rounded-[10px]">
        <img
          :src="companyLogoUrl"
          alt="恒宝 Logo"
          draggable="false"
          class="sidebar-brand-logo h-[22px] w-[24px] object-contain"
        />
      </div>
      <div class="min-w-0">
        <div class="truncate text-[15.5px] font-semibold tracking-tight text-white">
          生产规范星图
        </div>
        <div class="truncate text-[11px] font-mono tracking-wider text-[var(--sidebar-text-muted)]">
          HENGBAO SPEC ATLAS
        </div>
      </div>
    </div>

    <!-- Divider 1: separates title & navigation tabs -->
    <div class="sidebar-divider relative z-10 mx-4 h-px shrink-0" />

    <!-- Section 2: Scrollable navigation tabs -->
    <nav class="sidebar-scroll relative z-10 flex-1 space-y-1.5 overflow-y-auto px-3.5 py-4">
      <div v-for="item in navItems" :key="item.key">
        <button
          type="button"
          class="sidebar-item group flex w-full items-center gap-3 rounded-[11px] px-3.5 py-[10px] text-left text-[14.5px] transition-all duration-150"
          :class="[
            isPathActive(item.to)
              ? 'sidebar-item--active font-semibold'
              : isGroupActive(item)
                ? 'sidebar-item--parent-active font-medium'
                : 'sidebar-item--idle font-normal',
          ]"
          :aria-expanded="item.children ? isExpanded(item.key) : undefined"
          @click="handleParentClick(item)"
        >
          <component
            :is="item.icon"
            :size="17"
            :stroke-width="isPathActive(item.to) ? 2.1 : 1.8"
            class="shrink-0 transition-colors duration-150"
            :class="[
              isPathActive(item.to)
                ? 'text-[var(--sidebar-active-icon)]'
                : isGroupActive(item)
                  ? 'text-[#EDE9FE]'
                  : 'text-[#DDD6FE]/80 group-hover:text-white',
            ]"
          />
          <span class="min-w-0 flex-1 truncate">{{ item.label }}</span>
          <ChevronDown
            v-if="item.children?.length"
            :size="15"
            class="shrink-0 text-[#DDD6FE]/75 transition-transform duration-200"
            :class="isExpanded(item.key) ? 'rotate-180 text-white' : 'rotate-0'"
          />
        </button>

        <!-- Collapsible 2-level submenu -->
        <AnimatePresence :initial="false">
          <Motion
            v-if="item.children?.length && isExpanded(item.key)"
            key="submenu"
            :initial="{ opacity: 0, height: 0 }"
            :animate="{ opacity: 1, height: 'auto' }"
            :exit="{ opacity: 0, height: 0 }"
            :transition="{ duration: 0.2, ease: [0.22, 1, 0.36, 1] }"
            class="overflow-hidden"
          >
            <div
              class="mt-1.5 mb-2 ml-[20px] space-y-1 border-l border-[var(--sidebar-child-guide)] pl-3"
            >
              <button
                v-for="child in item.children"
                :key="child.key"
                type="button"
                class="sidebar-child flex w-full items-center gap-2.5 rounded-[9px] px-3 py-[8px] text-left text-[13.5px] transition-all duration-150"
                :class="[
                  isPathActive(child.to)
                    ? 'sidebar-item--active font-semibold'
                    : 'sidebar-item--idle font-normal',
                ]"
                @click="handleChildClick(child.to)"
              >
                <span
                  class="h-1.5 w-1.5 shrink-0 rounded-full transition-colors duration-150"
                  :class="
                    isPathActive(child.to)
                      ? 'bg-[var(--sidebar-active-icon)]'
                      : 'bg-[#DDD6FE]/55'
                  "
                />
                <span class="truncate">{{ child.label }}</span>
              </button>
            </div>
          </Motion>
        </AnimatePresence>
      </div>
    </nav>

    <!-- Divider 2: separates navigation tabs & version info -->
    <div class="sidebar-divider relative z-10 mx-4 h-px shrink-0" />

    <!-- Section 3: Version info -->
    <div class="relative z-10 shrink-0 px-5 py-3.5">
      <div class="flex items-center justify-between text-[12px]">
        <span class="tracking-wide text-[var(--sidebar-text-muted)]">Aura Light</span>
        <span class="font-mono tracking-tight text-[#F3EEFF]/80">v.20261202</span>
      </div>
    </div>
  </aside>
</template>

<style scoped>
.app-sidebar {
  background-color: var(--sidebar-bg);
  border-right: 1px solid var(--sidebar-border-right);
  box-shadow: 4px 0 22px -10px rgba(32, 18, 66, 0.28);
}

.sidebar-logo-badge {
  background: linear-gradient(145deg, rgba(255, 255, 255, 0.96) 0%, rgba(244, 240, 255, 0.88) 100%);
  border: 1px solid rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(12px) saturate(145%);
  -webkit-backdrop-filter: blur(12px) saturate(145%);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.98),
    0 8px 18px -6px rgba(18, 8, 46, 0.42);
}

.sidebar-brand-logo {
  filter: hue-rotate(54deg) saturate(1.18) brightness(0.95);
}

.sidebar-divider {
  background: var(--sidebar-divider);
}

.sidebar-item,
.sidebar-child {
  position: relative;
  isolation: isolate;
  border: 1px solid transparent;
  outline: none;
}

.sidebar-item::before,
.sidebar-child::before {
  content: '';
  position: absolute;
  inset: -1px;
  z-index: -1;
  border-radius: inherit;
  border: 1px solid var(--sidebar-active-border);
  background: var(--sidebar-active-bg);
  box-shadow: var(--sidebar-active-shadow);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  opacity: 0;
  transform: scale(0.97);
  transition:
    opacity 220ms cubic-bezier(0.22, 1, 0.36, 1),
    transform 220ms cubic-bezier(0.22, 1, 0.36, 1);
  pointer-events: none;
}

.sidebar-item--idle {
  color: var(--sidebar-text);
  background: transparent;
}

.sidebar-item--idle:hover {
  color: var(--sidebar-text-hover);
  background: var(--sidebar-hover-bg);
  border-color: var(--sidebar-hover-border);
}

.sidebar-item--parent-active {
  color: #f3eeff;
  background: var(--sidebar-parent-active-bg);
  border-color: rgba(226, 214, 255, 0.12);
}

.sidebar-item--active {
  color: var(--sidebar-active-text);
  background: transparent;
  border-color: transparent;
}

.sidebar-item--active::before {
  opacity: 1;
  transform: scale(1);
}

@media (prefers-reduced-motion: reduce) {
  .sidebar-item::before,
  .sidebar-child::before {
    transition: none !important;
    transform: none;
  }
}
</style>
