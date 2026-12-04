import {
  CATEGORY_OPTIONS,
  GROUP_LABELS,
  LINE_LABELS,
  formatDevLabel,
  getCategoryLabel,
  getGroupLabel,
  getLineLabel,
  hasRealFileId,
  type DevUserOption,
  type DispatchRouteQuery,
  type GroupCode,
  type LineTypeCode,
  type NaiveTagType,
  type ProcessStatusCode,
  type TaskCategoryCode,
} from './mytask.types'

export {
  CATEGORY_OPTIONS,
  GROUP_LABELS,
  LINE_LABELS,
  formatDevLabel,
  getCategoryLabel,
  getGroupLabel,
  getLineLabel,
  hasRealFileId,
  type DevUserOption,
  type DispatchRouteQuery,
  type GroupCode,
  type LineTypeCode,
  type NaiveTagType,
  type ProcessStatusCode,
  type TaskCategoryCode,
}

export type ProjectTypeCode = 'A' | 'B' | 'C' | 'D' | string
export type RequirementPrefillSource = 'task' | 'file' | 'project' | 'none'

export type DispatchScenarioKey =
  | 'single_system'
  | 'multi_system'
  | 'temp_system'
  | 'industrial'
  | 'no_req'

export interface DispatchLineDef {
  lineType: LineTypeCode
  label: string
}

export interface DispatchProcessStep {
  processId: string | null
  processCode: string
  processName: string
  lineType: LineTypeCode
  lineLabel: string
  seqNo: number | null
  needAttach: '0' | '1'
  dispatched: boolean
  finished: boolean
  dispatchable: boolean
  notApplicable: boolean
  previousRoundClosed: boolean
  status: ProcessStatusCode | null
  devUserName: string
  devUserNickName: string
  devFinishTime: string
  devRemark: string
}

export interface DispatchLineGroup {
  lineType: LineTypeCode
  label: string
  processes: DispatchProcessStep[]
}

export interface DispatchProjectCandidate {
  projectId: string
  projectName: string
  fileCount: number
  taskCount: number
  lastAssignTime?: string | null
  lastDate?: string
  projectType?: ProjectTypeCode
  category?: TaskCategoryCode
  orderNo?: string
}

export interface DispatchOtherFileItem {
  assignId?: string | null
  fileId: string
  fileName: string
  reqCode?: string | null
  projectId?: string | null
  projectName?: string | null
  currentPath?: string | null
  inProgress?: '0' | '1'
  dispatchedLines?: string | null
}

export interface DispatchReqItemsResult {
  items: string[]
  source: RequirementPrefillSource
}

export interface DispatchOperLogItem {
  operId?: string
  operType: string
  operUserName?: string
  operUserNickName?: string
  createTime?: string
  operTime?: string
  remark?: string
}

export interface SubmitDispatchItem {
  processCode: string
  devUserId: string
  expectFinishTime: string | null
}

export interface SubmitDispatchPayload {
  fileId: string | null
  assignId: string | null
  taskId: string | null
  lineType: LineTypeCode
  projectType: ProjectTypeCode | null
  category: TaskCategoryCode | null
  orderNo: string | null
  projectName: string | null
  fileIds: string[] | null
  requirements: string[] | null
  remark: string
  items: SubmitDispatchItem[]
}

export interface SubmitDispatchResult {
  taskNo?: string
  taskId?: string
  msg?: string
}

export interface TerminateDispatchLinePayload {
  assignId: string
  lineType: LineTypeCode
  remark: string | null
}

/**
 * 解析并标准化后的路由入参（对齐 MyTaskView -> openDispatchPage 与旧版 dispatch/index.vue）
 */
export interface ParsedDispatchQuery {
  groupCode: GroupCode
  fileId: string | null
  assignId: string | null
  taskId: string | null
  fileName: string
  reqCode: string
  projectId: string | null
  projectName: string
  isTempDispatch: boolean
  presetFileIds: string[]
  noReq: boolean
  from: string
}

export interface DispatchRouteQueryExtended extends DispatchRouteQuery {
  noReq?: string | number | boolean
  from?: string
}

export interface DispatchScenarioPreset {
  key: DispatchScenarioKey
  label: string
  badge: string
  description: string
  query: DispatchRouteQueryExtended
}

/**
 * 页面上下文控制开关：
 * - Mock 预览模式下可开启 enablePreviewSwitcher 切换多入口业务场景
 * - Codex 接入真实接口时，将 enablePreviewSwitcher 设为 false 并按需绑定权限
 */
export interface ProcessDispatchContext {
  enablePreviewSwitcher?: boolean
  canDownloadReq?: boolean
  canEndLine?: boolean
}

/**
 * 工序派发工作台数据与动作处理器契约：
 * Codex 对接真实后端 API 时仅需替换此 handlers 实现集合，无需大改页面模板与样式。
 */
export interface ProcessDispatchHandlers {
  /** 可选：根据入参补全或刷新上下文摘要 */
  loadDispatchContext?: (query: ParsedDispatchQuery) => Promise<Partial<ParsedDispatchQuery> | null>
  /** 按支线拉取工序定义与状态（GET /system/file/devtask/processDefs） */
  fetchProcessDefs: (
    lineType: LineTypeCode,
    fileId: string | null,
    taskId: string | null,
  ) => Promise<DispatchProcessStep[]>
  /** 按组加载可选开发人员（GET /system/file/req/devUsers/{groupCode}） */
  fetchDevUsers: (groupCode: GroupCode) => Promise<DevUserOption[]>
  /** 预演下一个任务编号（GET /system/file/devtask/nextNo） */
  fetchNextTaskNo: (category: string | null, lineType: LineTypeCode) => Promise<string>
  /** 模糊检索已有项目（GET /system/file/project/search） */
  searchProjects: (keyword: string) => Promise<DispatchProjectCandidate[]>
  /** 拉取本组待派发清单，用于「一起派」候选（GET /system/file/devtask/pendingDispatch） */
  fetchPendingFiles: (groupCode: GroupCode) => Promise<DispatchOtherFileItem[]>
  /** 临时派单：拉取同项目其他已归档表（GET /system/file/devtask/searchArchivedByProject） */
  fetchArchivedProjectFiles: (
    projectId: string,
    excludeFileId: string | null,
  ) => Promise<DispatchOtherFileItem[]>
  /** 预填开发需求列表（GET /system/file/devtask/reqItems） */
  fetchRequirementItems: (fileId: string, lineType: LineTypeCode) => Promise<DispatchReqItemsResult>
  /** 获取文件操作日志（GET /system/file/operlog/list） */
  fetchOperLogs: (fileId: string) => Promise<DispatchOperLogItem[]>
  /** 提交当前工序派发（POST /system/file/devtask/dispatch） */
  submitDispatch: (payload: SubmitDispatchPayload) => Promise<SubmitDispatchResult>
  /** 结束本线，将未派出工序标为「不适用」（POST /system/file/req/assign/terminate） */
  terminateLine: (payload: TerminateDispatchLinePayload) => Promise<string>
  /** 下载当前需求表（GET /system/file/download/{fileId}） */
  downloadRequirementFile: (fileId: string, fileName?: string) => Promise<void>
  /** 返回上一页（默认跳转至 /requirements/mytask?tab=pendingAssign） */
  goBack: (query: ParsedDispatchQuery) => void
}

// ==================== 静态字典与语义辅助 ====================

export const PROJECT_TYPES: Array<{ value: ProjectTypeCode; label: string }> = [
  { value: 'A', label: 'A 类项目' },
  { value: 'B', label: 'B 类项目' },
  { value: 'C', label: 'C 类项目' },
  { value: 'D', label: 'D 类项目' },
]

export const GROUP_LINES: Record<string, DispatchLineDef[]> = {
  system: [{ lineType: 'system', label: LINE_LABELS.system || '系统线' }],
  industrial: [
    { lineType: 'industrial_dev', label: LINE_LABELS.industrial_dev || '工业化·开发' },
    { lineType: 'industrial_test', label: LINE_LABELS.industrial_test || '工业化·测试' },
  ],
  data: [{ lineType: 'data', label: LINE_LABELS.data || '数据组线' }],
}

/** 操作日志中需隐藏的下载类行为（与旧版 HIDDEN_OPER_TYPES 一致） */
export const HIDDEN_OPER_TYPES = ['download', 'download_version']

export const OPER_TYPE_LABELS: Record<string, string> = {
  check_pass: '审核通过',
  check_reject: '审核驳回',
  resubmit: '重新提交',
  archive: '归档',
  assign: '派发',
  finish: '完成',
  upload: '上传',
  upload_version: '上传新版本',
  edit_req: '修改需求',
  verify_reject: '验收退回',
  replace_file: '替换附件',
  replace_archived: '替换归档件',
  set_tag: '设置标签',
  move: '修改路径',
  download: '下载',
  download_version: '下载版本',
  invalid: '作废',
  restore: '取消作废',
  invalid_version: '版本作废',
  restore_version: '版本恢复',
  delete_file: '删除文件',
  delete_version: '删除版本',
  delete: '删除文件',
  merge_out: '并入需求',
  assign_group: '派发到组',
  assign_staff: '派发到人',
  reassign_staff: '更换开发人员',
  rework: '返工',
  close_assign: '关闭派发',
  end_line: '结束本线',
  dev_finish: '开发完成',
  dev_verify: '过程验收',
  close_lines: '停止派发',
}

export function operTypeLabel(operType?: string | null): string {
  if (!operType) return '操作'
  return OPER_TYPE_LABELS[operType] || '其他操作'
}

/**
 * 系统线主工序（sys_dev）后端枚举名称可能为空串，UI 展示时回落到所属支线名。
 */
export function displayProcessName(
  step?: Pick<DispatchProcessStep, 'processName' | 'lineLabel' | 'processCode'> | null,
): string {
  if (!step) return '--'
  return step.processName?.trim() || step.processCode || step.lineLabel || '--'
}

export type StepDotTone =
  | 'done'
  | 'skip'
  | 'void'
  | 'active'
  | 'running'
  | 'pending'
  | 'locked'

export function resolveProcessStateMeta(
  step: DispatchProcessStep,
  isSelected = false,
): { label: string; tone: NaiveTagType; dotTone: StepDotTone } {
  const st = step.status
  if (st === '2') {
    return { label: '已完成', tone: 'success', dotTone: 'done' }
  }
  if (st === '9') {
    return step.notApplicable
      ? { label: '不适用', tone: 'default', dotTone: 'skip' }
      : { label: '已作废', tone: 'error', dotTone: 'void' }
  }
  if (st === '1') {
    return { label: '待验收', tone: 'info', dotTone: 'running' }
  }
  if (st === '0') {
    return { label: '进行中', tone: 'warning', dotTone: 'running' }
  }
  if (step.dispatched) {
    return { label: '已派', tone: 'info', dotTone: 'running' }
  }
  if (!step.dispatchable) {
    return { label: '待前置完成', tone: 'default', dotTone: 'locked' }
  }
  return {
    label: '待派发',
    tone: 'primary',
    dotTone: isSelected ? 'active' : 'pending',
  }
}

function queryScalar(val: unknown): string {
  if (Array.isArray(val)) return typeof val[0] === 'string' ? val[0] : ''
  if (val == null) return ''
  return String(val)
}

function isTruthyFlag(val: unknown): boolean {
  const s = queryScalar(val).trim().toLowerCase()
  return s === '1' || s === 'true'
}

/**
 * 统一解析路由 query；兼容 `noReq`、`NOFILE:`、`TASK:`、`fileIds`、`from` 等入参约束。
 */
export function parseDispatchQuery(raw: Record<string, unknown>): ParsedDispatchQuery {
  const noReq = isTruthyFlag(raw.noReq)
  const rawFileId = queryScalar(raw.fileId).trim()
  const fileId = noReq || !rawFileId || rawFileId.startsWith('NOFILE:') ? null : rawFileId

  const rawAssignId = queryScalar(raw.assignId).trim()
  const assignId = rawAssignId && !rawAssignId.startsWith('TASK:') ? rawAssignId : null

  const rawTaskId = queryScalar(raw.taskId).trim()
  const taskId = rawTaskId || null

  const groupCode = queryScalar(raw.groupCode).trim() || 'system'
  const fileName = queryScalar(raw.fileName).trim()
  const reqCode = queryScalar(raw.reqCode).trim()
  const projectId = queryScalar(raw.projectId).trim() || null
  const projectName = queryScalar(raw.projectName).trim()
  const isTempDispatch = isTruthyFlag(raw.temp)
  const from = queryScalar(raw.from).trim()

  const rawFileIds = queryScalar(raw.fileIds)
  const presetFileIds = fileId
    ? rawFileIds
        .split(',')
        .map((s) => s.trim())
        .filter((s) => s && s !== fileId && !s.startsWith('NOFILE:'))
    : []

  return {
    groupCode,
    fileId,
    assignId,
    taskId,
    fileName,
    reqCode,
    projectId,
    projectName,
    isTempDispatch,
    presetFileIds: Array.from(new Set(presetFileIds)),
    noReq: noReq || !fileId,
    from,
  }
}

export function hasExplicitDispatchQuery(raw: Record<string, unknown>): boolean {
  const keys = ['groupCode', 'fileId', 'fileIds', 'assignId', 'taskId', 'noReq', 'temp', 'projectId']
  return keys.some((k) => {
    const v = raw[k]
    if (Array.isArray(v)) return v.length > 0 && Boolean(v[0])
    return v !== undefined && v !== null && String(v).trim() !== ''
  })
}
