<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { AnimatePresence, Motion } from 'motion-v'
import { Bell, LogOut, Moon, PanelLeftOpen, Search, Sun } from 'lucide-vue-next'
import { NBadge, NButton, NPopover, useMessage } from 'naive-ui'
import { workflow, type Notice } from '@/api/workflow'
import { formatDateTime } from '@/utils/dateTime'
import { useAuthStore } from '@/stores/auth'
import { useLayoutStore } from '@/stores/layout'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const layoutStore = useLayoutStore()
const message = useMessage()

const pageTitle = computed(() => (route.meta?.title as string) || '首页总览')
const pageGroup = computed(() => (route.meta?.group as string) || '')
const pageSubtitle = computed(() => (route.meta?.subtitle as string) || '')
const userInitial = computed(() => authStore.displayName.slice(0, 1).toUpperCase())

async function handleLogout() {
  await authStore.logout()
  message.success('已安全退出登录')
  await router.replace('/login')
}

const notices = ref<Notice[]>([])
const noticeTotal = ref(0)
const noticeBusy = ref(false)
const noticeVisible = ref(false)
const noticeRoutes: Record<string, string> = {
  '/mytask': '/mytask',
  '/audit': '/audit',
  '/auditcenter': '/audit',
  '/mysubmit': '/mysubmit',
}

async function runNotice(action: () => Promise<void>, showError = true) {
  if (noticeBusy.value) return
  noticeBusy.value = true
  try {
    await action()
  } catch (error) {
    if (showError) message.error(error instanceof Error ? error.message.split(/\r?\n/)[0] || '通知操作失败' : '通知操作失败')
  } finally {
    noticeBusy.value = false
  }
}
function loadNotices(showError = true) {
  return runNotice(async () => {
    const { total, items } = await workflow.unread()
    notices.value = items
    noticeTotal.value = total
  }, showError)
}
onMounted(() => loadNotices(false))

async function openNotice(item: Notice) {
  await runNotice(async () => {
    await workflow.readNotices([String(item.noticeId)])
    notices.value = notices.value.filter((notice) => notice.noticeId !== item.noticeId)
    noticeTotal.value = Math.max(0, noticeTotal.value - 1)
    const parsed = router.resolve(item.linkPath || '')
    const path = noticeRoutes[parsed.path.replace(/^\/requirements\//, '/')]
    if (path) {
      noticeVisible.value = false
      await router.push({ path, query: parsed.query })
    }
  })
}
async function readAllNotices() {
  await runNotice(async () => {
    await workflow.readAllNotices()
    notices.value = []
    noticeTotal.value = 0
  })
}

function goToManage() {
  if (route.path !== '/manage') {
    router.push('/manage')
  } else {
    message.info('当前已在需求管理台账页面')
  }
}
</script>

<template>
  <header
    class="relative z-20 flex h-[56px] shrink-0 items-center justify-between gap-4 border-b border-[var(--border-hairline)] px-5 backdrop-blur-md"
    style="background: var(--header-bg)"
  >
    <div class="flex min-w-0 items-center gap-3">
      <!-- Restore sidebar button when completely hidden -->
      <AnimatePresence>
        <Motion
          v-if="layoutStore.sidebarHidden"
          :initial="{ opacity: 0, x: -8, scale: 0.96 }"
          :animate="{ opacity: 1, x: 0, scale: 1 }"
          :exit="{ opacity: 0, x: -8, scale: 0.96 }"
          :transition="{ duration: 0.16, ease: [0.22, 1, 0.36, 1] }"
        >
          <n-button
            size="small"
            secondary
            type="primary"
            aria-label="显示左侧导航栏"
            @click="layoutStore.setSidebarHidden(false)"
          >
            <template #icon>
              <PanelLeftOpen :size="15" />
            </template>
            展开导航
          </n-button>
        </Motion>
      </AnimatePresence>

      <!-- Breadcrumb & subtitle -->
      <div class="flex min-w-0 items-center gap-2 text-[13px]">
        <span class="hidden text-[var(--text-muted)] sm:inline">生产规范星图</span>
        <template v-if="pageGroup">
          <span class="hidden text-[var(--text-muted)]/60 sm:inline">/</span>
          <span class="hidden text-[var(--text-secondary)] sm:inline">{{ pageGroup }}</span>
        </template>
        <span class="hidden text-[var(--text-muted)]/60 sm:inline">/</span>
        <Transition name="header-title-rise" mode="out-in">
          <div :key="route.path" class="flex min-w-0 items-center gap-2">
            <h1 class="truncate text-[14.5px] font-semibold tracking-tight text-[var(--text-primary)]">
              {{ pageTitle }}
            </h1>
            <span
              v-if="pageSubtitle"
              class="hidden border-l border-[var(--border-hairline)] pl-2.5 text-[12px] text-[var(--text-muted)] lg:inline"
            >
              {{ pageSubtitle }}
            </span>
          </div>
        </Transition>
      </div>
    </div>

    <!-- Right utility pills -->
    <div class="flex shrink-0 items-center gap-2.5">
      <n-button size="small" quaternary @click="goToManage">
        <template #icon>
          <Search :size="14" />
        </template>
        <span class="hidden md:inline">检索需求表</span>
      </n-button>

      <!-- Theme Switcher: 冰晶白银 / 深空夜耀 -->
      <div
        class="inline-flex items-center gap-0.5 rounded-full border border-[var(--border-hairline)] bg-[var(--card-bg)]/80 p-0.5 shadow-[0_2px_8px_-3px_rgba(15,23,42,0.12)] backdrop-blur-sm"
        role="group"
        aria-label="切换主题"
      >
        <button
          type="button"
          class="aura-btn inline-flex cursor-pointer items-center gap-1 rounded-full px-2.5 py-1 text-[11.5px] font-medium transition-colors"
          :class="
            layoutStore.theme === 'light'
              ? 'bg-[var(--brand-primary)] text-white shadow-xs'
              : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
          "
          @click="layoutStore.setTheme('light')"
        >
          <Sun :size="12" />
          <span>冰晶白银</span>
        </button>
        <button
          type="button"
          class="aura-btn inline-flex cursor-pointer items-center gap-1 rounded-full px-2.5 py-1 text-[11.5px] font-medium transition-colors"
          :class="
            layoutStore.theme === 'dark'
              ? 'bg-[var(--brand-primary)] text-white shadow-xs'
              : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
          "
          @click="layoutStore.setTheme('dark')"
        >
          <Moon :size="12" />
          <span>深空夜耀</span>
        </button>
      </div>

      <n-popover v-model:show="noticeVisible" trigger="click" placement="bottom-end"
        @update:show="show => { if (show) void loadNotices() }">
        <template #trigger>
          <n-badge :value="noticeTotal" :show="noticeTotal > 0" :max="9" :offset="[-4, 4]">
            <n-button size="small" circle quaternary aria-label="查看提醒">
              <template #icon><Bell :size="15" /></template>
            </n-button>
          </n-badge>
        </template>
        <div class="max-h-80 w-80 overflow-auto">
          <div class="mb-2 flex items-center justify-between border-b border-[var(--border-hairline)] pb-2 text-[13px] font-semibold text-[var(--text-primary)]">
            <span>站内通知</span>
            <n-button v-if="noticeTotal > 0" size="tiny" text type="primary" :disabled="noticeBusy" @click="readAllNotices">全部已读</n-button>
          </div>
          <div v-if="notices.length" class="space-y-1">
            <button v-for="notice in notices" :key="notice.noticeId" type="button"
              class="block w-full rounded-[8px] px-2.5 py-2 text-left transition-colors hover:bg-[var(--card-subtle-bg)]"
              :disabled="noticeBusy" @click="openNotice(notice)">
              <span class="block text-[13px] font-medium text-[var(--text-primary)]">{{ notice.title }}</span>
              <span class="mt-0.5 block text-[12px] leading-snug text-[var(--text-secondary)]">{{ notice.content }}</span>
              <span class="mt-1 block text-[11px] tabular-nums text-[var(--text-muted)]">{{ formatDateTime(notice.createTime) }}</span>
            </button>
          </div>
          <p v-else class="py-6 text-center text-[12.5px] text-[var(--text-muted)]">{{ noticeBusy ? '加载中…' : '暂无未读通知' }}</p>
        </div>
      </n-popover>

      <div
        class="flex items-center gap-2 rounded-full border border-[var(--border-hairline)] bg-[var(--card-bg)]/85 py-1 pr-2.5 pl-1.5 shadow-[0_2px_8px_-3px_rgba(15,23,42,0.12)]"
      >
        <div
          class="flex h-6 w-6 items-center justify-center rounded-full bg-gradient-to-br from-[var(--brand-primary)] to-[var(--brand-primary-active)] text-[11px] font-semibold text-white"
        >
          {{ userInitial }}
        </div>
        <span class="hidden text-[12.5px] font-medium text-[var(--text-primary)] sm:inline">
          {{ authStore.displayName }}
        </span>
      </div>

      <n-button
        size="small"
        circle
        quaternary
        title="退出登录"
        aria-label="退出登录"
        @click="handleLogout"
      >
        <template #icon>
          <LogOut :size="15" />
        </template>
      </n-button>
    </div>
  </header>
</template>

<style scoped>
.header-title-rise-leave-active {
  transition: opacity 80ms ease-out;
  will-change: opacity;
}

.header-title-rise-leave-to {
  opacity: 0;
}

.header-title-rise-enter-active {
  transition:
    opacity 180ms cubic-bezier(0.22, 1, 0.36, 1),
    transform 180ms cubic-bezier(0.22, 1, 0.36, 1);
  will-change: opacity, transform;
}

.header-title-rise-enter-from {
  opacity: 0;
  transform: translateY(6px);
}

@media (prefers-reduced-motion: reduce) {
  .header-title-rise-leave-active,
  .header-title-rise-enter-active {
    transition: none !important;
    will-change: auto;
  }

  .header-title-rise-enter-from {
    transform: none;
  }
}
</style>
