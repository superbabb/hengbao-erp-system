<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  AlertCircle,
  ArrowUpRight,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  FileCheck2,
  FileWarning,
  FileX2,
  FolderCheck,
  Inbox,
  ListTodo,
  RefreshCw,
  Send,
  ShieldCheck,
} from 'lucide-vue-next'
import { NButton, NSkeleton, NTag } from 'naive-ui'
import { getHomeSummaryApi, type HomeSummaryData } from '@/api/home'
import { useAuthStore } from '@/stores/auth'
import { useLayoutStore } from '@/stores/layout'

interface DashboardEntryCard {
  key: string
  groupLabel: string
  name: string
  count: number
  desc: string
  icon: Component
  tone: 'violet' | 'amber' | 'emerald' | 'sky' | 'rose'
  path: string | null
  query?: Record<string, string>
  navigable: boolean
}

const ROLE_NAME_MAP: Record<string, string> = {
  admin: '超级管理员',
  ghost: '普通用户',
  bussiness: '商务用户',
  tech: '技术用户',
  develop: '开发用户',
  audit: '审核用户',
  system: '系统组',
  industrial: '工业化组',
  data: '数据组',
  system_leader: '系统组派发',
  industrial_leader: '工业化组派发',
}

const IDENTITY_LABEL_MAP: Record<string, string> = {
  devSystem: '系统组开发',
  devIndustrial: '工业化组开发',
  dispatchSystem: '系统组派发',
  dispatchIndustrial: '工业化组派发',
  data: '数据组',
}

const router = useRouter()
const authStore = useAuthStore()
const layoutStore = useLayoutStore()

const loading = ref<boolean>(true)
const errorMsg = ref<string>('')
const summary = ref<HomeSummaryData | null>(null)

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 12) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

const userInitial = computed(() => authStore.displayName.slice(0, 1).toUpperCase())

const roleDisplayText = computed(() => {
  if (!authStore.roles.length) return '已登录用户'
  return authStore.roles.map((r) => ROLE_NAME_MAP[r] || r).join(' · ')
})

const themeDisplayText = computed(() =>
  layoutStore.theme === 'dark' ? '深空夜耀' : '冰晶白银',
)

function toSafeCount(val: unknown): number {
  const n = Number(val)
  return Number.isFinite(n) && n >= 0 ? n : 0
}

function isRouteRegistered(path: string | null): boolean {
  if (!path) return false
  const resolved = router.resolve(path)
  return resolved.matched.length > 0 && resolved.path === path
}

const entries = computed<DashboardEntryCard[]>(() => {
  const data = summary.value
  if (!data) return []

  const ids = Array.isArray(data.identities) ? data.identities : []
  const countsMap = data.counts || {}
  const identityCards: DashboardEntryCard[] = []

  const pushCard = (card: Omit<DashboardEntryCard, 'navigable'>) => {
    identityCards.push({
      ...card,
      navigable: isRouteRegistered(card.path),
    })
  }

  for (const id of ids) {
    const group = countsMap[id] || {}
    const groupLabel = IDENTITY_LABEL_MAP[id] || id

    if (id === 'devSystem' || id === 'devIndustrial') {
      pushCard({
        key: `${id}:todo`,
        groupLabel,
        name: '待完成',
        count: toSafeCount(group.todo),
        desc: '派给我、尚未提交的工序',
        icon: ListTodo,
        tone: 'violet',
        path: '/requirements/mytask',
        query: { tab: '0' },
      })
      pushCard({
        key: `${id}:toVerify`,
        groupLabel,
        name: '待验收',
        count: toSafeCount(group.toVerify),
        desc: '已提交并等待验收确认',
        icon: Clock,
        tone: 'amber',
        path: '/requirements/mytask',
        query: { tab: '1' },
      })
    } else if (id === 'dispatchSystem' || id === 'dispatchIndustrial') {
      pushCard({
        key: `${id}:toAssign`,
        groupLabel,
        name: '待分派',
        count: toSafeCount(group.toAssign),
        desc: '已派至本组、待分派到人',
        icon: Send,
        tone: 'violet',
        path: '/requirements/mytask',
        query: { tab: 'pendingAssign' },
      })
      pushCard({
        key: `${id}:toVerify`,
        groupLabel,
        name: '待我验收',
        count: toSafeCount(group.toVerify),
        desc: '组内已提交、待我验收',
        icon: ClipboardCheck,
        tone: 'amber',
        path: '/requirements/mytask',
        query: { tab: 'verify' },
      })
    } else if (id === 'data') {
      pushCard({
        key: 'data:toReceive',
        groupLabel,
        name: '待完成',
        count: toSafeCount(group.toReceive),
        desc: '派到数据组、尚未完成的工序',
        icon: Inbox,
        tone: 'sky',
        path: '/requirements/mytask',
        query: { tab: 'dataTodo' },
      })
      pushCard({
        key: 'data:received',
        groupLabel,
        name: '已完成',
        count: toSafeCount(group.received),
        desc: '数据组已完成的工序记录',
        icon: FolderCheck,
        tone: 'emerald',
        path: '/requirements/mytask',
        query: { tab: 'dataDone' },
      })
    }
  }

  if (identityCards.length > 0) {
    return identityCards
  }

  /* Fallback by role when identities array is empty */
  if (data.role === 'submitter') {
    const sub = data.submitter || {}
    return [
      {
        key: 'submitter:auditing',
        groupLabel: '我的提交',
        name: '审核中',
        count: toSafeCount(sub.auditing),
        desc: '正在审核流转中的需求',
        icon: Clock,
        tone: 'sky',
        path: '/requirements/mysubmit',
        query: { status: 'auditing' },
        navigable: isRouteRegistered('/requirements/mysubmit'),
      },
      {
        key: 'submitter:rejected',
        groupLabel: '我的提交',
        name: '已驳回',
        count: toSafeCount(sub.rejected),
        desc: '需修改后重新提交',
        icon: FileWarning,
        tone: 'rose',
        path: '/requirements/mysubmit',
        query: { status: '20' },
        navigable: isRouteRegistered('/requirements/mysubmit'),
      },
      {
        key: 'submitter:archived',
        groupLabel: '我的提交',
        name: '已归档',
        count: toSafeCount(sub.archived),
        desc: '审核通过 / 已归档 / 开发中',
        icon: FileCheck2,
        tone: 'emerald',
        path: '/requirements/mysubmit',
        query: { status: 'archived' },
        navigable: isRouteRegistered('/requirements/mysubmit'),
      },
    ]
  }

  if (data.role === 'auditor') {
    const aud = data.auditor || {}
    return [
      {
        key: 'auditor:pending',
        groupLabel: '审批中心',
        name: '待审核',
        count: toSafeCount(aud.pending),
        desc: '等待审核处理的需求申请',
        icon: ShieldCheck,
        tone: 'violet',
        path: '/requirements/audit',
        query: { tab: 'pending' },
        navigable: isRouteRegistered('/requirements/audit'),
      },
      {
        key: 'auditor:toAssign',
        groupLabel: '审批中心',
        name: '待派发',
        count: toSafeCount(aud.toAssign),
        desc: '已归档，待派发至研发组',
        icon: Send,
        tone: 'amber',
        path: '/requirements/audit',
        query: { tab: 'toAssign' },
        navigable: isRouteRegistered('/requirements/audit'),
      },
      {
        key: 'auditor:toInvalid',
        groupLabel: '审批中心',
        name: '作废审核',
        count: toSafeCount(aud.toInvalid),
        desc: '待处理的作废申请',
        icon: FileX2,
        tone: 'rose',
        path: '/requirements/audit',
        query: { tab: 'invalid' },
        navigable: isRouteRegistered('/requirements/audit'),
      },
    ]
  }

  return []
})

const totalActiveCount = computed(() =>
  entries.value.reduce((acc, item) => acc + item.count, 0),
)

const toneClassMap: Record<DashboardEntryCard['tone'], string> = {
  violet: 'bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]',
  amber: 'bg-[var(--status-warning-bg)] text-[var(--status-warning-text)]',
  emerald: 'bg-[var(--status-success-bg)] text-[var(--status-success-text)]',
  sky: 'bg-sky-500/12 text-sky-600 dark:text-sky-400',
  rose: 'bg-[var(--status-danger-bg)] text-[var(--status-danger-text)]',
}

async function fetchSummary() {
  loading.value = true
  errorMsg.value = ''
  try {
    const res = await getHomeSummaryApi()
    summary.value = res.data || { role: 'none' }
  } catch (err) {
    summary.value = null
    errorMsg.value = err instanceof Error ? err.message : '加载首页统计失败，请重试'
  } finally {
    loading.value = false
  }
}

function handleCardClick(item: DashboardEntryCard) {
  if (!item.navigable || !item.path) return
  void router.push({ path: item.path, query: item.query })
}

onMounted(() => {
  void fetchSummary()
})
</script>

<template>
  <div class="space-y-5">
    <!-- Top Welcome Banner -->
    <section
      class="aura-card flex flex-col justify-between gap-4 px-6 py-5 sm:flex-row sm:items-center"
    >
      <div class="flex items-center gap-4">
        <div
          class="flex h-12 w-12 shrink-0 items-center justify-center rounded-2xl bg-gradient-to-br from-[#6D28D9] to-[#8B5CF6] text-[18px] font-semibold text-white shadow-[0_8px_18px_-6px_rgba(109,40,217,0.45)]"
        >
          {{ userInitial }}
        </div>
        <div class="space-y-1">
          <div class="flex flex-wrap items-center gap-2">
            <h2 class="text-[18px] font-semibold tracking-tight text-[var(--text-primary)]">
              {{ greeting }}，{{ authStore.displayName }}
            </h2>
            <n-tag size="small" :bordered="false" type="primary">
              {{ roleDisplayText }}
            </n-tag>
          </div>
          <p class="text-[13px] text-[var(--text-secondary)]">
            <template v-if="loading">正在同步您的待办与快捷入口...</template>
            <template v-else-if="errorMsg">统计数据暂未同步，可点击右侧重试。</template>
            <template v-else-if="entries.length > 0">
              当前身份下共汇总 {{ totalActiveCount }} 项记录，可直接从下方快捷入口进入处理。
            </template>
            <template v-else>欢迎回到生产规范星图，可通过左侧导航进入各业务模块。</template>
          </p>
        </div>
      </div>

      <div class="flex shrink-0 items-center gap-2.5">
        <n-button secondary size="small" :loading="loading" @click="fetchSummary">
          <template #icon>
            <RefreshCw :size="14" />
          </template>
          刷新统计
        </n-button>
        <n-button type="primary" size="small" @click="router.push('/requirements/manage')">
          进入需求管理
        </n-button>
      </div>
    </section>

    <!-- Main Identity Todo & Quick Entries Section -->
    <section class="space-y-3">
      <div class="flex items-center justify-between">
        <h3 class="text-[14px] font-semibold text-[var(--text-primary)]">待办与快捷入口</h3>
        <span class="text-[12px] text-[var(--text-muted)]">数据来源：/system/file/home/summary</span>
      </div>

      <!-- State 1: Loading Skeleton -->
      <div v-if="loading" class="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3">
        <div v-for="n in 3" :key="n" class="aura-card space-y-4 p-5">
          <div class="flex items-center justify-between">
            <n-skeleton text style="width: 38%" />
            <n-skeleton circle width="38px" />
          </div>
          <n-skeleton text style="width: 28%; height: 32px" />
          <n-skeleton text style="width: 72%" />
        </div>
      </div>

      <!-- State 2: Request Error with Retry -->
      <div
        v-else-if="errorMsg"
        class="aura-card flex flex-col items-start justify-between gap-3 px-5 py-4 sm:flex-row sm:items-center"
      >
        <div class="flex items-center gap-2.5 text-[13px] text-[var(--status-danger-text)]">
          <AlertCircle :size="16" class="shrink-0" />
          <span>{{ errorMsg }}</span>
        </div>
        <n-button size="small" secondary type="primary" @click="fetchSummary">重新加载</n-button>
      </div>

      <!-- State 3: Real Data Cards (including authentic 0 values) -->
      <div
        v-else-if="entries.length > 0"
        class="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3"
      >
        <component
          :is="item.navigable ? 'button' : 'div'"
          v-for="item in entries"
          :key="item.key"
          :type="item.navigable ? 'button' : undefined"
          class="aura-card group flex flex-col justify-between p-5 text-left"
          :class="
            item.navigable
              ? 'aura-card-interactive cursor-pointer'
              : 'cursor-default opacity-90'
          "
          @click="handleCardClick(item)"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="space-y-1.5">
              <div class="flex items-center gap-2">
                <span class="text-[13px] font-semibold text-[var(--text-primary)]">
                  {{ item.name }}
                </span>
                <span
                  class="rounded-full bg-[var(--card-subtle-bg)] px-2 py-0.5 text-[11px] text-[var(--text-muted)]"
                >
                  {{ item.groupLabel }}
                </span>
              </div>

              <div class="flex items-baseline gap-1.5">
                <span
                  class="text-[30px] font-semibold tracking-tight tabular-nums"
                  :class="
                    item.count > 0 ? 'text-[var(--text-primary)]' : 'text-[var(--text-muted)]'
                  "
                >
                  {{ item.count }}
                </span>
                <span class="text-[12px] text-[var(--text-muted)]">项</span>
              </div>
            </div>

            <div
              class="flex h-10 w-10 shrink-0 items-center justify-center rounded-[10px]"
              :class="toneClassMap[item.tone]"
            >
              <component :is="item.icon" :size="19" />
            </div>
          </div>

          <div
            class="mt-4 flex items-center justify-between border-t border-[var(--border-hairline)] pt-3 text-[12px]"
          >
            <span class="text-[var(--text-secondary)]">{{ item.desc }}</span>
            <span
              v-if="item.navigable"
              class="inline-flex shrink-0 items-center gap-0.5 font-medium text-[var(--brand-primary)] opacity-85 transition-opacity group-hover:opacity-100"
            >
              前往
              <ArrowUpRight :size="13" />
            </span>
            <span v-else class="shrink-0 text-[11px] text-[var(--text-muted)]">待迁移</span>
          </div>
        </component>
      </div>

      <!-- State 4: No Applicable Entries -->
      <div
        v-else
        class="aura-card flex flex-col items-center justify-center gap-2 px-6 py-10 text-center"
      >
        <div
          class="flex h-11 w-11 items-center justify-center rounded-full bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]"
        >
          <CheckCircle2 :size="20" />
        </div>
        <div class="text-[14px] font-medium text-[var(--text-primary)]">
          当前身份暂无专属待办入口
        </div>
        <p class="max-w-md text-[12.5px] text-[var(--text-muted)]">
          您的账号当前未绑定待办统计分组，可直接通过左侧导航栏访问有权限的业务页面。
        </p>
      </div>
    </section>

    <!-- Compact System Metadata Card -->
    <section class="aura-card px-6 py-4">
      <div class="flex flex-wrap items-center justify-between gap-4 text-[12.5px]">
        <div class="flex flex-wrap items-center gap-x-6 gap-y-2">
          <div>
            <span class="text-[var(--text-muted)]">系统名称：</span>
            <span class="font-medium text-[var(--text-primary)]">生产规范星图</span>
          </div>
          <div>
            <span class="text-[var(--text-muted)]">当前身份：</span>
            <span class="font-medium text-[var(--text-primary)]">{{ roleDisplayText }}</span>
          </div>
          <div>
            <span class="text-[var(--text-muted)]">界面主题：</span>
            <span class="font-medium text-[var(--text-primary)]">{{ themeDisplayText }}</span>
          </div>
        </div>
        <span class="font-mono text-[11.5px] text-[var(--text-muted)]">HENGBAO SPEC ATLAS</span>
      </div>
    </section>
  </div>
</template>
