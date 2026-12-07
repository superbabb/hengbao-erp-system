<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  AlertCircle,
  ArrowUpRight,
  BarChart3,
  CheckCircle2,
  ChevronRight,
  ClipboardCheck,
  Clock,
  Compass,
  FileCheck2,
  FileSpreadsheet,
  FileWarning,
  FileX2,
  FolderCheck,
  FolderKanban,
  Inbox,
  ListTodo,
  RefreshCw,
  Send,
  ShieldCheck,
} from 'lucide-vue-next'
import { NButton, NSkeleton, NTag } from 'naive-ui'
import { getHomeSummaryApi, type HomeSummaryData } from '@/api/home'
import { canOpenRoute } from '@/router/access'
import { useAuthStore } from '@/stores/auth'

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

interface WorkspaceShortcutItem {
  key: string
  title: string
  desc: string
  icon: Component
  path: string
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

const WORKSPACE_SHORTCUTS: WorkspaceShortcutItem[] = [
  {
    key: 'manage',
    title: '需求管理',
    desc: '台账目录、版本归档与状态追溯',
    icon: FileSpreadsheet,
    path: '/manage',
  },
  {
    key: 'mytask',
    title: '我的任务',
    desc: '工序待办、分派到人与一级验收',
    icon: ListTodo,
    path: '/mytask',
  },
  {
    key: 'mysubmit',
    title: '我的提交',
    desc: '需求提报记录与驳回修订',
    icon: FileCheck2,
    path: '/mysubmit',
  },
  {
    key: 'audit',
    title: '审批中心',
    desc: '需求归档复核、派到组与作废审批',
    icon: ShieldCheck,
    path: '/audit',
  },
  {
    key: 'dispatch-overview',
    title: '所有派发',
    desc: '全局派发追踪与数据组收取台账',
    icon: Send,
    path: '/dispatch-overview',
  },
  {
    key: 'project',
    title: '项目管理',
    desc: '项目卡型台账与关联规范进度',
    icon: FolderKanban,
    path: '/project',
  },
]

const router = useRouter()
const authStore = useAuthStore()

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
        path: '/mytask',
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
        path: '/mytask',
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
        path: '/mytask',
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
        path: '/mytask',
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
        path: '/mytask',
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
        path: '/mytask',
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
        path: '/mysubmit',
        query: { status: 'auditing' },
        navigable: isRouteRegistered('/mysubmit'),
      },
      {
        key: 'submitter:rejected',
        groupLabel: '我的提交',
        name: '已驳回',
        count: toSafeCount(sub.rejected),
        desc: '需修改后重新提交',
        icon: FileWarning,
        tone: 'rose',
        path: '/mysubmit',
        query: { status: '20' },
        navigable: isRouteRegistered('/mysubmit'),
      },
      {
        key: 'submitter:archived',
        groupLabel: '我的提交',
        name: '已归档',
        count: toSafeCount(sub.archived),
        desc: '审核通过 / 已归档 / 开发中',
        icon: FileCheck2,
        tone: 'emerald',
        path: '/mysubmit',
        query: { status: 'archived' },
        navigable: isRouteRegistered('/mysubmit'),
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
        path: '/audit',
        query: { tab: 'pending' },
        navigable: isRouteRegistered('/audit'),
      },
      {
        key: 'auditor:toAssign',
        groupLabel: '审批中心',
        name: '待派发',
        count: toSafeCount(aud.toAssign),
        desc: '已归档，待派发至研发组',
        icon: Send,
        tone: 'amber',
        path: '/audit',
        query: { tab: 'toAssign' },
        navigable: isRouteRegistered('/audit'),
      },
      {
        key: 'auditor:toInvalid',
        groupLabel: '审批中心',
        name: '作废审核',
        count: toSafeCount(aud.toInvalid),
        desc: '待处理的作废申请',
        icon: FileX2,
        tone: 'rose',
        path: '/audit',
        query: { tab: 'invalid' },
        navigable: isRouteRegistered('/audit'),
      },
    ]
  }

  return []
})

const totalActiveCount = computed(() =>
  entries.value.reduce((acc, item) => acc + item.count, 0),
)

const activeMetricCount = computed(() =>
  entries.value.filter((item) => item.count > 0).length,
)

const kpiGridClass = computed(() => {
  const len = entries.value.length
  if (len <= 1) return 'grid-cols-1 sm:grid-cols-2 xl:grid-cols-3'
  if (len === 2) return 'grid-cols-1 sm:grid-cols-2'
  if (len === 3) return 'grid-cols-1 sm:grid-cols-2 xl:grid-cols-3'
  return 'grid-cols-1 sm:grid-cols-2 xl:grid-cols-4'
})

const distributionItems = computed(() =>
  [...entries.value].sort((a, b) => b.count - a.count),
)

const groupSummaryList = computed(() => {
  const map = new Map<string, number>()
  for (const item of entries.value) {
    map.set(item.groupLabel, (map.get(item.groupLabel) ?? 0) + item.count)
  }
  return Array.from(map.entries()).map(([label, count]) => ({
    label,
    count,
    percent: sharePercent(count),
  }))
})

const visibleShortcuts = computed(() =>
  WORKSPACE_SHORTCUTS.filter((item) => {
    if (!isRouteRegistered(item.path)) return false
    return canOpenRoute(router.resolve(item.path).meta, authStore)
  }),
)

function sharePercent(count: number): number {
  if (totalActiveCount.value <= 0) return 0
  return Math.round((count / totalActiveCount.value) * 100)
}

function shareWidth(count: number): string {
  if (totalActiveCount.value <= 0 || count <= 0) return '0%'
  const pct = (count / totalActiveCount.value) * 100
  return `${Math.max(4, Math.min(100, Math.round(pct * 10) / 10))}%`
}

const toneClassMap: Record<DashboardEntryCard['tone'], string> = {
  violet: 'bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]',
  amber: 'bg-[var(--status-warning-bg)] text-[var(--status-warning-text)]',
  emerald: 'bg-[var(--status-success-bg)] text-[var(--status-success-text)]',
  sky: 'bg-[var(--status-info-bg)] text-[var(--status-info-text)]',
  rose: 'bg-[var(--status-danger-bg)] text-[var(--status-danger-text)]',
}

const toneColorMap: Record<DashboardEntryCard['tone'], string> = {
  violet: 'var(--brand-primary)',
  amber: 'var(--status-warning-text)',
  emerald: 'var(--status-success-text)',
  sky: 'var(--status-info-text)',
  rose: 'var(--status-danger-text)',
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
  <div class="space-y-4">
    <!-- 1. Top Overview Header -->
    <section
      class="aura-card flex flex-col justify-between gap-4 px-5 py-4 sm:flex-row sm:items-center"
    >
      <div class="flex items-center gap-3.5">
        <div
          class="flex h-11 w-11 shrink-0 items-center justify-center rounded-[12px] bg-gradient-to-br from-[var(--brand-primary)] to-[var(--brand-primary-active)] text-[17px] font-semibold text-white shadow-[var(--btn-lift-shadow)]"
        >
          {{ userInitial }}
        </div>
        <div class="min-w-0 space-y-1">
          <div class="flex flex-wrap items-center gap-2">
            <h2 class="text-[17px] font-semibold tracking-tight text-[var(--text-primary)]">
              {{ greeting }}，{{ authStore.displayName }}
            </h2>
            <n-tag size="small" :bordered="false" type="primary">
              {{ roleDisplayText }}
            </n-tag>
          </div>
          <p class="text-[12.5px] text-[var(--text-secondary)]">
            <template v-if="loading">正在同步生产规范与业务工序实时数据...</template>
            <template v-else-if="errorMsg">实时统计暂未同步，可点击右侧按钮重新拉取。</template>
            <template v-else-if="entries.length > 0">
              实时追踪当前身份下 {{ entries.length }} 项核心业务指标，点击卡片可直接下钻处理。
            </template>
            <template v-else>当前账号未绑定待办统计分组，可通过右侧或左侧菜单进入工作台。</template>
          </p>
        </div>
      </div>

      <div class="flex shrink-0 flex-wrap items-center gap-4">
        <div
          v-if="!loading && !errorMsg && entries.length > 0"
          class="flex items-center gap-4 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-4 py-2"
        >
          <div>
            <div class="text-[11px] text-[var(--text-muted)]">汇总总计</div>
            <div class="flex items-baseline gap-1">
              <span class="text-[24px] leading-tight font-bold tracking-tight text-[var(--brand-primary)] tabular-nums">
                {{ totalActiveCount }}
              </span>
              <span class="text-[11.5px] text-[var(--text-muted)]">项</span>
            </div>
          </div>
          <div class="h-7 w-px bg-[var(--border-hairline)]" />
          <div>
            <div class="text-[11px] text-[var(--text-muted)]">活跃指标</div>
            <div class="flex items-baseline gap-1">
              <span class="text-[18px] leading-tight font-semibold text-[var(--text-primary)] tabular-nums">
                {{ activeMetricCount }}
              </span>
              <span class="text-[11.5px] text-[var(--text-muted)]">/ {{ entries.length }}</span>
            </div>
          </div>
        </div>

        <n-button secondary size="small" :loading="loading" @click="fetchSummary">
          <template #icon>
            <RefreshCw :size="14" />
          </template>
          刷新统计
        </n-button>
      </div>
    </section>

    <!-- 2. Core KPI Matrix -->
    <section>
      <!-- State 1: Loading Skeleton -->
      <div v-if="loading" class="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <div v-for="n in 4" :key="n" class="aura-card space-y-4 p-5">
          <div class="flex items-center justify-between">
            <n-skeleton text style="width: 46%" />
            <n-skeleton circle width="36px" />
          </div>
          <n-skeleton text style="width: 34%; height: 34px" />
          <n-skeleton text style="width: 100%; height: 6px" />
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

      <!-- State 3: Real KPI Data Cards -->
      <div
        v-else-if="entries.length > 0"
        class="grid gap-4"
        :class="kpiGridClass"
      >
        <component
          :is="item.navigable ? 'button' : 'div'"
          v-for="item in entries"
          :key="item.key"
          :type="item.navigable ? 'button' : undefined"
          class="aura-card group relative flex flex-col justify-between overflow-hidden p-5 pt-5.5 text-left"
          :class="
            item.navigable
              ? 'aura-card-interactive cursor-pointer'
              : 'cursor-default opacity-90'
          "
          @click="handleCardClick(item)"
        >
          <!-- Top Semantic Accent Bar -->
          <span
            class="pointer-events-none absolute inset-x-0 top-0 h-[3px]"
            :style="{ background: toneColorMap[item.tone], opacity: item.count > 0 ? 0.92 : 0.35 }"
          />

          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0 space-y-1">
              <div class="flex flex-wrap items-center gap-1.5">
                <span class="text-[13.5px] font-semibold text-[var(--text-primary)]">
                  {{ item.name }}
                </span>
                <span
                  class="rounded-full border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-2 py-0.5 text-[11px] font-medium text-[var(--text-secondary)]"
                >
                  {{ item.groupLabel }}
                </span>
              </div>
              <p class="truncate text-[12px] text-[var(--text-muted)]">
                {{ item.desc }}
              </p>
            </div>

            <div class="flex shrink-0 items-center gap-1.5">
              <div
                class="flex h-9 w-9 items-center justify-center rounded-[10px]"
                :class="toneClassMap[item.tone]"
              >
                <component :is="item.icon" :size="18" />
              </div>
              <ArrowUpRight
                v-if="item.navigable"
                :size="15"
                class="text-[var(--text-muted)] transition-all duration-150 group-hover:translate-x-0.5 group-hover:-translate-y-0.5 group-hover:text-[var(--brand-primary)]"
              />
            </div>
          </div>

          <div class="mt-4 flex items-baseline justify-between gap-2">
            <div class="flex items-baseline gap-1.5">
              <span
                class="text-[34px] leading-none font-bold tracking-tight tabular-nums"
                :class="
                  item.count > 0 ? 'text-[var(--text-primary)]' : 'text-[var(--text-muted)]'
                "
              >
                {{ item.count }}
              </span>
              <span class="text-[12px] text-[var(--text-muted)]">项</span>
            </div>

            <span
              class="rounded-full px-2 py-0.5 text-[11.5px] font-medium tabular-nums"
              :class="item.count > 0 ? toneClassMap[item.tone] : 'bg-[var(--card-subtle-bg)] text-[var(--text-muted)]'"
            >
              占比 {{ sharePercent(item.count) }}%
            </span>
          </div>

          <!-- Proportion Track -->
          <div class="mt-3.5 h-1.5 w-full overflow-hidden rounded-full bg-[var(--card-subtle-bg)]">
            <div
              class="h-full rounded-full transition-all duration-300"
              :style="{ width: shareWidth(item.count), background: toneColorMap[item.tone] }"
            />
          </div>
        </component>
      </div>
    </section>

    <!-- 3. Distribution Visualization & Converged Workspace Links -->
    <section class="grid grid-cols-1 gap-4 lg:grid-cols-12">
      <!-- Left Main: Business Line Task Distribution -->
      <div class="aura-card flex flex-col justify-between p-5 lg:col-span-8">
        <div class="space-y-4">
          <div class="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-hairline)] pb-3.5">
            <div class="flex items-center gap-2">
              <div class="flex h-7 w-7 items-center justify-center rounded-[8px] bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]">
                <BarChart3 :size="15" />
              </div>
              <div>
                <h3 class="text-[14.5px] font-semibold text-[var(--text-primary)]">各业务线任务分布</h3>
              </div>
            </div>

            <div
              v-if="!loading && !errorMsg && entries.length > 0"
              class="flex flex-wrap items-center gap-2 text-[12px] text-[var(--text-secondary)] tabular-nums"
            >
              <span>总计 <strong class="font-semibold text-[var(--text-primary)]">{{ totalActiveCount }}</strong> 项</span>
              <span v-if="groupSummaryList.length > 1" class="text-[var(--text-muted)]">·</span>
              <span
                v-for="grp in groupSummaryList"
                v-show="groupSummaryList.length > 1"
                :key="grp.label"
                class="rounded-full border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-2.5 py-0.5 text-[11.5px]"
              >
                {{ grp.label }} {{ grp.count }} ({{ grp.percent }}%)
              </span>
            </div>
          </div>

          <div v-if="loading" class="space-y-3.5 py-2">
            <div v-for="n in 4" :key="n" class="space-y-1.5">
              <n-skeleton text style="width: 45%" />
              <n-skeleton text style="width: 100%; height: 8px" />
            </div>
          </div>

          <div v-else-if="errorMsg" class="py-8 text-center text-[13px] text-[var(--text-muted)]">
            待统计接口恢复后展示各业务线分布
          </div>

          <div v-else-if="entries.length > 0" class="space-y-2.5">
            <div
              v-if="totalActiveCount === 0"
              class="mb-2 flex items-center gap-2 rounded-[9px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2 text-[12.5px] text-[var(--text-secondary)]"
            >
              <CheckCircle2 :size="15" class="shrink-0 text-[var(--status-success-text)]" />
              <span>当前各业务线均无待办积压，运行平稳。</span>
            </div>

            <component
              :is="item.navigable ? 'button' : 'div'"
              v-for="item in distributionItems"
              :key="item.key"
              :type="item.navigable ? 'button' : undefined"
              class="block w-full rounded-[10px] border border-transparent px-3 py-2.5 text-left transition-colors"
              :class="
                item.navigable
                  ? 'cursor-pointer hover:border-[var(--border-hairline)] hover:bg-[var(--surface-hover)]/75'
                  : 'cursor-default'
              "
              @click="handleCardClick(item)"
            >
              <div class="mb-1.5 flex items-center justify-between gap-3">
                <div class="flex min-w-0 items-center gap-2">
                  <span
                    class="h-2 w-2 shrink-0 rounded-full"
                    :style="{ background: toneColorMap[item.tone] }"
                  />
                  <span class="truncate text-[13px] font-medium text-[var(--text-primary)]">
                    {{ item.groupLabel }} · {{ item.name }}
                  </span>
                  <span class="hidden truncate text-[12px] text-[var(--text-muted)] sm:inline">
                    {{ item.desc }}
                  </span>
                </div>

                <div class="flex shrink-0 items-center gap-2.5 text-[12.5px] tabular-nums">
                  <span class="font-semibold text-[var(--text-primary)]">{{ item.count }} 项</span>
                  <span class="w-10 text-right text-[var(--text-muted)]">{{ sharePercent(item.count) }}%</span>
                </div>
              </div>

              <div class="h-2 w-full overflow-hidden rounded-full bg-[var(--card-subtle-bg)]">
                <div
                  class="h-full rounded-full transition-all duration-300"
                  :style="{
                    width: shareWidth(item.count),
                    background: toneColorMap[item.tone],
                    opacity: item.count > 0 ? 0.9 : 0.25,
                  }"
                />
              </div>
            </component>
          </div>

          <!-- Empty State (no applicable role entries) -->
          <div
            v-else
            class="flex flex-col items-center justify-center gap-2 py-10 text-center"
          >
            <div
              class="flex h-11 w-11 items-center justify-center rounded-full bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]"
            >
              <CheckCircle2 :size="20" />
            </div>
            <div class="text-[14px] font-medium text-[var(--text-primary)]">
              当前无待办积压
            </div>
            <p class="max-w-md text-[12.5px] text-[var(--text-muted)]">
              您的账号当前未绑定待办统计分组，可直接通过左侧导航或右侧常用工作台进入有权限的业务页面。
            </p>
          </div>
        </div>
      </div>

      <!-- Right Auxiliary: Converged Workspace Direct Links -->
      <aside class="aura-card flex flex-col p-5 lg:col-span-4">
        <div class="mb-3.5 flex items-center justify-between border-b border-[var(--border-hairline)] pb-3.5">
          <div class="flex items-center gap-2">
            <div class="flex h-7 w-7 items-center justify-center rounded-[8px] bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]">
              <Compass :size="15" />
            </div>
            <h3 class="text-[14.5px] font-semibold text-[var(--text-primary)]">常用工作台直达</h3>
          </div>
          <span class="text-[11.5px] text-[var(--text-muted)] tabular-nums">
            {{ visibleShortcuts.length }} 项
          </span>
        </div>

        <div v-if="visibleShortcuts.length > 0" class="space-y-2">
          <button
            v-for="shortcut in visibleShortcuts"
            :key="shortcut.key"
            type="button"
            class="group flex w-full cursor-pointer items-center justify-between gap-3 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)]/70 px-3.5 py-2.5 text-left transition-all duration-150 hover:border-[var(--brand-tint-border)] hover:bg-[var(--surface-hover)]"
            @click="router.push(shortcut.path)"
          >
            <div class="flex min-w-0 items-center gap-3">
              <div
                class="flex h-8 w-8 shrink-0 items-center justify-center rounded-[8px] bg-[var(--card-bg)] text-[var(--brand-primary)] shadow-[0_2px_6px_-2px_rgba(30,41,72,0.08)]"
              >
                <component :is="shortcut.icon" :size="16" />
              </div>
              <div class="min-w-0">
                <div class="truncate text-[13px] font-semibold text-[var(--text-primary)] group-hover:text-[var(--brand-primary)]">
                  {{ shortcut.title }}
                </div>
                <div class="truncate text-[11.5px] text-[var(--text-muted)]">
                  {{ shortcut.desc }}
                </div>
              </div>
            </div>
            <ChevronRight
              :size="15"
              class="shrink-0 text-[var(--text-muted)] transition-transform duration-150 group-hover:translate-x-0.5 group-hover:text-[var(--brand-primary)]"
            />
          </button>
        </div>
        <div v-else class="py-8 text-center text-[12.5px] text-[var(--text-muted)]">
          暂无可直达工作台入口
        </div>
      </aside>
    </section>
  </div>
</template>
