<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch, type Component, type MaybeRefOrGetter } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  AlertCircle,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Download,
  Eye,
  FileCheck2,
  FolderCheck,
  Inbox,
  Layers,
  LayoutGrid,
  ListTodo,
  Pencil,
  Plus,
  RefreshCw,
  RotateCcw,
  Search,
  Send,
  ShieldCheck,
  Timer,
  UserCog,
  Users,
} from 'lucide-vue-next'
import {
  NButton,
  NDataTable,
  NDatePicker,
  NEmpty,
  NInput,
  NSelect,
  NTag,
  useMessage,
  type DataTableColumns,
  type SelectOption,
} from 'naive-ui'
import MyTaskModals, { type ReportModalTarget, type VerifyModalTarget } from './MyTaskModals.vue'
import TablePagination from '@/components/TablePagination.vue'
import { createIndexColumn, usePagination } from '@/composables/usePagination'
import { createMyTaskHandlers } from '@/api/mytask'
import { useAuthStore } from '@/stores/auth'
import {
  CATEGORY_OPTIONS,
  SORT_BY_OPTIONS,
  formatDateTime,
  formatDevLabel,
  getCategoryLabel,
  getLatestDevText,
  getLineLabel,
  getProcessStatusMeta,
  getTaskLineLabel,
  getTaskStatusMeta,
  getVerifiableProcess,
  hasRealFileId,
  isExpectTimeOverdue,
  parseTimeMillis,
  resolveVisibleTabs,
  type AdminFilterQuery,
  type DevProcessItem,
  type DevTaskItem,
  type DevUserOption,
  type DispatchRouteQuery,
  type MyTaskIdentityContext,
  type MyTaskTabKey,
  type PendingDispatchItem,
  type ReassignableItem,
  type ReworkableTaskItem,
  type UserGroupOption,
} from './mytask.types'

const route = useRoute()
const router = useRouter()
const message = useMessage()
const authStore = useAuthStore()
const can = (permission: string) => authStore.hasPermission(`system:file:${permission}`)
const canFinish = computed(() => can('dev:finish'))
const canVerifyProcess = computed(() => can('dev:verify'))
const identityContext = computed<MyTaskIdentityContext>(() => ({
  canDevFinish: can('task:list') && can('dev:process'),
  canDataTodo: can('task:list') && can('data:list'),
  canDataDone: can('task:list') && can('data:list'),
  canVerify: canVerifyProcess.value || can('assign:team'),
  canAssignStaff: can('assign:staff'),
  canDevTask: can('task:list'),
  enableClosingTab: false,
  isAdmin: authStore.roles.includes('admin'),
  isSystemDispatcher: authStore.roles.includes('system_leader'),
  isIndustrialDispatcher: authStore.roles.includes('industrial_leader'),
}))

// ==================== 弹窗与抽屉状态 ====================
const completeOpen = ref(false)
const completeTarget = ref<DevProcessItem | null>(null)

const verifyOpen = ref(false)
const verifyTarget = ref<VerifyModalTarget | null>(null)

const reassignOpen = ref(false)
const reassignTarget = ref<ReassignableItem | null>(null)

const reportOpen = ref(false)
const reportTarget = ref<ReportModalTarget | null>(null)

const tempDispatchOpen = ref(false)

const reworkOpen = ref(false)
const reworkTarget = ref<ReworkableTaskItem | null>(null)

const terminateOpen = ref(false)
const terminateTarget = ref<PendingDispatchItem | null>(null)

const detailOpen = ref(false)
const detailTaskId = ref<string | null>(null)
const detailEditHint = ref(false)

const dispatchPreviewOpen = ref(false)
const dispatchPreviewQuery = ref<DispatchRouteQuery | null>(null)

function isRouteRegistered(path: string): boolean {
  return router.resolve(path).matched.some((record) => record.path === path)
}

/**
 * 业务处理器集合：Codex 接入真实接口时直接替换此 handlers 实现即可。
 */
const handlers = createMyTaskHandlers({
  openTaskDetail(row, edit) {
    if (!row.taskId) return
    const targetPath = '/aux/taskdetail'
    if (isRouteRegistered(targetPath)) {
      void router.push({
        path: targetPath,
        query: edit ? { taskId: row.taskId, edit: '1' } : { taskId: row.taskId },
      })
      return
    }
    detailTaskId.value = row.taskId
    detailEditHint.value = Boolean(edit)
    detailOpen.value = true
  },
  openDispatchPage(query) {
    const targetPath = '/aux/processdispatch'
    if (isRouteRegistered(targetPath)) {
      const cleanQuery: Record<string, string> = { groupCode: query.groupCode }
      if (query.fileId) cleanQuery.fileId = query.fileId
      if (query.assignId) cleanQuery.assignId = query.assignId
      if (query.taskId) cleanQuery.taskId = query.taskId
      if (query.fileName) cleanQuery.fileName = query.fileName
      if (query.reqCode) cleanQuery.reqCode = query.reqCode
      if (query.projectId) cleanQuery.projectId = query.projectId
      if (query.projectName) cleanQuery.projectName = query.projectName
      if (query.temp) cleanQuery.temp = String(query.temp)
      if (query.noReq) cleanQuery.noReq = '1'
      if (query.fileIds) cleanQuery.fileIds = query.fileIds
      void router.push({ path: targetPath, query: cleanQuery })
      return
    }
    dispatchPreviewQuery.value = query
    dispatchPreviewOpen.value = true
  },
})

// ==================== Tab 导航与 Route Query 联动 ====================
const visibleTabs = computed(() => resolveVisibleTabs(identityContext.value))
const activeTab = ref<MyTaskTabKey>('0')

const TAB_ICON_MAP: Record<MyTaskTabKey, Component> = {
  '0': ListTodo,
  '1': Clock,
  '2': CheckCircle2,
  all: Layers,
  dataTodo: Inbox,
  dataDone: FolderCheck,
  verify: ClipboardCheck,
  pendingAssign: Send,
  rework: RotateCcw,
  adminAll: LayoutGrid,
  closing: Timer,
}

const isProcessTab = computed(() =>
  ['0', '1', '2', 'all', 'dataTodo', 'dataDone'].includes(activeTab.value),
)
const isDataTab = computed(
  () => activeTab.value === 'dataTodo' || activeTab.value === 'dataDone',
)
const currentTabMeta = computed(
  () => visibleTabs.value.find((t) => t.name === activeTab.value) || visibleTabs.value[0],
)

// 每个 Tab 独立保留搜索词
const queryMap = reactive<Record<string, string>>({})
const curKeyword = computed({
  get: () => queryMap[activeTab.value] || '',
  set: (v: string) => {
    queryMap[activeTab.value] = v
  },
})

// ==================== 业务列表状态 ====================
// 1. 过程清单（开发 & 数据组）
const processLoading = ref(false)
const processList = ref<DevProcessItem[]>([])

// 2. 派发与验收（待我验收 / 待分派 / 已派人 / 临时派单）
const verifyLoading = ref(false)
const upperVerifyLoading = ref(false)
const dispatcherLoading = ref(false)
const dispatchLoading = ref(false)

const myGroups = ref<UserGroupOption[]>([])
const upperVerifyTasks = ref<DevTaskItem[]>([])
const dispatchList = ref<PendingDispatchItem[]>([])
const reassignable = ref<ReassignableItem[]>([])
const reworkableSystem = ref<ReworkableTaskItem[]>([])
const reworkableIndustrial = ref<ReworkableTaskItem[]>([])

// 3. 待结单（保留视图）
const closingLoading = ref(false)
const closingList = ref<DevTaskItem[]>([])

// 4. 本组任务（adminAll）
const ADMIN_PAGE_SIZE = 50

interface AdminGroupState {
  tasks: DevTaskItem[]
  page: number
  hasMore: boolean
  loading: boolean
  loadingMore: boolean
  seq: number
  loadedFilter: AdminFilterQuery | null
}

function createEmptyAdminGroup(): AdminGroupState {
  return {
    tasks: [],
    page: 0,
    hasMore: false,
    loading: false,
    loadingMore: false,
    seq: 0,
    loadedFilter: null,
  }
}

const adminFilter = reactive<AdminFilterQuery>({
  keyword: '',
  categories: [],
  developUserId: null,
  finishRange: null,
  sortBy: '',
})
const adminDevOptions = ref<DevUserOption[]>([])
const adminDataProcesses = ref<DevProcessItem[]>([])
const adminView = reactive<{ system: AdminGroupState; industrial: AdminGroupState }>({
  system: createEmptyAdminGroup(),
  industrial: createEmptyAdminGroup(),
})

const categorySelectOptions: SelectOption[] = CATEGORY_OPTIONS.map((c) => ({
  label: c.label,
  value: c.value,
}))

const sortSelectOptions: SelectOption[] = SORT_BY_OPTIONS.map((s) => ({
  label: s.label,
  value: s.value,
}))

const adminDevSelectOptions = computed<SelectOption[]>(() =>
  adminDevOptions.value.map((u) => ({
    label: u.nickName ? `${u.nickName}（${u.userName}）` : u.userName,
    value: u.userId,
  })),
)

// ==================== 计算属性与搜索过滤 ====================
function filterByKeyword<T extends { fileName?: string; projectName?: string; taskNo?: string | null; fileNames?: string }>(
  rows: T[],
): T[] {
  const kw = curKeyword.value.trim().toLowerCase()
  if (!kw) return rows
  return rows.filter((r) => {
    const target = `${r.fileName || ''} ${r.projectName || ''} ${r.fileNames || ''} ${r.taskNo || ''}`.toLowerCase()
    return target.includes(kw)
  })
}

const sortedProcessRows = computed(() => {
  const rows = [...filterByKeyword(processList.value)]
  if (activeTab.value !== '0') return rows
  rows.sort((a, b) => {
    const ta = parseTimeMillis(a.expectFinishTime)
    const tb = parseTimeMillis(b.expectFinishTime)
    if (ta === tb) return 0
    if (ta === null) return 1
    if (tb === null) return -1
    return ta - tb
  })
  return rows
})

function isProcessRowOverdue(row: DevProcessItem): boolean {
  if (activeTab.value !== '0') return false
  return isExpectTimeOverdue(row.expectFinishTime)
}

// 待我验收：系统组 vs 工业化组
const upperVerifySystemTasks = computed(() =>
  upperVerifyTasks.value
    .filter((t) => (t.groupCode || '') === 'system')
    .filter((t) => Boolean(getVerifiableProcess(t)))
    .map((t) => {
      const names: string[] = []
      for (const p of t.processes || []) {
        const n = p.devUserNickName || p.devUserName
        if (n && !names.includes(n)) names.push(n)
      }
      return { ...t, devNames: names.join('、') }
    }),
)

const upperVerifyIndustrialTasks = computed(() =>
  upperVerifyTasks.value
    .filter((t) => (t.groupCode || '') !== 'system')
    .filter((t) => Boolean(getVerifiableProcess(t))),
)

const filteredVerifySystemTasks = computed(() => filterByKeyword(upperVerifySystemTasks.value))
const filteredVerifyIndustrialTasks = computed(() =>
  filterByKeyword(upperVerifyIndustrialTasks.value),
)
const upperVerifyDisplayCount = computed(
  () => filteredVerifySystemTasks.value.length + filteredVerifyIndustrialTasks.value.length,
)

// 待分派：三组拆分 + 已派人（系统组 / 工业化组）
const filteredPendingSystemRows = computed(() =>
  filterByKeyword(dispatchList.value.filter((r) => (r.groupCode || '') === 'system')),
)
const filteredPendingIndustrialRows = computed(() =>
  filterByKeyword(dispatchList.value.filter((r) => (r.groupCode || '') === 'industrial')),
)
const filteredPendingDataRows = computed(() =>
  filterByKeyword(dispatchList.value.filter((r) => (r.groupCode || '') === 'data')),
)

const filteredReassignSystemRows = computed(() =>
  filterByKeyword(
    reassignable.value
      .filter((r) => (r.groupCode || '') === 'system')
      .map((r) => ({ ...r, fileName: r.projectName || r.fileName })),
  ),
)
const filteredReassignIndustrialRows = computed(() =>
  filterByKeyword(reassignable.value.filter((r) => (r.groupCode || '') !== 'system')),
)
const reassignableDisplayCount = computed(
  () => filteredReassignSystemRows.value.length + filteredReassignIndustrialRows.value.length,
)

// 临时派单（返工）
const filteredReworkSystem = computed(() => filterByKeyword(reworkableSystem.value))
const filteredReworkIndustrial = computed(() => filterByKeyword(reworkableIndustrial.value))

// 待结单
const filteredClosingList = computed(() => filterByKeyword(closingList.value))

// ==================== 前端本地分页实例 ====================
const processPager = usePagination(sortedProcessRows)
const verifySystemPager = usePagination(filteredVerifySystemTasks)
const verifyIndustrialPager = usePagination(filteredVerifyIndustrialTasks)
const pendingSystemPager = usePagination(filteredPendingSystemRows)
const pendingIndustrialPager = usePagination(filteredPendingIndustrialRows)
const pendingDataPager = usePagination(filteredPendingDataRows)
const reassignSystemPager = usePagination(filteredReassignSystemRows)
const reassignIndustrialPager = usePagination(filteredReassignIndustrialRows)
const reworkSystemPager = usePagination(filteredReworkSystem)
const reworkIndustrialPager = usePagination(filteredReworkIndustrial)
const adminDataProcPager = usePagination(adminDataProcesses)
const closingPager = usePagination(filteredClosingList)

const pendingAssignBlocks = computed(() =>
  [
    {
      key: 'industrial',
      title: '工业化组',
      rows: filteredPendingIndustrialRows.value,
      pager: pendingIndustrialPager,
      showAction: true,
    },
    {
      key: 'data',
      title: '数据组（自助监看）',
      rows: filteredPendingDataRows.value,
      pager: pendingDataPager,
      showAction: false,
    },
  ].filter((b) => b.rows.length > 0),
)
const totalPendingAssignCount = computed(
  () =>
    filteredPendingSystemRows.value.length +
    pendingAssignBlocks.value.reduce((acc, b) => acc + b.rows.length, 0),
)

watch([activeTab, curKeyword], () => {
  processPager.resetPage()
  verifySystemPager.resetPage()
  verifyIndustrialPager.resetPage()
  pendingSystemPager.resetPage()
  pendingIndustrialPager.resetPage()
  pendingDataPager.resetPage()
  reassignSystemPager.resetPage()
  reassignIndustrialPager.resetPage()
  reworkSystemPager.resetPage()
  reworkIndustrialPager.resetPage()
  closingPager.resetPage()
})

// 本组任务可见组
const showSystemTaskTable = computed(
  () => identityContext.value.isSystemDispatcher || identityContext.value.isAdmin,
)
const showIndustrialTaskTable = computed(
  () => identityContext.value.isIndustrialDispatcher || identityContext.value.isAdmin,
)
const adminVisibleGroups = computed<Array<'system' | 'industrial'>>(() => {
  const groups: Array<'system' | 'industrial'> = []
  if (showSystemTaskTable.value) groups.push('system')
  if (showIndustrialTaskTable.value) groups.push('industrial')
  return groups
})

// Tab 徽标数量
const tabBadgeCounts = computed<Partial<Record<MyTaskTabKey, number>>>(() => ({
  verify: upperVerifyDisplayCount.value,
  pendingAssign: totalPendingAssignCount.value,
  rework: reworkableSystem.value.length + reworkableIndustrial.value.length,
  ...(activeTab.value === '0' ? { '0': sortedProcessRows.value.length } : {}),
  ...(activeTab.value === '1' ? { '1': sortedProcessRows.value.length } : {}),
  ...(activeTab.value === 'dataTodo' ? { dataTodo: sortedProcessRows.value.length } : {}),
}))

// ==================== 数据加载方法 ====================
async function loadProcessList() {
  if (!isProcessTab.value) return
  processLoading.value = true
  try {
    if (activeTab.value === 'dataTodo' || activeTab.value === 'dataDone') {
      processList.value = await handlers.fetchDataGroupTasks(activeTab.value)
    } else {
      const tab = activeTab.value as '0' | '1' | '2' | 'all'
      processList.value = await handlers.fetchMyDevTasks(tab)
    }
  } catch (err) {
    processList.value = []
    message.error(err instanceof Error ? err.message : '加载任务列表失败')
  } finally {
    processLoading.value = false
  }
}

async function loadPendingDispatch(groupsSource: UserGroupOption[]) {
  const groups = groupsSource.map((g) => g.groupCode).filter(Boolean)
  if (!groups.length && !identityContext.value.isAdmin) {
    dispatchList.value = []
    return
  }
  if (!groups.includes('data')) {
    groups.push('data')
  }
  dispatchLoading.value = true
  try {
    dispatchList.value = await handlers.fetchPendingDispatch(groups)
  } catch {
    dispatchList.value = []
  } finally {
    dispatchLoading.value = false
  }
}

async function loadUpperVerifyTasks() {
  upperVerifyLoading.value = true
  try {
    upperVerifyTasks.value = await handlers.fetchUpperVerifyTasks()
  } catch {
    upperVerifyTasks.value = []
  } finally {
    upperVerifyLoading.value = false
  }
}

async function loadDispatcherTasks() {
  verifyLoading.value = true
  dispatcherLoading.value = true
  try {
    const data = await handlers.fetchDispatcherTasks()
    reassignable.value = data.reassignable || []
    reworkableSystem.value = data.reworkableSystem || []
    reworkableIndustrial.value = data.reworkableIndustrial || []
    myGroups.value = data.myGroups || []
    await Promise.all([
      identityContext.value.canVerify ? loadUpperVerifyTasks() : Promise.resolve(),
      activeTab.value === 'pendingAssign' ? loadPendingDispatch(myGroups.value) : Promise.resolve(),
    ])
  } catch {
    reassignable.value = []
    reworkableSystem.value = []
    reworkableIndustrial.value = []
  } finally {
    verifyLoading.value = false
    dispatcherLoading.value = false
  }
}

async function loadClosingTasks() {
  closingLoading.value = true
  try {
    closingList.value = await handlers.fetchClosingTasks()
  } catch {
    closingList.value = []
  } finally {
    closingLoading.value = false
  }
}

async function loadAdminDevOptions() {
  const groups = adminVisibleGroups.value.length
    ? adminVisibleGroups.value
    : (['system', 'industrial'] as const)
  try {
    const lists = await Promise.all(
      groups.map((g) => handlers.fetchDevUsers(g).catch(() => [] as DevUserOption[])),
    )
    const seen = new Set<string>()
    const merged: DevUserOption[] = []
    for (const list of lists) {
      for (const u of list) {
        if (u.userId && !seen.has(u.userId)) {
          seen.add(u.userId)
          merged.push(u)
        }
      }
    }
    adminDevOptions.value = merged
  } catch {
    adminDevOptions.value = []
  }
}

async function loadAdminGroup(group: 'system' | 'industrial', append: boolean) {
  const st = adminView[group]
  const seq = ++st.seq
  if (append) {
    st.loadingMore = true
  } else {
    st.tasks = []
    st.page = 0
    st.hasMore = false
    st.loading = true
    st.loadingMore = false
  }
  const pageNum = append ? st.page + 1 : 1
  const filterSnapshot: AdminFilterQuery = append && st.loadedFilter
    ? st.loadedFilter
    : {
        keyword: adminFilter.keyword,
        categories: [...adminFilter.categories],
        developUserId: adminFilter.developUserId,
        finishRange: adminFilter.finishRange ? [...adminFilter.finishRange] as [string, string] : null,
        sortBy: adminFilter.sortBy,
      }

  try {
    const res = await handlers.fetchAdminAllTasks({
      pageNum,
      pageSize: ADMIN_PAGE_SIZE,
      group,
      filter: filterSnapshot,
    })
    if (seq !== st.seq) return
    st.tasks = append ? [...st.tasks, ...res.tasks] : res.tasks
    if (!append) {
      st.loadedFilter = filterSnapshot
      if (identityContext.value.isAdmin && group === adminVisibleGroups.value[0]) {
        adminDataProcesses.value = res.dataProcesses || []
        adminDataProcPager.resetPage()
      }
    }
    st.page = pageNum
    st.hasMore = res.hasMore
  } catch {
    if (seq === st.seq) st.hasMore = false
  } finally {
    if (seq === st.seq) {
      st.loading = false
      st.loadingMore = false
    }
  }
}

async function loadAdminAll() {
  await Promise.all(adminVisibleGroups.value.map((g) => loadAdminGroup(g, false)))
}

function resetAdminFilter() {
  adminFilter.keyword = ''
  adminFilter.categories = []
  adminFilter.developUserId = null
  adminFilter.finishRange = null
  adminFilter.sortBy = ''
  void loadAdminAll()
}

function onAdminTableScroll(group: 'system' | 'industrial', e: Event) {
  const el = e.target as HTMLElement | null
  if (!el) return
  const st = adminView[group]
  if (st.loading || st.loadingMore || !st.hasMore) return
  if (el.scrollHeight - el.scrollTop - el.clientHeight < 64) {
    void loadAdminGroup(group, true)
  }
}

async function refreshCurrentTab() {
  const name = activeTab.value
  if (!visibleTabs.value.some((tab) => tab.name === name)) return
  if (isProcessTab.value) {
    await loadProcessList()
    return
  }
  if (name === 'verify' || name === 'pendingAssign' || name === 'rework') {
    await loadDispatcherTasks()
    return
  }
  if (name === 'closing') {
    await loadClosingTasks()
    return
  }
  if (name === 'adminAll') {
    if (!adminDevOptions.value.length) {
      await loadAdminDevOptions()
    }
    await loadAdminAll()
    return
  }
  await loadProcessList()
}

function syncTabToUrl(tabName: MyTaskTabKey) {
  const firstTab = visibleTabs.value[0]?.name
  const isDefault = firstTab === tabName
  const curQueryTab = typeof route.query.tab === 'string' ? route.query.tab : ''
  if (isDefault ? !curQueryTab : curQueryTab === tabName) return

  const nextQuery = { ...route.query }
  if (isDefault) {
    delete nextQuery.tab
  } else {
    nextQuery.tab = tabName
  }
  void router.replace({ path: route.path, query: nextQuery }).catch(() => {})
}

function selectTab(tabName: MyTaskTabKey) {
  if (activeTab.value === tabName) return
  activeTab.value = tabName
  syncTabToUrl(tabName)
  void refreshCurrentTab()
}

// 响应路由 ?tab=... 变化（包含从首页卡片跳转过来）
function applyRouteTab(rawTab: unknown): boolean {
  const want = typeof rawTab === 'string' ? (rawTab as MyTaskTabKey) : ''
  if (!want) {
    if (!visibleTabs.value.some((t) => t.name === activeTab.value)) {
      const next = visibleTabs.value[0]?.name || '0'
      const changed = activeTab.value !== next
      activeTab.value = next
      return changed
    }
    return false
  }
  if (visibleTabs.value.some((t) => t.name === want)) {
    const changed = activeTab.value !== want
    activeTab.value = want
    return changed
  }
  const fallback = visibleTabs.value[0]?.name || '0'
  const changed = activeTab.value !== fallback
  activeTab.value = fallback
  return changed
}

applyRouteTab(route.query.tab)

watch(
  () => route.query.tab,
  (rawTab) => {
    if (applyRouteTab(rawTab)) {
      void refreshCurrentTab()
    }
  },
)

onMounted(() => {
  syncTabToUrl(activeTab.value)
  void refreshCurrentTab()
  if (
    (identityContext.value.canVerify || identityContext.value.canAssignStaff) &&
    !['verify', 'pendingAssign', 'rework'].includes(activeTab.value)
  ) {
    void loadDispatcherTasks()
  }
})

// ==================== 行内操作回调 ====================
function openCompleteModal(row: DevProcessItem) {
  if (!canFinish.value) return
  completeTarget.value = row
  completeOpen.value = true
}

function openVerifyModal(
  proc: DevProcessItem | null,
  pass: boolean,
  task?: DevTaskItem,
) {
  if (!proc || !canVerifyProcess.value) return
  verifyTarget.value = {
    process: proc,
    taskNo: task?.taskNo || proc.taskNo,
    fileName: task?.projectName || proc.fileName,
    initialPass: pass,
  }
  verifyOpen.value = true
}

function openReassignModal(row: ReassignableItem) {
  if (!row.processId) return
  reassignTarget.value = row
  reassignOpen.value = true
}

function openReportModal(row: DevTaskItem) {
  const fileId = row.fileId || row.sourceFileId
  if (!fileId) {
    message.warning('该任务暂无关联需求主文件')
    return
  }
  reportTarget.value = {
    fileId,
    taskId: row.taskId,
    fileName: row.projectName || row.fileNames,
    reqCode: row.reqCode,
  }
  reportOpen.value = true
}

function openReworkModal(row: ReworkableTaskItem) {
  if (!row.taskId && !row.assignId) return
  reworkTarget.value = row
  reworkOpen.value = true
}

function openTerminateModal(row: PendingDispatchItem) {
  if (!row.assignId) return
  terminateTarget.value = row
  terminateOpen.value = true
}

function handleOpenDispatch(row: PendingDispatchItem) {
  handlers.openDispatchPage({
    groupCode: row.groupCode || 'system',
    fileId: hasRealFileId(row.fileId) ? row.fileId || undefined : undefined,
    assignId: row.assignId || undefined,
    taskId: row.taskId || undefined,
    fileName: row.fileName || undefined,
    reqCode: row.reqCode || undefined,
    projectId: row.projectId || undefined,
    projectName: row.projectName || undefined,
    temp: row.temp,
    fileIds: row.fileIds && row.fileIds.length > 1 ? row.fileIds.join(',') : undefined,
  })
}

function handleOpenNoReqDispatch() {
  if (!myGroups.value.length) {
    message.warning('你不在任何可派发的组里，无法建任务')
    return
  }
  handlers.openDispatchPage({
    groupCode: myGroups.value[0]!.groupCode,
    fileName: '（无需求表）',
    noReq: 1,
  })
}

async function handleDownloadFile(row: { fileId?: string | null; fileName?: string }) {
  if (!row.fileId) return
  try {
    await handlers.downloadRequirementFile(row.fileId, row.fileName)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '需求表下载失败')
  }
}

async function handleDownloadAttach(proc: DevProcessItem) {
  try {
    await handlers.downloadProcessAttach(proc)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '附件下载失败')
  }
}

function handleModalMutated(scope: 'process' | 'dispatcher' | 'all') {
  if (scope === 'process' || scope === 'all') {
    void loadProcessList()
  }
  if (
    (scope === 'dispatcher' || scope === 'all') &&
    (identityContext.value.canVerify || identityContext.value.canAssignStaff)
  ) {
    void loadDispatcherTasks()
  }
  if (activeTab.value === 'adminAll') {
    void loadAdminAll()
  }
}

// ==================== 表格列定义与共享渲染辅助 ====================

function renderTaskNoBadge(taskNo?: string | null, fallback = '--') {
  return h(
    'span',
    {
      class:
        'rounded-[5px] bg-[var(--brand-tint-bg)] px-2 py-0.5 font-mono text-[12px] font-semibold text-[var(--brand-primary)]',
    },
    taskNo || fallback,
  )
}

function createReassignActionColumn(): DataTableColumns<ReassignableItem>[number] {
  return {
    title: '操作',
    key: 'actions',
    width: 132,
    align: 'center',
    fixed: 'right',
    render: (row) =>
      h(
        NButton,
        {
          size: 'tiny',
          secondary: true,
          type: 'warning',
          class: 'aura-tbl-btn aura-tbl-btn--warning',
          onClick: () => openReassignModal(row),
        },
        {
          icon: () => h(UserCog, { size: 12 }),
          default: () => '更换人员',
        },
      ),
  }
}

function createReworkActionColumn(): DataTableColumns<ReworkableTaskItem>[number] {
  return {
    title: '操作',
    key: 'actions',
    width: 112,
    align: 'center',
    fixed: 'right',
    render: (row) =>
      h(
        NButton,
        {
          size: 'tiny',
          secondary: true,
          type: 'warning',
          class: 'aura-tbl-btn aura-tbl-btn--warning',
          onClick: () => openReworkModal(row),
        },
        {
          icon: () => h(RotateCcw, { size: 12 }),
          default: () => '返工',
        },
      ),
  }
}

function createAdminTaskColumns(isSystem: boolean): DataTableColumns<DevTaskItem> {
  const cols: DataTableColumns<DevTaskItem> = [
    createIndexColumn<DevTaskItem>(0),
    {
      title: '任务编号',
      key: 'taskNo',
      width: 126,
      align: 'center',
      render: (row) => renderTaskNoBadge(row.taskNo),
    },
    {
      title: '需求',
      key: 'projectName',
      minWidth: 230,
      ellipsis: isSystem ? undefined : { tooltip: true },
      render: (row) =>
        isSystem
          ? h('div', { class: 'flex items-center gap-2 min-w-0' }, [
              h('span', { class: 'truncate font-medium text-[var(--text-primary)]' }, row.projectName || '--'),
              h('span', { class: 'shrink-0 font-mono text-[11px] text-[var(--text-muted)]' }, row.taskNo || ''),
              row.lineType === 'system' && row.projectId
                ? h(NTag, { size: 'tiny', round: true }, { default: () => '项目' })
                : null,
            ])
          : h('span', { class: 'font-medium text-[var(--text-primary)]' }, row.projectName || '--'),
    },
    {
      title: '支线',
      key: 'lineType',
      width: 110,
      align: 'center',
      render: (row) =>
        row.lineType
          ? h(NTag, { size: 'small', round: true }, { default: () => getTaskLineLabel(row.lineType) })
          : h('span', '--'),
    },
  ]

  if (isSystem) {
    cols.push(
      {
        title: '项目类型',
        key: 'projectType',
        width: 88,
        align: 'center',
        render: (row) => h('span', { class: 'text-[var(--text-secondary)]' }, row.projectType || '--'),
      },
      {
        title: '分类',
        key: 'category',
        width: 100,
        align: 'center',
        render: (row) => h('span', { class: 'text-[var(--text-secondary)]' }, getCategoryLabel(row.category)),
      },
    )
  }

  cols.push(
    {
      title: '开发人员',
      key: 'devUser',
      width: 116,
      align: 'center',
      ellipsis: { tooltip: true },
      render: (row) => h('span', { class: 'text-[var(--text-secondary)]' }, getLatestDevText(row)),
    },
    {
      title: '任务状态',
      key: 'taskStatus',
      width: 96,
      align: 'center',
      render: (row) => {
        const meta = getTaskStatusMeta(row.taskStatus)
        return h(NTag, { size: 'small', round: true, type: meta.type }, { default: () => meta.label })
      },
    },
    {
      title: '期望完成时间',
      key: 'expectFinishTime',
      width: 145,
      align: 'center',
      render: (row) =>
        h('span', { class: 'tabular-nums text-[12.5px] text-[var(--text-secondary)]' }, formatDateTime(row.expectFinishTime)),
    },
    {
      title: '操作',
      key: 'actions',
      width: 142,
      align: 'center',
      fixed: 'right',
      render: (row) =>
        h('div', { class: 'flex items-center justify-center gap-1.5' }, [
          h(
            NButton,
            {
              size: 'tiny',
              secondary: true,
              class: 'aura-tbl-btn aura-tbl-btn--neutral',
              onClick: () => handlers.openTaskDetail(row, false),
            },
            { default: () => '详情' },
          ),
          row.taskStatus !== '40'
            ? h(
                NButton,
                {
                  size: 'tiny',
                  secondary: true,
                  type: 'primary',
                  class: 'aura-tbl-btn aura-tbl-btn--primary',
                  onClick: () => handlers.openTaskDetail(row, true),
                },
                {
                  icon: () => h(Pencil, { size: 11 }),
                  default: () => '编辑',
                },
              )
            : null,
        ]),
    },
  )

  return cols
}

// 1. 过程清单列（开发 0/1/2/all & 数据组 dataTodo/dataDone）
const processColumns = computed<DataTableColumns<DevProcessItem>>(() => {
  const cols: DataTableColumns<DevProcessItem> = [
    createIndexColumn<DevProcessItem>(processPager.rowIndexOffset),
    {
      title: '需求名称',
      key: 'fileName',
      minWidth: 220,
      ellipsis: { tooltip: true },
      render: (row) =>
        h('div', { class: 'flex items-center gap-2' }, [
          h(
            'span',
            { class: 'font-medium text-[var(--text-primary)]' },
            row.fileName || '--',
          ),
          isProcessRowOverdue(row)
            ? h(NTag, { size: 'tiny', round: true, type: 'error' }, { default: () => '已超期' })
            : null,
        ]),
    },
  ]

  if (!isDataTab.value) {
    cols.push(
      {
        title: '任务编号',
        key: 'taskNo',
        width: 132,
        align: 'center',
        render: (row) =>
          h(
            'span',
            {
              class:
                'rounded-[5px] bg-[var(--brand-tint-bg)] px-2 py-0.5 font-mono text-[12px] font-semibold text-[var(--brand-primary)]',
            },
            row.taskNo || '---',
          ),
      },
      {
        title: '线路',
        key: 'lineType',
        width: 122,
        align: 'center',
        render: (row) =>
          h(
            NTag,
            { size: 'small', round: true, type: 'primary' },
            { default: () => getLineLabel(row.lineType) },
          ),
      },
      {
        title: '过程',
        key: 'processName',
        minWidth: 195,
        render: (row) =>
          h('div', { class: 'flex flex-wrap items-center gap-1.5' }, [
            h(
              'span',
              { class: 'text-[13px] font-medium text-[var(--text-primary)]' },
              `${row.seqNo}. ${row.processName}`,
            ),
            row.needAttach === '1'
              ? h(
                  NTag,
                  { size: 'tiny', round: true, type: 'warning' },
                  { default: () => '需附件' },
                )
              : null,
          ]),
      },
      {
        title: '期望完成时间',
        key: 'expectFinishTime',
        width: 150,
        align: 'center',
        render: (row) => {
          const overdue = isProcessRowOverdue(row)
          return h(
            'span',
            {
              class: `tabular-nums text-[12.5px] ${
                overdue
                  ? 'font-semibold text-[var(--status-danger-text)]'
                  : 'text-[var(--text-secondary)]'
              }`,
            },
            formatDateTime(row.expectFinishTime),
          )
        },
      },
    )

    if (activeTab.value !== '0') {
      cols.push({
        title: '实际完成时间',
        key: 'devFinishTime',
        width: 150,
        align: 'center',
        render: (row) =>
          h(
            'span',
            { class: 'tabular-nums text-[12.5px] text-[var(--text-secondary)]' },
            formatDateTime(row.devFinishTime),
          ),
      })
    }
  }

  cols.push(
    {
      title: '状态',
      key: 'status',
      width: 100,
      align: 'center',
      render: (row) => {
        const meta = getProcessStatusMeta(row.status, row)
        return h(NTag, { size: 'small', round: true, type: meta.type }, { default: () => meta.label })
      },
    },
    {
      title: '说明 / 意见',
      key: 'remark',
      minWidth: 280,
      render: (row) => {
        if (row.status === '0' && row.verifyRemark) {
          return h('div', { class: 'flex items-start gap-1.5 text-[12.5px]' }, [
            h(NTag, { size: 'tiny', round: true, type: 'error' }, { default: () => '退回意见' }),
            h('span', { class: 'text-[var(--status-danger-text)]' }, row.verifyRemark),
          ])
        }
        const text =
          row.status === '2' && row.verifyRemark
            ? row.verifyRemark
            : row.devRemark || '--'
        return h('span', { class: 'text-[12.5px] text-[var(--text-secondary)]' }, text)
      },
    },
    {
      title: '操作',
      key: 'actions',
      width: 184,
      align: 'center',
      fixed: 'right',
      render: (row) =>
        h('div', { class: 'flex items-center justify-center gap-1.5' }, [
          row.status === '0' && canFinish.value
            ? h(
                NButton,
                {
                  size: 'tiny',
                  secondary: true,
                  type: 'success',
                  class: 'aura-tbl-btn aura-tbl-btn--success',
                  onClick: () => openCompleteModal(row),
                },
                {
                  icon: () => h(CheckCircle2, { size: 12 }),
                  default: () => '完成',
                },
              )
            : row.status === '1'
              ? h(
                  NTag,
                  { size: 'small', round: true, type: 'info' },
                  { default: () => '等待验收' },
                )
              : h(
                  NTag,
                  { size: 'small', round: true, type: 'success' },
                  { default: () => '已完成' },
                ),
          !isDataTab.value && row.taskId
            ? h(
                NButton,
                {
                  size: 'tiny',
                  secondary: true,
                  class: 'aura-tbl-btn aura-tbl-btn--neutral',
                  onClick: () => handlers.openTaskDetail({ taskId: row.taskId }),
                },
                { default: () => '详情' },
              )
            : null,
        ]),
    },
  )

  return cols
})

// 2. 待我验收 · 系统组
const verifySystemColumns = computed<DataTableColumns<DevTaskItem>>(() => [
  createIndexColumn<DevTaskItem>(verifySystemPager.rowIndexOffset),
  {
    title: '任务编号',
    key: 'taskNo',
    width: 132,
    align: 'center',
    render: (row) =>
      h(
        'span',
        {
          class:
            'rounded-[5px] bg-[var(--brand-tint-bg)] px-2 py-0.5 font-mono text-[12px] font-semibold text-[var(--brand-primary)]',
        },
        row.taskNo || '--',
      ),
  },
  {
    title: '项目',
    key: 'projectName',
    minWidth: 220,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('span', { class: 'font-medium text-[var(--text-primary)]' }, row.projectName || '--'),
  },
  {
    title: '支线',
    key: 'lineType',
    width: 112,
    align: 'center',
    render: (row) =>
      row.lineType
        ? h(
            NTag,
            { size: 'small', round: true, type: 'success' },
            { default: () => getLineLabel(row.lineType) },
          )
        : h('span', '--'),
  },
  {
    title: '需求表数',
    key: 'fileCount',
    width: 96,
    align: 'center',
    render: (row) =>
      h('span', { class: 'tabular-nums text-[var(--text-secondary)]' }, row.fileCount ?? '--'),
  },
  {
    title: '开发人员',
    key: 'devNames',
    width: 150,
    align: 'center',
    ellipsis: { tooltip: true },
    render: (row) => h('span', { class: 'text-[var(--text-secondary)]' }, row.devNames || '--'),
  },
  {
    title: '状态',
    key: 'status',
    width: 100,
    align: 'center',
    render: () =>
      h(NTag, { size: 'small', round: true, type: 'warning' }, { default: () => '待验收' }),
  },
  {
    title: '操作',
    key: 'actions',
    width: 222,
    align: 'center',
    fixed: 'right',
    render: (row) => {
      const proc = getVerifiableProcess(row)
      return h('div', { class: 'flex items-center justify-center gap-1.5' }, [
        proc && canVerifyProcess.value
          ? h(
              NButton,
              {
                size: 'tiny',
                secondary: true,
                type: 'success',
                class: 'aura-tbl-btn aura-tbl-btn--success',
                onClick: () => openVerifyModal(proc, true, row),
              },
              { default: () => '通过' },
            )
          : null,
        proc && canVerifyProcess.value
          ? h(
              NButton,
              {
                size: 'tiny',
                secondary: true,
                type: 'warning',
                class: 'aura-tbl-btn aura-tbl-btn--warning',
                onClick: () => openVerifyModal(proc, false, row),
              },
              { default: () => '退回' },
            )
          : null,
        h(
          NButton,
          {
            size: 'tiny',
            secondary: true,
            class: 'aura-tbl-btn aura-tbl-btn--neutral',
            onClick: () => openReportModal(row),
          },
          { default: () => '汇总' },
        ),
      ])
    },
  },
])

// 3. 待我验收 · 工业化组（含展开工序明细子表）
const verifyIndustrialColumns = computed<DataTableColumns<DevTaskItem>>(() => [
  {
    type: 'expand',
    expandable: () => true,
    renderExpand: (row) => {
      const procs = row.processes || []
      const subCols: DataTableColumns<DevProcessItem> = [
        createIndexColumn<DevProcessItem>(0),
        {
          title: '过程',
          key: 'processName',
          minWidth: 170,
          render: (s) =>
            h('span', { class: 'font-medium text-[var(--text-primary)]' }, `${s.seqNo}. ${s.processName}`),
        },
        {
          title: '支线',
          key: 'lineType',
          width: 120,
          align: 'center',
          render: (s) =>
            s.lineType
              ? h(NTag, { size: 'tiny', round: true }, { default: () => getLineLabel(s.lineType) })
              : h('span', '--'),
        },
        {
          title: '提交人',
          key: 'devUserName',
          width: 110,
          align: 'center',
          render: (s) =>
            h('span', { class: 'text-[var(--text-secondary)]' }, s.devUserNickName || s.devUserName || '--'),
        },
        {
          title: '完成时间',
          key: 'devFinishTime',
          width: 145,
          align: 'center',
          render: (s) =>
            h('span', { class: 'tabular-nums text-[12px] text-[var(--text-secondary)]' }, formatDateTime(s.devFinishTime)),
        },
        {
          title: '开发说明',
          key: 'devRemark',
          minWidth: 240,
          render: (s) =>
            h('div', { class: 'flex flex-wrap items-center gap-2' }, [
              h('span', { class: 'text-[12.5px] text-[var(--text-secondary)]' }, s.devRemark || '--'),
              s.hasAttach
                ? h(
                    NButton,
                    {
                      size: 'tiny',
                      secondary: true,
                      type: 'primary',
                      class: 'aura-tbl-btn aura-tbl-btn--primary',
                      onClick: () => void handleDownloadAttach(s),
                    },
                    {
                      icon: () => h(Download, { size: 11 }),
                      default: () => s.attachName || '附件',
                    },
                  )
                : null,
            ]),
        },
        {
          title: '状态',
          key: 'status',
          width: 96,
          align: 'center',
          render: (s) => {
            const meta = getProcessStatusMeta(s.status, s)
            return h(NTag, { size: 'tiny', round: true, type: meta.type }, { default: () => meta.label })
          },
        },
        {
          title: '操作',
          key: 'actions',
          width: 156,
          align: 'center',
          render: (s) =>
            s.status === '1' && canVerifyProcess.value
              ? h('div', { class: 'flex items-center justify-center gap-1.5' }, [
                  h(
                    NButton,
                    {
                      size: 'tiny',
                      secondary: true,
                      type: 'success',
                      class: 'aura-tbl-btn aura-tbl-btn--success',
                      onClick: () => openVerifyModal(s, true, row),
                    },
                    { default: () => '通过' },
                  ),
                  h(
                    NButton,
                    {
                      size: 'tiny',
                      secondary: true,
                      type: 'warning',
                      class: 'aura-tbl-btn aura-tbl-btn--warning',
                      onClick: () => openVerifyModal(s, false, row),
                    },
                    { default: () => '退回' },
                  ),
                ])
              : h('span', { class: 'text-[var(--text-muted)]' }, '--'),
        },
      ]

      return h(
        'div',
        {
          class:
            'rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3',
        },
        [
          h(NDataTable, {
            size: 'small',
            striped: true,
            bordered: false,
            columns: subCols,
            data: procs,
            rowKey: (p: DevProcessItem) => p.processId,
          }),
        ],
      )
    },
  },
  createIndexColumn<DevTaskItem>(verifyIndustrialPager.rowIndexOffset),
  {
    title: '任务编号',
    key: 'taskNo',
    width: 132,
    align: 'center',
    render: (row) =>
      h(
        'span',
        {
          class:
            'rounded-[5px] bg-[var(--brand-tint-bg)] px-2 py-0.5 font-mono text-[12px] font-semibold text-[var(--brand-primary)]',
        },
        row.taskNo || '--',
      ),
  },
  {
    title: '需求',
    key: 'projectName',
    minWidth: 200,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('div', { class: 'flex items-center gap-1.5' }, [
        h('span', { class: 'font-medium text-[var(--text-primary)]' }, row.projectName || '--'),
        row.lineType === 'system' && row.projectId
          ? h(NTag, { size: 'tiny', round: true }, { default: () => '项目' })
          : null,
      ]),
  },
  {
    title: '支线',
    key: 'lineType',
    width: 120,
    align: 'center',
    render: (row) =>
      row.lineType
        ? h(
            NTag,
            { size: 'small', round: true, type: 'success' },
            { default: () => getLineLabel(row.lineType) },
          )
        : h('span', '--'),
  },
  {
    title: '开发人员',
    key: 'developUserName',
    width: 120,
    align: 'center',
    render: (row) =>
      h(
        'span',
        { class: 'text-[var(--text-secondary)]' },
        row.developUserNickName || row.developUserName || '--',
      ),
  },
  {
    title: '待验收提交时间',
    key: 'devFinishTime',
    width: 150,
    align: 'center',
    render: (row) => {
      const pending = getVerifiableProcess(row)
      return h(
        'span',
        { class: 'tabular-nums text-[12.5px] text-[var(--text-secondary)]' },
        formatDateTime(pending?.devFinishTime),
      )
    },
  },
  {
    title: '操作',
    key: 'actions',
    width: 228,
    align: 'center',
    fixed: 'right',
    render: (row) => {
      const proc = getVerifiableProcess(row)
      return h('div', { class: 'flex items-center justify-center gap-1.5' }, [
        h(
          NButton,
          {
            size: 'tiny',
            secondary: true,
            class: 'aura-tbl-btn aura-tbl-btn--neutral',
            onClick: () => openReportModal(row),
          },
          { default: () => '汇总' },
        ),
        ...(row.lineType === 'system' && proc && canVerifyProcess.value
          ? [
              h(
                NButton,
                {
                  size: 'tiny',
                  secondary: true,
                  type: 'success',
                  class: 'aura-tbl-btn aura-tbl-btn--success',
                  onClick: () => openVerifyModal(proc, true, row),
                },
                { default: () => '通过' },
              ),
              h(
                NButton,
                {
                  size: 'tiny',
                  secondary: true,
                  type: 'warning',
                  class: 'aura-tbl-btn aura-tbl-btn--warning',
                  onClick: () => openVerifyModal(proc, false, row),
                },
                { default: () => '退回' },
              ),
            ]
          : []),
      ])
    },
  },
])

// 4. 待分派 · 系统组 / 工业化组 / 数据组
function createPendingAssignColumns(
  isSystem: boolean,
  showAction: boolean,
  indexOffset: MaybeRefOrGetter<number>,
): DataTableColumns<PendingDispatchItem> {
  const cols: DataTableColumns<PendingDispatchItem> = [
    createIndexColumn<PendingDispatchItem>(indexOffset),
    {
      title: isSystem ? '需求表' : '需求名称',
      key: 'fileName',
      minWidth: 230,
      ellipsis: { tooltip: true },
      render: (row) => {
        const canDown = isSystem ? Boolean(row.fileId) : hasRealFileId(row.fileId)
        return canDown
          ? h(
              'button',
              {
                type: 'button',
                class:
                  'cursor-pointer text-left font-medium text-[var(--brand-primary)] hover:underline',
                onClick: () => void handleDownloadFile(row),
              },
              row.fileName || '--',
            )
          : h('span', { class: 'text-[var(--text-primary)]' }, row.fileName || '--')
      },
    },
    {
      title: '需求编号',
      key: 'reqCode',
      width: 155,
      align: 'center',
      render: (row) =>
        h(
          'span',
          { class: 'font-mono text-[12px] text-[var(--text-secondary)]' },
          row.reqCode || '---',
        ),
    },
    {
      title: '存放路径',
      key: 'currentPath',
      minWidth: 190,
      ellipsis: { tooltip: true },
      render: (row) =>
        h(
          'span',
          { class: 'font-mono text-[12px] text-[var(--text-muted)]' },
          row.currentPath || '--',
        ),
    },
    {
      title: '审核派发人',
      key: 'assignByName',
      width: 120,
      align: 'center',
      render: (row) =>
        h('span', { class: 'text-[var(--text-secondary)]' }, row.assignByName || '--'),
    },
  ]

  if (showAction) {
    cols.push({
      title: '操作',
      key: 'actions',
      width: 204,
      align: 'center',
      fixed: 'right',
      render: (row) =>
        h('div', { class: 'flex items-center justify-center gap-1.5' }, [
          h(
            NButton,
            {
              size: 'tiny',
              secondary: true,
              type: 'success',
              class: 'aura-tbl-btn aura-tbl-btn--success',
              onClick: () => handleOpenDispatch(row),
            },
            { default: () => '逐工序派人' },
          ),
          h(
            NButton,
            {
              size: 'tiny',
              secondary: true,
              type: 'error',
              class: 'aura-tbl-btn aura-tbl-btn--danger',
              onClick: () => openTerminateModal(row),
            },
            { default: () => '终止' },
          ),
        ]),
    })
  }
  return cols
}

const pendingSystemColumns = computed(() =>
  createPendingAssignColumns(true, true, pendingSystemPager.rowIndexOffset),
)
const pendingIndustrialColumns = computed(() =>
  createPendingAssignColumns(false, true, pendingIndustrialPager.rowIndexOffset),
)
const pendingDataColumns = computed(() =>
  createPendingAssignColumns(false, false, pendingDataPager.rowIndexOffset),
)

// 5. 已派人（可更换开发人员）
const reassignSystemColumns = computed<DataTableColumns<ReassignableItem>>(() => [
  createIndexColumn<ReassignableItem>(reassignSystemPager.rowIndexOffset),
  {
    title: '任务编号',
    key: 'taskNo',
    width: 132,
    align: 'center',
    render: (row) => renderTaskNoBadge(row.taskNo),
  },
  {
    title: '项目',
    key: 'projectName',
    minWidth: 220,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('span', { class: 'font-medium text-[var(--text-primary)]' }, row.projectName || row.fileName || '--'),
  },
  {
    title: '支线',
    key: 'lineType',
    width: 120,
    align: 'center',
    render: (row) =>
      row.lineType
        ? h(NTag, { size: 'small', round: true }, { default: () => getLineLabel(row.lineType) })
        : h('span', '--'),
  },
  {
    title: '需求表数',
    key: 'taskFileCount',
    width: 96,
    align: 'center',
    render: (row) =>
      h('span', { class: 'tabular-nums text-[var(--text-secondary)]' }, row.taskFileCount ?? '--'),
  },
  {
    title: '当前开发人员',
    key: 'devUser',
    width: 170,
    align: 'center',
    ellipsis: { tooltip: true },
    render: (row) =>
      h('span', { class: 'text-[var(--text-secondary)]' }, row.devUserNickName || row.devUserName || '--'),
  },
  createReassignActionColumn(),
])

const reassignIndustrialColumns = computed<DataTableColumns<ReassignableItem>>(() => [
  createIndexColumn<ReassignableItem>(reassignIndustrialPager.rowIndexOffset),
  {
    title: '需求名称',
    key: 'fileName',
    minWidth: 210,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('span', { class: 'font-medium text-[var(--text-primary)]' }, row.fileName || '--'),
  },
  {
    title: '需求编号',
    key: 'reqCode',
    width: 155,
    align: 'center',
    render: (row) =>
      h('span', { class: 'font-mono text-[12px] text-[var(--text-secondary)]' }, row.reqCode || '---'),
  },
  {
    title: '支线',
    key: 'lineType',
    width: 124,
    align: 'center',
    render: (row) =>
      h(NTag, { size: 'small', round: true }, { default: () => getLineLabel(row.lineType) }),
  },
  {
    title: '工序',
    key: 'processName',
    minWidth: 160,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('span', { class: 'text-[var(--text-secondary)]' }, row.processName || '--'),
  },
  {
    title: '当前开发人员',
    key: 'devUser',
    width: 140,
    align: 'center',
    render: (row) =>
      h('span', { class: 'text-[var(--text-secondary)]' }, row.devUserNickName || row.devUserName || '--'),
  },
  createReassignActionColumn(),
])

// 6. 临时派单（返工）
const reworkSystemColumns = computed<DataTableColumns<ReworkableTaskItem>>(() => [
  createIndexColumn<ReworkableTaskItem>(reworkSystemPager.rowIndexOffset),
  {
    title: '任务名称',
    key: 'projectName',
    minWidth: 250,
    ellipsis: { tooltip: true },
    render: (row) =>
      h(
        'span',
        { class: 'font-medium text-[var(--text-primary)]' },
        row.projectName || row.fileName || row.taskNo || '--',
      ),
  },
  {
    title: '任务编号',
    key: 'taskNo',
    width: 145,
    align: 'center',
    render: (row) => renderTaskNoBadge(row.taskNo),
  },
  {
    title: '需求表数',
    key: 'taskFileCount',
    width: 100,
    align: 'center',
    render: (row) =>
      h('span', { class: 'tabular-nums text-[var(--text-secondary)]' }, row.taskFileCount ?? '--'),
  },
  {
    title: '当前开发人员',
    key: 'devUser',
    width: 155,
    align: 'center',
    render: (row) =>
      h('span', { class: 'text-[var(--text-secondary)]' }, row.devUserNickName || row.devUserName || '--'),
  },
  createReworkActionColumn(),
])

const reworkIndustrialColumns = computed<DataTableColumns<ReworkableTaskItem>>(() => [
  createIndexColumn<ReworkableTaskItem>(reworkIndustrialPager.rowIndexOffset),
  {
    title: '需求表名称',
    key: 'fileNames',
    minWidth: 280,
    ellipsis: { tooltip: true },
    render: (row) =>
      h(
        'span',
        { class: 'font-medium text-[var(--text-primary)]' },
        row.fileNames || row.fileName || row.taskNo || '--',
      ),
  },
  {
    title: '任务编号',
    key: 'taskNo',
    width: 145,
    align: 'center',
    render: (row) => renderTaskNoBadge(row.taskNo),
  },
  {
    title: '支线',
    key: 'lineType',
    width: 125,
    align: 'center',
    render: (row) =>
      h(NTag, { size: 'small', round: true }, { default: () => getLineLabel(row.lineType) }),
  },
  {
    title: '当前开发人员',
    key: 'devUser',
    width: 150,
    align: 'center',
    render: (row) =>
      h('span', { class: 'text-[var(--text-secondary)]' }, row.devUserNickName || row.devUserName || '--'),
  },
  createReworkActionColumn(),
])

// 7. 本组任务（adminAll）
const adminSystemColumns = computed(() => createAdminTaskColumns(true))
const adminIndustrialColumns = computed(() => createAdminTaskColumns(false))

const adminDataProcColumns = computed<DataTableColumns<DevProcessItem>>(() => [
  createIndexColumn<DevProcessItem>(adminDataProcPager.rowIndexOffset),
  {
    title: '需求',
    key: 'fileName',
    minWidth: 240,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('span', { class: 'font-medium text-[var(--text-primary)]' }, row.fileName || '--'),
  },
  {
    title: '工序',
    key: 'processName',
    minWidth: 180,
    render: (row) =>
      h('span', { class: 'text-[var(--text-secondary)]' }, `${row.seqNo}. ${row.processName}`),
  },
  {
    title: '状态',
    key: 'status',
    width: 100,
    align: 'center',
    render: (row) => {
      const meta = getProcessStatusMeta(row.status, row)
      return h(NTag, { size: 'small', round: true, type: meta.type }, { default: () => meta.label })
    },
  },
  {
    title: '开发人员',
    key: 'devUserName',
    width: 130,
    align: 'center',
    render: (row) =>
      h('span', { class: 'text-[var(--text-secondary)]' }, formatDevLabel(row.devUserName, row.devUserNickName)),
  },
  {
    title: '开发完成时间',
    key: 'devFinishTime',
    width: 150,
    align: 'center',
    render: (row) =>
      h('span', { class: 'tabular-nums text-[12.5px] text-[var(--text-secondary)]' }, formatDateTime(row.devFinishTime)),
  },
])

// 8. 待结单（保留视图）
const closingColumns = computed<DataTableColumns<DevTaskItem>>(() => [
  createIndexColumn<DevTaskItem>(closingPager.rowIndexOffset),
  {
    title: '任务编号',
    key: 'taskNo',
    width: 132,
    align: 'center',
    render: (row) =>
      h(
        'span',
        {
          class:
            'rounded-[5px] bg-[var(--brand-tint-bg)] px-2 py-0.5 font-mono text-[12px] font-semibold text-[var(--brand-primary)]',
        },
        row.taskNo || '--',
      ),
  },
  {
    title: '需求',
    key: 'projectName',
    minWidth: 210,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('div', { class: 'flex items-center gap-1.5' }, [
        h('span', { class: 'font-medium text-[var(--text-primary)]' }, row.projectName || '--'),
        row.lineType === 'system' && row.projectId
          ? h(NTag, { size: 'tiny', round: true }, { default: () => '项目' })
          : null,
      ]),
  },
  {
    title: '稿号',
    key: 'orderNo',
    width: 130,
    render: (row) => h('span', { class: 'font-mono text-[12px] text-[var(--text-secondary)]' }, row.orderNo || '--'),
  },
  {
    title: '支线',
    key: 'lineType',
    width: 120,
    align: 'center',
    render: (row) =>
      row.lineType
        ? h(NTag, { size: 'small', round: true }, { default: () => getLineLabel(row.lineType) })
        : h('span', '--'),
  },
  {
    title: '开发人员',
    key: 'devUser',
    width: 120,
    align: 'center',
    render: (row) =>
      h('span', { class: 'text-[var(--text-secondary)]' }, row.developUserNickName || row.developUserName || '--'),
  },
  {
    title: '期望完成时间',
    key: 'expectFinishTime',
    width: 150,
    align: 'center',
    render: (row) => {
      const overdue = isExpectTimeOverdue(row.expectFinishTime, row.taskStatus)
      return h(
        'span',
        {
          class: `tabular-nums text-[12.5px] ${
            overdue ? 'font-semibold text-[var(--status-danger-text)]' : 'text-[var(--text-secondary)]'
          }`,
        },
        formatDateTime(row.expectFinishTime),
      )
    },
  },
  {
    title: '实际完成时间',
    key: 'realFinishTime',
    width: 150,
    align: 'center',
    render: (row) =>
      h('span', { class: 'tabular-nums text-[12.5px] text-[var(--text-secondary)]' }, formatDateTime(row.realFinishTime)),
  },
  {
    title: '状态',
    key: 'taskStatus',
    width: 100,
    align: 'center',
    render: (row) =>
      h(
        NTag,
        { size: 'small', round: true, type: row.taskStatus === '30' ? 'warning' : 'info' },
        { default: () => (row.taskStatus === '30' ? '待结单' : '进行中') },
      ),
  },
  {
    title: '执行备注',
    key: 'workerRemark',
    minWidth: 260,
    render: (row) => h('span', { class: 'text-[12.5px] text-[var(--text-secondary)]' }, row.workerRemark || '--'),
  },
])
</script>

<template>
  <div class="space-y-4">
    <!-- 页签导航 -->
    <section class="aura-card space-y-3.5 p-4">
      <!-- Header Row -->
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--border-hairline)] pb-3">
        <div class="flex min-w-0 items-center gap-3">
          <div
            class="flex h-10 w-10 shrink-0 items-center justify-center rounded-[11px] bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]"
          >
            <component :is="TAB_ICON_MAP[activeTab] || ListTodo" :size="19" />
          </div>
          <div class="min-w-0 space-y-0.5">
            <div class="flex flex-wrap items-center gap-2">
              <h2 class="text-[15.5px] font-semibold tracking-tight text-[var(--text-primary)]">
                {{ currentTabMeta?.label || '我的任务' }}
              </h2>
            </div>
            <p class="truncate text-[12px] text-[var(--text-muted)]">
              {{ currentTabMeta?.description || '处理本人开发工序、派发分派、一级验收与返工任务' }}
            </p>
          </div>
        </div>

        <div class="flex shrink-0 flex-wrap items-center gap-2">
          <n-button size="small" secondary type="primary" @click="refreshCurrentTab">
            <template #icon>
              <RefreshCw :size="13" />
            </template>
            刷新
          </n-button>
        </div>
      </div>

      <!-- Unified Tab Navigation Strip -->
      <nav aria-label="任务页签切换" class="flex flex-wrap items-center gap-1.5">
        <button
          v-for="tab in visibleTabs"
          :key="tab.name"
          type="button"
          class="aura-btn inline-flex cursor-pointer items-center gap-2 rounded-[9px] border px-3.5 py-1.5 text-[13px] font-medium"
          :class="
            activeTab === tab.name
              ? 'border-[var(--brand-tint-border)] bg-[var(--brand-primary)] text-white shadow-[0_6px_16px_-6px_rgba(109,40,217,0.45)]'
              : 'border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] text-[var(--text-secondary)] hover:bg-[var(--surface-hover)] hover:text-[var(--text-primary)]'
          "
          @click="selectTab(tab.name)"
        >
          <component :is="TAB_ICON_MAP[tab.name]" :size="14" />
          <span>{{ tab.label }}</span>
          <span
            v-if="tabBadgeCounts[tab.name] !== undefined"
            class="inline-flex min-w-[18px] items-center justify-center rounded-full px-1.5 py-0.2 text-[11px] font-semibold tabular-nums"
            :class="
              activeTab === tab.name
                ? 'bg-white/22 text-white'
                : 'bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]'
            "
          >
            {{ tabBadgeCounts[tab.name] }}
          </span>
        </button>
      </nav>
    </section>

    <!-- ==================== TAB VIEW 1: 待我验收 (verify) ==================== -->
    <template v-if="activeTab === 'verify'">
      <section class="aura-card flex flex-wrap items-center justify-between gap-3 p-4">
        <div class="flex flex-wrap items-center gap-2">
          <n-input
            v-model:value="curKeyword"
            clearable
            placeholder="输入需求名称过滤待验收任务..."
            class="w-full sm:w-[280px]"
          >
            <template #prefix>
              <Search :size="14" class="text-[var(--text-muted)]" />
            </template>
          </n-input>
          <n-button v-if="curKeyword" size="small" quaternary @click="curKeyword = ''">
            清空
          </n-button>
        </div>

        <div class="flex items-center gap-2 text-[12.5px]">
          <span class="text-[var(--text-muted)]">当前待验收</span>
          <n-tag size="small" :bordered="false" type="success">
            {{ upperVerifyDisplayCount }} 个任务
          </n-tag>
        </div>
      </section>

      <!-- 系统组验收台账 -->
      <section v-if="filteredVerifySystemTasks.length" class="aura-card overflow-hidden">
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <ShieldCheck :size="16" class="text-[var(--brand-primary)]" />
            <span>系统组 · 任务级验收</span>
            <n-tag size="tiny" :bordered="false" type="primary">
              {{ filteredVerifySystemTasks.length }} 个任务
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">全部工序验收通过后由后端自动结单</span>
        </div>

        <n-data-table
          striped
          :loading="upperVerifyLoading"
          :columns="verifySystemColumns"
          :data="verifySystemPager.pagedItems.value"
          :bordered="false"
          :row-key="(r: DevTaskItem) => r.taskId"
          :scroll-x="1020"
        />

        <TablePagination
          v-model:page="verifySystemPager.page.value"
          v-model:page-size="verifySystemPager.pageSize.value"
          :total="verifySystemPager.total.value"
        />
      </section>

      <!-- 工业化组验收台账（支持展开工序明细） -->
      <section v-if="filteredVerifyIndustrialTasks.length" class="aura-card overflow-hidden">
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <ClipboardCheck :size="16" class="text-[var(--brand-primary)]" />
            <span>工业化组 · 展开工序明细逐道验收</span>
            <n-tag size="tiny" :bordered="false" type="primary">
              {{ filteredVerifyIndustrialTasks.length }} 个任务
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">点击左侧箭头展开四道串行工序详情</span>
        </div>

        <n-data-table
          striped
          :loading="upperVerifyLoading"
          :columns="verifyIndustrialColumns"
          :data="verifyIndustrialPager.pagedItems.value"
          :bordered="false"
          :row-key="(r: DevTaskItem) => r.taskId"
          :scroll-x="1100"
        />

        <TablePagination
          v-model:page="verifyIndustrialPager.page.value"
          v-model:page-size="verifyIndustrialPager.pageSize.value"
          :total="verifyIndustrialPager.total.value"
        />
      </section>

      <section
        v-if="!verifyLoading && !upperVerifyLoading && !upperVerifyDisplayCount"
        class="aura-card py-14"
      >
        <n-empty description="当前没有待处理的验收任务" />
      </section>
    </template>

    <!-- ==================== TAB VIEW 2: 过程清单 (0 / 1 / 2 / all / dataTodo / dataDone) ==================== -->
    <template v-else-if="isProcessTab">
      <section class="aura-card overflow-hidden">
        <div
          class="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--border-hairline)] px-5 py-3.5"
        >
          <div class="flex flex-wrap items-center gap-2">
            <n-input
              v-model:value="curKeyword"
              clearable
              placeholder="输入需求名称过滤当前列表..."
              class="w-full sm:w-[280px]"
            >
              <template #prefix>
                <Search :size="14" class="text-[var(--text-muted)]" />
              </template>
            </n-input>
            <n-button v-if="curKeyword" size="small" quaternary @click="curKeyword = ''">
              清空
            </n-button>
            <span
              class="rounded-full bg-[var(--brand-tint-bg)] px-2.5 py-0.5 text-[11.5px] font-medium text-[var(--brand-primary)] tabular-nums"
            >
              共 {{ sortedProcessRows.length }} 条
            </span>
          </div>

          <div
            v-if="activeTab === '0'"
            class="flex items-center gap-1.5 text-[12px] text-[var(--text-muted)]"
          >
            <AlertCircle :size="13.5" class="text-[var(--status-danger-text)]" />
            <span>已按期望完成时间升序排列，超期任务自动标红提醒</span>
          </div>
          <div
            v-else-if="isDataTab"
            class="flex items-center gap-1.5 text-[12px] text-[var(--text-muted)]"
          >
            <Inbox :size="13.5" class="text-[var(--brand-primary)]" />
            <span>数据组自助模式：点击「完成」可下载需求表并直接结单</span>
          </div>
        </div>

        <n-data-table
          striped
          :loading="processLoading"
          :columns="processColumns"
          :data="processPager.pagedItems.value"
          :bordered="false"
          :row-key="(r: DevProcessItem) => r.processId"
          :row-props="
            (r: DevProcessItem) => ({
              class: isProcessRowOverdue(r) ? 'mytask-row-overdue' : '',
            })
          "
          :scroll-x="isDataTab ? 880 : 1340"
        >
          <template #empty>
            <div class="py-12">
              <n-empty
                :description="curKeyword ? `未找到包含“${curKeyword}”的工序` : '当前没有需要处理的任务'"
              >
                <template v-if="curKeyword" #extra>
                  <n-button size="small" secondary type="primary" @click="curKeyword = ''">
                    清除筛选条件
                  </n-button>
                </template>
              </n-empty>
            </div>
          </template>
        </n-data-table>

        <TablePagination
          v-model:page="processPager.page.value"
          v-model:page-size="processPager.pageSize.value"
          :total="processPager.total.value"
        />
      </section>
    </template>

    <!-- ==================== TAB VIEW 3: 待分派 (pendingAssign) ==================== -->
    <template v-else-if="activeTab === 'pendingAssign'">
      <section class="aura-card flex flex-wrap items-center justify-between gap-3 p-4">
        <div class="flex flex-wrap items-center gap-2">
          <n-input
            v-model:value="curKeyword"
            clearable
            placeholder="输入需求名称或任务编号过滤..."
            class="w-full sm:w-[280px]"
          >
            <template #prefix>
              <Search :size="14" class="text-[var(--text-muted)]" />
            </template>
          </n-input>
          <n-button v-if="curKeyword" size="small" quaternary @click="curKeyword = ''">
            清空
          </n-button>
        </div>

        <div class="flex flex-wrap items-center gap-2 text-[12px]">
          <n-tag size="small" :bordered="false" type="primary">
            待派发 {{ totalPendingAssignCount }} 条
          </n-tag>
          <n-tag size="small" :bordered="false" type="warning">
            可更换人员 {{ reassignableDisplayCount }} 条
          </n-tag>
        </div>
      </section>

      <!-- 待派发 · 系统组 -->
      <section v-if="filteredPendingSystemRows.length" class="aura-card overflow-hidden">
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <Send :size="15" class="text-[var(--brand-primary)]" />
            <span>待派发 · 系统组</span>
            <n-tag size="tiny" :bordered="false" type="success">
              {{ filteredPendingSystemRows.length }} 条
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">点击需求表名称即可直接下载</span>
        </div>
        <n-data-table
          striped
          :loading="dispatchLoading"
          :columns="pendingSystemColumns"
          :data="pendingSystemPager.pagedItems.value"
          :bordered="false"
          :row-key="(r: PendingDispatchItem) => r.assignId"
          :scroll-x="980"
        />

        <TablePagination
          v-model:page="pendingSystemPager.page.value"
          v-model:page-size="pendingSystemPager.pageSize.value"
          :total="pendingSystemPager.total.value"
        />
      </section>

      <!-- 待派发 · 工业化组 / 数据组 -->
      <section v-for="blk in pendingAssignBlocks" :key="blk.key" class="aura-card overflow-hidden">
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <component :is="blk.showAction ? Send : Eye" :size="15" class="text-[var(--brand-primary)]" />
            <span>待派发 · {{ blk.title }}</span>
            <n-tag size="tiny" :bordered="false" type="success">{{ blk.rows.length }} 条</n-tag>
          </div>
          <span v-if="!blk.showAction" class="text-[12px] text-[var(--text-muted)]">
            数据组由成员自助接单完成，此处仅监看
          </span>
        </div>
        <n-data-table
          striped
          :loading="dispatchLoading"
          :columns="blk.showAction ? pendingIndustrialColumns : pendingDataColumns"
          :data="blk.pager.pagedItems.value"
          :bordered="false"
          :row-key="(r: PendingDispatchItem) => r.assignId"
          :scroll-x="blk.showAction ? 980 : 820"
        />

        <TablePagination
          v-model:page="blk.pager.page.value"
          v-model:page-size="blk.pager.pageSize.value"
          :total="blk.pager.total.value"
        />
      </section>

      <section
        v-if="!dispatchLoading && !filteredPendingSystemRows.length && !pendingAssignBlocks.length"
        class="aura-card py-10"
      >
        <n-empty description="当前没有待派发的需求" />
      </section>

      <!-- 已派人（可更换开发人员） -->
      <section class="aura-card space-y-4 p-4">
        <div class="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-hairline)] pb-3">
          <div class="flex items-center gap-2">
            <UserCog :size="16" class="text-[var(--brand-primary)]" />
            <h3 class="text-[14px] font-semibold text-[var(--text-primary)]">
              已派人（可更换开发人员）
            </h3>
            <n-tag size="tiny" :bordered="false" type="info">
              {{ reassignableDisplayCount }} 条
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">
            仅列出仍有未开始过程且尚未验收的线路；已提交工序保留在原人员名下
          </span>
        </div>

        <div v-if="filteredReassignSystemRows.length" class="space-y-2">
          <div class="text-[12.5px] font-semibold text-[var(--text-secondary)]">
            系统组（按任务整批换人）
          </div>
          <div class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
            <n-data-table
              striped
              :loading="dispatcherLoading"
              :columns="reassignSystemColumns"
              :data="reassignSystemPager.pagedItems.value"
              :bordered="false"
              :row-key="(r: ReassignableItem) => r.processId"
              :scroll-x="920"
            />
            <TablePagination
              v-model:page="reassignSystemPager.page.value"
              v-model:page-size="reassignSystemPager.pageSize.value"
              :total="reassignSystemPager.total.value"
            />
          </div>
        </div>

        <div v-if="filteredReassignIndustrialRows.length" class="space-y-2">
          <div class="text-[12.5px] font-semibold text-[var(--text-secondary)]">
            工业化组（按工序换人）
          </div>
          <div class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
            <n-data-table
              striped
              :loading="dispatcherLoading"
              :columns="reassignIndustrialColumns"
              :data="reassignIndustrialPager.pagedItems.value"
              :bordered="false"
              :row-key="(r: ReassignableItem) => r.processId"
              :scroll-x="940"
            />
            <TablePagination
              v-model:page="reassignIndustrialPager.page.value"
              v-model:page-size="reassignIndustrialPager.pageSize.value"
              :total="reassignIndustrialPager.total.value"
            />
          </div>
        </div>

        <div v-if="!dispatcherLoading && !reassignableDisplayCount" class="py-8">
          <n-empty description="当前没有可更换人员的派发记录" />
        </div>
      </section>
    </template>

    <!-- ==================== TAB VIEW 4: 临时派单 / 返工 (rework) ==================== -->
    <template v-else-if="activeTab === 'rework'">
      <section class="aura-card flex flex-wrap items-center justify-between gap-3 p-4">
        <div class="flex flex-wrap items-center gap-2.5">
          <n-button type="warning" secondary size="small" @click="tempDispatchOpen = true">
            <template #icon>
              <Plus :size="14" />
            </template>
            临时派单
          </n-button>
          <n-button secondary size="small" @click="handleOpenNoReqDispatch">
            <template #icon>
              <FileCheck2 :size="14" />
            </template>
            无需求表建任务
          </n-button>
        </div>

        <n-input
          v-model:value="curKeyword"
          clearable
          placeholder="筛选可返工任务..."
          class="w-full sm:w-[240px]"
        >
          <template #prefix>
            <Search :size="14" class="text-[var(--text-muted)]" />
          </template>
        </n-input>
      </section>

      <section v-if="filteredReworkSystem.length" class="aura-card overflow-hidden">
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <RotateCcw :size="15" class="text-[var(--brand-primary)]" />
            <span>系统组 · 已结单任务返工</span>
            <n-tag size="tiny" :bordered="false" type="primary">
              {{ filteredReworkSystem.length }} 个任务
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">按任务整体重开并同步覆盖关联需求表</span>
        </div>
        <n-data-table
          striped
          :loading="dispatcherLoading"
          :columns="reworkSystemColumns"
          :data="reworkSystemPager.pagedItems.value"
          :bordered="false"
          :row-key="(r: ReworkableTaskItem) => r.taskId || r.assignId || ''"
          :scroll-x="880"
        />

        <TablePagination
          v-model:page="reworkSystemPager.page.value"
          v-model:page-size="reworkSystemPager.pageSize.value"
          :total="reworkSystemPager.total.value"
        />
      </section>

      <section v-if="filteredReworkIndustrial.length" class="aura-card overflow-hidden">
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <RotateCcw :size="15" class="text-[var(--brand-primary)]" />
            <span>工业化组 · 逐工序返工回溯</span>
            <n-tag size="tiny" :bordered="false" type="primary">
              {{ filteredReworkIndustrial.length }} 个任务
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">支持从未结单任务中的已完成工序开始重做</span>
        </div>
        <n-data-table
          striped
          :loading="dispatcherLoading"
          :columns="reworkIndustrialColumns"
          :data="reworkIndustrialPager.pagedItems.value"
          :bordered="false"
          :row-key="(r: ReworkableTaskItem) => r.taskId || r.assignId || ''"
          :scroll-x="920"
        />

        <TablePagination
          v-model:page="reworkIndustrialPager.page.value"
          v-model:page-size="reworkIndustrialPager.pageSize.value"
          :total="reworkIndustrialPager.total.value"
        />
      </section>

      <section
        v-if="!dispatcherLoading && !filteredReworkSystem.length && !filteredReworkIndustrial.length"
        class="aura-card py-14"
      >
        <n-empty description="当前没有可返工的任务" />
      </section>
    </template>

    <!-- ==================== TAB VIEW 5: 本组任务 (adminAll) ==================== -->
    <template v-else-if="activeTab === 'adminAll'">
      <!-- 多维搜索与组合筛选栏 -->
      <section class="aura-card space-y-3 p-4">
        <div class="flex flex-wrap items-center gap-2.5">
          <n-input
            v-model:value="adminFilter.keyword"
            clearable
            placeholder="搜索任务编号 / 需求名称 / 施工单号"
            class="w-full sm:w-[320px]"
            @keyup.enter="loadAdminAll"
            @clear="loadAdminAll"
          >
            <template #prefix>
              <Search :size="14" class="text-[var(--text-muted)]" />
            </template>
          </n-input>
          <n-button size="small" type="primary" @click="loadAdminAll">搜索</n-button>
          <n-button size="small" quaternary @click="resetAdminFilter">
            <template #icon>
              <RotateCcw :size="13" />
            </template>
            重置
          </n-button>
        </div>

        <div class="flex flex-wrap items-center gap-2.5">
          <n-select
            v-model:value="adminFilter.categories"
            multiple
            clearable
            max-tag-count="responsive"
            size="small"
            :options="categorySelectOptions"
            placeholder="分类（多选）"
            class="w-full sm:w-[190px]"
            @update:value="loadAdminAll"
          />

          <n-select
            v-model:value="adminFilter.developUserId"
            filterable
            clearable
            size="small"
            :options="adminDevSelectOptions"
            placeholder="开发人员"
            class="w-full sm:w-[175px]"
            @update:value="loadAdminAll"
          />

          <n-date-picker
            v-model:formatted-value="adminFilter.finishRange"
            type="daterange"
            size="small"
            clearable
            value-format="yyyy-MM-dd"
            start-placeholder="完成时间 起"
            end-placeholder="止"
            class="w-full sm:w-[250px]"
            @update:formatted-value="loadAdminAll"
          />

          <n-select
            v-model:value="adminFilter.sortBy"
            clearable
            size="small"
            :options="sortSelectOptions"
            placeholder="排序方式"
            class="w-full sm:w-[180px]"
            @update:value="loadAdminAll"
          />
        </div>
      </section>

      <!-- 系统组任务台账 -->
      <section v-if="showSystemTaskTable" class="aura-card overflow-hidden">
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <LayoutGrid :size="15" class="text-[var(--brand-primary)]" />
            <span>任务与工序 · 系统组</span>
            <n-tag size="tiny" :bordered="false" type="primary">
              {{ adminView.system.tasks.length }} 条
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">滚动到底自动加载更多</span>
        </div>

        <div
          class="aura-scroll max-h-[430px] overflow-y-auto"
          @scroll="(e) => onAdminTableScroll('system', e)"
        >
          <n-data-table
            striped
            :loading="adminView.system.loading"
            :columns="adminSystemColumns"
            :data="adminView.system.tasks"
            :bordered="false"
            :row-key="(r: DevTaskItem) => r.taskId"
            :scroll-x="1220"
          >
            <template #empty>
              <div class="py-10">
                <n-empty description="当前没有任何系统组任务" />
              </div>
            </template>
          </n-data-table>

          <div
            v-if="adminView.system.tasks.length"
            class="border-t border-[var(--border-hairline)] py-2.5 text-center text-[12px] text-[var(--text-muted)]"
          >
            <span v-if="adminView.system.loadingMore">正在加载更多...</span>
            <button
              v-else-if="adminView.system.hasMore"
              type="button"
              class="cursor-pointer font-medium text-[var(--brand-primary)] hover:underline"
              @click="loadAdminGroup('system', true)"
            >
              点击加载更多
            </button>
            <span v-else>已展示全部任务</span>
          </div>
        </div>
      </section>

      <!-- 工业化组任务台账 -->
      <section v-if="showIndustrialTaskTable" class="aura-card overflow-hidden">
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <LayoutGrid :size="15" class="text-[var(--brand-primary)]" />
            <span>任务与工序 · 工业化组</span>
            <n-tag size="tiny" :bordered="false" type="primary">
              {{ adminView.industrial.tasks.length }} 条
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">支持详情查看与未结单任务编辑</span>
        </div>

        <div
          class="aura-scroll max-h-[430px] overflow-y-auto"
          @scroll="(e) => onAdminTableScroll('industrial', e)"
        >
          <n-data-table
            striped
            :loading="adminView.industrial.loading"
            :columns="adminIndustrialColumns"
            :data="adminView.industrial.tasks"
            :bordered="false"
            :row-key="(r: DevTaskItem) => r.taskId"
            :scroll-x="1060"
          >
            <template #empty>
              <div class="py-10">
                <n-empty description="当前没有任何工业化组任务" />
              </div>
            </template>
          </n-data-table>

          <div
            v-if="adminView.industrial.tasks.length"
            class="border-t border-[var(--border-hairline)] py-2.5 text-center text-[12px] text-[var(--text-muted)]"
          >
            <span v-if="adminView.industrial.loadingMore">正在加载更多...</span>
            <button
              v-else-if="adminView.industrial.hasMore"
              type="button"
              class="cursor-pointer font-medium text-[var(--brand-primary)] hover:underline"
              @click="loadAdminGroup('industrial', true)"
            >
              点击加载更多
            </button>
            <span v-else>已展示全部任务</span>
          </div>
        </div>
      </section>

      <!-- 数据组工序（仅管理员可见） -->
      <section
        v-if="identityContext.isAdmin && adminDataProcesses.length"
        class="aura-card overflow-hidden"
      >
        <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-5 py-3">
          <div class="flex items-center gap-2 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <Inbox :size="15" class="text-[var(--brand-primary)]" />
            <span>数据组工序</span>
            <n-tag size="tiny" :bordered="false" type="warning">
              {{ adminDataProcesses.length }} 道
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">数据组工序进度明细</span>
        </div>

        <n-data-table
          striped
          :columns="adminDataProcColumns"
          :data="adminDataProcPager.pagedItems.value"
          :bordered="false"
          :row-key="(r: DevProcessItem) => r.processId"
          :scroll-x="880"
        />

        <TablePagination
          v-model:page="adminDataProcPager.page.value"
          v-model:page-size="adminDataProcPager.pageSize.value"
          :total="adminDataProcPager.total.value"
        />
      </section>
    </template>

    <!-- ==================== TAB VIEW 6: 待结单 (closing - 保留视图) ==================== -->
    <template v-else-if="activeTab === 'closing'">
      <section class="aura-card overflow-hidden">
        <div class="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--border-hairline)] px-5 py-3.5">
          <div class="flex items-center gap-2">
            <n-input
              v-model:value="curKeyword"
              clearable
              placeholder="输入需求名称过滤..."
              class="w-full sm:w-[280px]"
            >
              <template #prefix>
                <Search :size="14" class="text-[var(--text-muted)]" />
              </template>
            </n-input>
            <n-tag size="small" :bordered="false" type="primary">
              {{ filteredClosingList.length }} 条
            </n-tag>
          </div>
          <span class="text-[12px] text-[var(--text-muted)]">超时未结单任务自动标红</span>
        </div>

        <n-data-table
          striped
          :loading="closingLoading"
          :columns="closingColumns"
          :data="closingPager.pagedItems.value"
          :bordered="false"
          :row-key="(r: DevTaskItem) => r.taskId"
          :row-props="
            (r: DevTaskItem) => ({
              class: isExpectTimeOverdue(r.expectFinishTime, r.taskStatus)
                ? 'mytask-row-overdue'
                : '',
            })
          "
          :scroll-x="1340"
        >
          <template #empty>
            <div class="py-12">
              <n-empty description="当前没有待结单任务" />
            </div>
          </template>
        </n-data-table>

        <TablePagination
          v-model:page="closingPager.page.value"
          v-model:page-size="closingPager.pageSize.value"
          :total="closingPager.total.value"
        />
      </section>
    </template>

    <!-- Modals & Drawers -->
    <MyTaskModals
      v-model:complete-open="completeOpen"
      v-model:verify-open="verifyOpen"
      v-model:reassign-open="reassignOpen"
      v-model:report-open="reportOpen"
      v-model:temp-dispatch-open="tempDispatchOpen"
      v-model:rework-open="reworkOpen"
      v-model:terminate-open="terminateOpen"
      v-model:detail-open="detailOpen"
      v-model:dispatch-preview-open="dispatchPreviewOpen"
      :handlers="handlers"
      :is-industrial-dispatcher="identityContext.isIndustrialDispatcher"
      :my-groups="myGroups"
      :complete-target="completeTarget"
      :verify-target="verifyTarget"
      :reassign-target="reassignTarget"
      :report-target="reportTarget"
      :rework-target="reworkTarget"
      :terminate-target="terminateTarget"
      :detail-task-id="detailTaskId"
      :detail-edit-hint="detailEditHint"
      :dispatch-preview-query="dispatchPreviewQuery"
      @mutated="handleModalMutated"
    />
  </div>
</template>

<style scoped>
:deep(.n-data-table-tr.mytask-row-overdue > .n-data-table-td) {
  background-color: color-mix(in srgb, var(--status-danger-text) 6%, var(--card-bg));
}

:deep(.n-data-table-tr.mytask-row-overdue:hover > .n-data-table-td) {
  background-color: color-mix(in srgb, var(--status-danger-text) 10%, var(--card-bg)) !important;
}
</style>
