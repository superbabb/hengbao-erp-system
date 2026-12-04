import type { TagProps } from 'naive-ui'
import { parseTimeMillis } from '@/utils/dateTime'

export { formatDateTime, parseTimeMillis } from '@/utils/dateTime'

export type NaiveTagType = NonNullable<TagProps['type']>

export type ProcessStatusCode = '0' | '1' | '2' | '9'
export type TaskStatusCode = '10' | '20' | '30' | '40'
export type LineTypeCode = 'system' | 'data' | 'industrial_dev' | 'industrial_test' | string
export type GroupCode = 'system' | 'industrial' | 'data' | 'develop' | string
export type TaskCategoryCode = 'COMM' | 'SOCIAL' | 'FINANCE' | 'BOXLABEL' | 'OTHER' | string

export type MyTaskTabKey =
  | '0'
  | '1'
  | '2'
  | 'all'
  | 'dataTodo'
  | 'dataDone'
  | 'verify'
  | 'pendingAssign'
  | 'rework'
  | 'adminAll'
  | 'closing'

export type MyTaskPersonaKey =
  | 'all_preview'
  | 'dev_system'
  | 'dev_industrial'
  | 'dispatch_system'
  | 'dispatch_industrial'
  | 'data_group'
  | 'admin'

export interface MyTaskTabMeta {
  name: MyTaskTabKey
  label: string
  previewLabel?: string
  group: 'developer' | 'data' | 'dispatcher' | 'admin'
  description: string
}

/**
 * 身份与权限上下文契约：
 * - Mock 预览模式下可开启 enablePreviewSwitcher 以便切换各身份视角验收
 * - Codex 接入真实权限时，关闭 enablePreviewSwitcher 并传入 authStore 权限与角色映射
 */
export interface MyTaskIdentityContext {
  enablePreviewSwitcher?: boolean
  canDevFinish: boolean
  canDataTodo: boolean
  canDataDone: boolean
  canVerify: boolean
  canAssignStaff: boolean
  canDevTask?: boolean
  enableClosingTab?: boolean
  isAdmin: boolean
  isSystemDispatcher: boolean
  isIndustrialDispatcher: boolean
  /** 显式白名单（可选；未传时按旧版 allTabs 逻辑由权限字段动态生成） */
  visibleTabs?: MyTaskTabKey[]
}

export interface UserGroupOption {
  groupCode: GroupCode
  groupLabel: string
}

export interface DevProcessItem {
  processId: string
  taskId?: string | null
  taskNo?: string | null
  taskStatus?: TaskStatusCode | null
  assignId?: string | null
  fileId?: string | null
  fileName?: string
  projectName?: string
  reqCode?: string
  lineType?: LineTypeCode
  groupCode?: GroupCode
  seqNo: number
  processCode: string
  processName: string
  needAttach?: '0' | '1'
  status: ProcessStatusCode
  devUserId?: string | null
  devUserName?: string
  devUserNickName?: string
  expectFinishTime?: string | null
  devFinishTime?: string | null
  devRemark?: string | null
  verifyRemark?: string | null
  hasAttach?: boolean
  attachName?: string | null
  reworkRound?: number
}

export interface DevTaskItem {
  taskId: string
  taskNo: string
  projectId?: string | null
  projectName?: string
  orderNo?: string | null
  orderTime?: string | null
  lineType?: LineTypeCode
  groupCode?: GroupCode
  projectType?: string | null
  category?: TaskCategoryCode | null
  taskStatus: TaskStatusCode
  fileCount?: number | null
  fileNames?: string
  sourceFileId?: string | null
  fileId?: string | null
  reqCode?: string
  developUserId?: string | null
  developUserName?: string
  developUserNickName?: string
  latestDevUserName?: string
  latestDevNickName?: string
  devNames?: string
  expectFinishTime?: string | null
  realFinishTime?: string | null
  workerRemark?: string | null
  remark?: string | null
  processes?: DevProcessItem[]
}

export interface PendingDispatchItem {
  assignId: string
  fileId?: string | null
  fileName?: string
  reqCode?: string | null
  currentPath?: string
  projectId?: string | null
  projectName?: string
  groupCode: GroupCode
  lineType?: LineTypeCode | null
  assignByName?: string
  taskId?: string | null
  temp?: 1
  fileIds?: string[]
}

export interface ReassignableItem {
  assignId?: string | null
  taskId?: string | null
  processId: string
  fileName?: string
  projectName?: string
  reqCode?: string | null
  taskNo?: string | null
  taskFileCount?: number | null
  lineType?: LineTypeCode
  groupCode: GroupCode
  processName?: string
  devUserId?: string | null
  devUserName?: string
  devUserNickName?: string
  devUserCount?: number
}

export interface ReworkableTaskItem {
  taskId?: string | null
  assignId?: string | null
  fileId?: string | null
  fileName?: string
  fileNames?: string
  projectName?: string
  taskNo?: string | null
  taskFileCount?: number | null
  lineType?: LineTypeCode
  groupCode: GroupCode
  devUserId?: string | null
  devUserName?: string
  devUserNickName?: string
}

export interface DispatcherTasksData {
  pendingAssign: PendingDispatchItem[]
  pendingSubAssign: PendingDispatchItem[]
  reassignable: ReassignableItem[]
  reworkableSystem: ReworkableTaskItem[]
  reworkableIndustrial: ReworkableTaskItem[]
  myGroups: UserGroupOption[]
}

export interface DevUserOption {
  userId: string
  userName: string
  nickName?: string
}

export interface ReportProcessLine {
  assignId: string
  lineType: LineTypeCode
  devUserName?: string
  devUserNickName?: string
  assignLevel?: string
  done?: boolean
  processes: DevProcessItem[]
}

export interface ReqReportData {
  fileId: string
  taskId?: string | null
  fileName: string
  reqCode: string
  processCount: number
  attachCount: number
  lines: ReportProcessLine[]
}

export interface ReworkPointOption {
  processId: string
  processName: string
  seqNo: number
}

export interface TempSearchFileItem {
  fileId: string
  fileName: string
  reqCode?: string
  projectId?: string | null
  projectName?: string
  inProgress?: '0' | '1'
}

export interface AdminFilterQuery {
  keyword: string
  categories: string[]
  developUserId: string | null
  finishRange: [string, string] | null
  sortBy: '' | 'expectAsc' | 'expectDesc'
}

export interface AdminAllTasksResult {
  tasks: DevTaskItem[]
  dataProcesses: DevProcessItem[]
  hasMore: boolean
}

export interface TaskDetailFileItem {
  fileId: string
  fileName: string
  reqCode?: string
  auditStatus?: string
  currentPath?: string
}

export interface TaskDetailChangeLog {
  id: string
  operTime: string
  operBy: string
  summary: string
}

export interface TaskDetailData {
  task: DevTaskItem
  files: TaskDetailFileItem[]
  processes: DevProcessItem[]
  changeLogs: TaskDetailChangeLog[]
}

export interface DispatchRouteQuery {
  groupCode: string
  fileId?: string
  assignId?: string
  taskId?: string
  fileName?: string
  reqCode?: string
  projectId?: string
  projectName?: string
  temp?: 1
  fileIds?: string
  noReq?: string | number | boolean
}

export interface CompleteProcessPayload {
  processId: string
  lineType: LineTypeCode
  remark?: string
  file?: File | null
}

export interface VerifyProcessPayload {
  processId: string
  pass: boolean
  remark?: string | null
}

export interface ReassignProcessPayload {
  processId: string
  devUserId: string
  remark?: string
}

export interface TerminateLinePayload {
  assignId: string
  lineType?: LineTypeCode | null
  remark?: string | null
}

export interface SubmitReworkPayload {
  taskId?: string | null
  assignId?: string | null
  processLevel: boolean
  fromProcessId: string
  newDevUserId: string
  remark?: string
}

/**
 * 页面动作回调契约：Codex 对接真实后端 API 时仅需替换此实现集合，无需改动页面模板与样式。
 */
export interface MyTaskDataHandlers {
  fetchMyDevTasks: (tab: '0' | '1' | '2' | 'all') => Promise<DevProcessItem[]>
  fetchDataGroupTasks: (tab: 'dataTodo' | 'dataDone') => Promise<DevProcessItem[]>
  completeProcess: (payload: CompleteProcessPayload) => Promise<string>
  fetchDispatcherTasks: () => Promise<DispatcherTasksData>
  fetchPendingDispatch: (groups: string[]) => Promise<PendingDispatchItem[]>
  fetchUpperVerifyTasks: () => Promise<DevTaskItem[]>
  verifyProcess: (payload: VerifyProcessPayload) => Promise<string>
  fetchDevUsers: (groupCode: string) => Promise<DevUserOption[]>
  reassignProcess: (payload: ReassignProcessPayload) => Promise<string>
  terminateLine: (payload: TerminateLinePayload) => Promise<string>
  fetchReqReport: (fileId: string, taskId?: string | null) => Promise<ReqReportData>
  downloadProcessAttach: (process: DevProcessItem) => Promise<void>
  downloadReportZip: (report: ReqReportData) => Promise<void>
  downloadRequirementFile: (fileId: string, fileName?: string) => Promise<void>
  fetchReworkProcesses: (
    fileId: string,
    opts: { taskId?: string | null; assignId?: string | null; processLevel?: boolean },
  ) => Promise<ReworkPointOption[]>
  submitRework: (payload: SubmitReworkPayload) => Promise<string>
  searchTempFiles: (keyword: string) => Promise<TempSearchFileItem[]>
  fetchAdminAllTasks: (params: {
    pageNum: number
    pageSize: number
    group: 'system' | 'industrial'
    filter: AdminFilterQuery
  }) => Promise<AdminAllTasksResult>
  fetchClosingTasks: () => Promise<DevTaskItem[]>
  fetchTaskDetail: (taskId: string) => Promise<TaskDetailData | null>
  openTaskDetail: (row: { taskId?: string | null }, edit?: boolean) => void
  openDispatchPage: (query: DispatchRouteQuery) => void
}

// ==================== 字典与静态常量 ====================

export const LINE_LABELS: Record<string, string> = {
  system: '系统线',
  data: '数据组线',
  industrial_dev: '工业化·开发',
  industrial_test: '工业化·测试',
}

export const TASK_LINE_LABELS: Record<string, string> = {
  system: '系统组',
  data: '数据组',
  industrial_dev: '工业化开发',
  industrial_test: 'PPT测试',
}

export const GROUP_LABELS: Record<string, string> = {
  data: '数据组',
  develop: '开发组',
  system: '系统组',
  industrial: '工业化组',
}

export const CATEGORY_OPTIONS: Array<{ value: TaskCategoryCode; label: string }> = [
  { value: 'COMM', label: '通讯项目' },
  { value: 'SOCIAL', label: '社保项目' },
  { value: 'FINANCE', label: '金融项目' },
  { value: 'BOXLABEL', label: '箱盒贴' },
  { value: 'OTHER', label: '其它' },
]

export const SORT_BY_OPTIONS: Array<{ label: string; value: AdminFilterQuery['sortBy'] }> = [
  { label: '默认（未结单在前）', value: '' },
  { label: '期望完成时间 ↑', value: 'expectAsc' },
  { label: '期望完成时间 ↓', value: 'expectDesc' },
]

export const PERSONA_PRESETS: Array<{
  key: MyTaskPersonaKey
  label: string
  badge: string
  context: Omit<MyTaskIdentityContext, 'enablePreviewSwitcher'>
}> = [
  {
    key: 'all_preview',
    label: '全视角验收',
    badge: 'Mock 全权限',
    context: {
      canDevFinish: true,
      canDataTodo: true,
      canDataDone: true,
      canVerify: true,
      canAssignStaff: true,
      canDevTask: true,
      enableClosingTab: false,
      isAdmin: true,
      isSystemDispatcher: true,
      isIndustrialDispatcher: true,
    },
  },
  {
    key: 'dev_system',
    label: '系统组开发',
    badge: '研发人员',
    context: {
      canDevFinish: true,
      canDataTodo: false,
      canDataDone: false,
      canVerify: false,
      canAssignStaff: false,
      isAdmin: false,
      isSystemDispatcher: false,
      isIndustrialDispatcher: false,
    },
  },
  {
    key: 'dev_industrial',
    label: '工业化开发',
    badge: '研发人员',
    context: {
      canDevFinish: true,
      canDataTodo: false,
      canDataDone: false,
      canVerify: false,
      canAssignStaff: false,
      isAdmin: false,
      isSystemDispatcher: false,
      isIndustrialDispatcher: false,
    },
  },
  {
    key: 'dispatch_system',
    label: '系统组派发',
    badge: '组长 / 派发',
    context: {
      canDevFinish: false,
      canDataTodo: false,
      canDataDone: false,
      canVerify: true,
      canAssignStaff: true,
      isAdmin: false,
      isSystemDispatcher: true,
      isIndustrialDispatcher: false,
    },
  },
  {
    key: 'dispatch_industrial',
    label: '工业化派发',
    badge: '组长 / 派发',
    context: {
      canDevFinish: false,
      canDataTodo: false,
      canDataDone: false,
      canVerify: true,
      canAssignStaff: true,
      isAdmin: false,
      isSystemDispatcher: false,
      isIndustrialDispatcher: true,
    },
  },
  {
    key: 'data_group',
    label: '数据组',
    badge: '自助工序',
    context: {
      canDevFinish: false,
      canDataTodo: true,
      canDataDone: true,
      canVerify: false,
      canAssignStaff: false,
      isAdmin: false,
      isSystemDispatcher: false,
      isIndustrialDispatcher: false,
    },
  },
  {
    key: 'admin',
    label: '管理员',
    badge: '全局监看',
    context: {
      canDevFinish: true,
      canDataTodo: false,
      canDataDone: false,
      canVerify: true,
      canAssignStaff: true,
      canDevTask: true,
      enableClosingTab: false,
      isAdmin: true,
      isSystemDispatcher: true,
      isIndustrialDispatcher: true,
    },
  },
]

export const TAB_META_MAP: Record<MyTaskTabKey, MyTaskTabMeta> = {
  '0': {
    name: '0',
    label: '待完成',
    previewLabel: '开发待完成',
    group: 'developer',
    description: '已分派给我、尚未提交验收的工序清单（按期望完成时间升序，超期行标红提醒）',
  },
  '1': {
    name: '1',
    label: '待验收',
    previewLabel: '开发待验收',
    group: 'developer',
    description: '我已提交完成、正在等待组派发人员验收的工序',
  },
  '2': {
    name: '2',
    label: '已完成',
    previewLabel: '开发已完成',
    group: 'developer',
    description: '已验收通过或完成归档的历史工序记录',
  },
  all: {
    name: 'all',
    label: '全部',
    previewLabel: '开发全部',
    group: 'developer',
    description: '本人名下全量开发工序明细',
  },
  dataTodo: {
    name: 'dataTodo',
    label: '待完成',
    previewLabel: '数据组待完成',
    group: 'data',
    description: '派至数据组的自助工序，下载需求表确认后即可直接完成（无需验收）',
  },
  dataDone: {
    name: 'dataDone',
    label: '已完成',
    previewLabel: '数据组已完成',
    group: 'data',
    description: '数据组已确认完成的工序记录',
  },
  verify: {
    name: 'verify',
    label: '待我验收',
    group: 'dispatcher',
    description: '组内开发人员已提交待验收的任务与工序（支持系统组整批与工业化组逐工序验收）',
  },
  pendingAssign: {
    name: 'pendingAssign',
    label: '待分派',
    group: 'dispatcher',
    description: '已派至本组待逐工序派人的需求清单，以及已派人可更换开发人员的线路',
  },
  rework: {
    name: 'rework',
    label: '临时派单',
    group: 'dispatcher',
    description: '支持已归档需求临时派单、无需求表建任务，以及对已完成工序/任务发起返工重做',
  },
  adminAll: {
    name: 'adminAll',
    label: '本组任务',
    group: 'admin',
    description: '本组及全局开发任务台账、多维组合筛选与数据组工序进度监看',
  },
  closing: {
    name: 'closing',
    label: '待结单',
    group: 'dispatcher',
    description: '进行中（20）与待结单（30）的开发任务追踪视图',
  },
}

export function resolveVisibleTabs(ctx: MyTaskIdentityContext): MyTaskTabMeta[] {
  const orderedKeys: MyTaskTabKey[] = []

  if (ctx.canDevFinish) {
    orderedKeys.push('0', '1', '2', 'all')
  }
  if (ctx.canDataTodo) {
    orderedKeys.push('dataTodo')
  }
  if (ctx.canDataDone) {
    orderedKeys.push('dataDone')
  }
  if (ctx.canVerify) {
    orderedKeys.push('verify')
  }
  if (ctx.canAssignStaff) {
    orderedKeys.push('pendingAssign')
  }
  if (ctx.enableClosingTab && ctx.canDevTask) {
    orderedKeys.push('closing')
  }
  if (ctx.canAssignStaff) {
    orderedKeys.push('rework')
  }
  if (ctx.isAdmin || ctx.isSystemDispatcher || ctx.isIndustrialDispatcher) {
    orderedKeys.push('adminAll')
  }

  const allowSet = ctx.visibleTabs?.length ? new Set(ctx.visibleTabs) : null
  const usePreviewLabels = ctx.canDevFinish && (ctx.canDataTodo || ctx.canDataDone)

  return orderedKeys
    .filter((key) => !allowSet || allowSet.has(key))
    .map((key) => {
      const base = TAB_META_MAP[key]
      return {
        ...base,
        label: usePreviewLabels && base.previewLabel ? base.previewLabel : base.label,
      }
    })
}

// ==================== 辅助函数 ====================

export function getLineLabel(code?: string | null): string {
  if (!code) return '--'
  return LINE_LABELS[code] || code
}

export function getTaskLineLabel(code?: string | null): string {
  if (!code) return '--'
  return TASK_LINE_LABELS[code] || code
}

export function getGroupLabel(code?: string | null): string {
  if (!code) return '--'
  return GROUP_LABELS[code] || code
}

export function getCategoryLabel(code?: string | null): string {
  if (!code) return '--'
  return CATEGORY_OPTIONS.find((item) => item.value === code)?.label || code
}

export function getTaskStatusMeta(status?: string | null): { label: string; type: NaiveTagType } {
  switch (status) {
    case '10':
      return { label: '待派发', type: 'default' }
    case '20':
      return { label: '进行中', type: 'info' }
    case '30':
      return { label: '待结单', type: 'warning' }
    case '40':
      return { label: '已结单', type: 'success' }
    default:
      return { label: status || '--', type: 'default' }
  }
}

export function getProcessStatusMeta(
  status?: string | null,
  row?: Pick<DevProcessItem, 'devRemark'> | null,
): { label: string; type: NaiveTagType } {
  if (status === '9') {
    const isNotApplicable = Boolean(row?.devRemark && /^【不适用】/.test(row.devRemark))
    return isNotApplicable
      ? { label: '不适用', type: 'default' }
      : { label: '已作废', type: 'error' }
  }
  switch (status) {
    case '0':
      return { label: '待完成', type: 'warning' }
    case '1':
      return { label: '待验收', type: 'info' }
    case '2':
      return { label: '已完成', type: 'success' }
    default:
      return { label: status || '--', type: 'default' }
  }
}

export function isExpectTimeOverdue(
  expectFinishTime?: string | null,
  taskStatus?: string | null,
): boolean {
  if (taskStatus === '40') return false
  const ms = parseTimeMillis(expectFinishTime)
  return ms !== null && ms < Date.now()
}

export function formatDevLabel(account?: string | null, nick?: string | null): string {
  const a = (account || '').trim()
  const n = (nick || '').trim()
  if (!a && !n) return '--'
  if (!n || n === a) return a || n
  return a ? `${n}（${a}）` : n
}

export function getLatestDevText(row?: Partial<DevTaskItem> | null): string {
  if (!row) return '--'
  return (
    row.latestDevNickName ||
    row.latestDevUserName ||
    row.developUserNickName ||
    row.developUserName ||
    '--'
  )
}

export function hasRealFileId(fileId?: string | null): boolean {
  return Boolean(fileId && !fileId.startsWith('NOFILE:'))
}

export function getVerifiableProcess(task?: DevTaskItem | null): DevProcessItem | null {
  const ps = task?.processes || []
  return ps.find((p) => String(p.status) === '1') || null
}

/**
 * 供 Codex 接入 `/system/file/devtask/myTasks` 时直接复用：
 * 复刻旧版按「任务 + 支线 + 工序编码」聚合并按 待验收 > 待完成 > 已完成 > 作废 选代表行的规则。
 */
export function flattenMyDevTasks(
  tasks: DevTaskItem[],
  tab: '0' | '1' | '2' | 'all',
): DevProcessItem[] {
  const filterByStatus = tab === '0' || tab === '1' || tab === '2'
  const RANK: Record<string, number> = { '1': 3, '0': 2, '2': 1, '9': 0 }
  const rows: DevProcessItem[] = []
  const slotOf = new Map<string, number>()

  for (const t of tasks || []) {
    for (const p of t.processes || []) {
      if (filterByStatus && String(p.status) !== tab) continue
      const line = p.lineType || t.lineType || ''
      const row: DevProcessItem = {
        ...p,
        taskId: t.taskId,
        taskNo: t.taskNo,
        taskStatus: t.taskStatus,
        fileName: p.fileName || t.projectName || '',
        lineType: line,
        expectFinishTime: p.expectFinishTime ?? t.expectFinishTime ?? null,
      }
      const key = `${t.taskId}|${line}|${p.processCode}`
      const existingIdx = slotOf.get(key)
      if (existingIdx === undefined) {
        slotOf.set(key, rows.length)
        rows.push(row)
      } else if ((RANK[String(p.status)] || 0) > (RANK[String(rows[existingIdx]!.status)] || 0)) {
        rows[existingIdx] = row
      }
    }
  }

  return rows
}
