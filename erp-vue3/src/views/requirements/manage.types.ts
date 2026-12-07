import { formatDateTime, parseTimeMillis } from '@/utils/dateTime'

export { formatDateTime } from '@/utils/dateTime'

export type BinaryFlag = '0' | '1'

export type AuditStatusCode = '10' | '20' | '30' | '40' | '50' | '60'

export interface RequirementFileRow {
  fileId: string
  parentId: string
  isFolder: BinaryFlag
  fileName: string
  currentPath: string
  fileType: string
  fileSize: number
  reqCode: string
  projectId: string
  projectName: string
  tags: string[]
  remark: string
  createBy: string
  createByNickName: string
  createTime: string
  auditStatus: AuditStatusCode | ''
  assignTime?: string | null
  deleteFlag: BinaryFlag
  currentVersionOriginalName: string
  currentVersionNumber: string
  currentVersionDeleteFlag: BinaryFlag
  currentVersionCreateBy: string
  currentVersionCreateByNickName: string
  currentVersionCreateTime: string
  latestVersionAuditStatus: AuditStatusCode | ''
  hasPendingAudit: BinaryFlag
  hasPendingVersion: BinaryFlag
}

export interface RequirementVersionItem {
  versionId: string
  fileId: string
  originalName: string
  fileName: string
  versionName: string
  versionNumber: string
  versionDesc: string
  isCurrent: BinaryFlag
  auditStatus: AuditStatusCode | ''
  deleteFlag: BinaryFlag
  tags: string[]
  fileSize: number
  downloadCount: number
  createBy: string
  createByNickName?: string
  createTime: string
  hasPendingAudit?: BinaryFlag
}

export interface TimelineCheckItem {
  checkResult: string
  checkRemark: string
  checkBy?: string
  checkByName?: string
  checkTime: string
}

export interface TimelineLogItem {
  operType: string
  remark: string
  operUserName?: string
  operUserNickName?: string
  operTime: string
}

export interface RequirementTimelineData {
  checks: TimelineCheckItem[]
  logs: TimelineLogItem[]
}

export interface MergedTimelineEntry {
  id: string
  time: string
  sortKey: number
  kind: 'check' | 'log'
  tone: 'success' | 'error' | 'info' | 'warning' | 'default'
  title: string
  detail: string
  operator: string
}

export interface DirTreeNode {
  fileId: string
  parentId: string
  fileName: string
  currentPath: string
  projectName: string
  tags?: string[]
}

export interface BusinessTagOption {
  label: string
  value: string
}

export interface AuditUserOption {
  userId: string
  userName: string
  nickName: string
}

export interface BreadcrumbItem {
  fileId: string
  name: string
  path: string
  projectName: string
  tags: string[]
}

/**
 * 权限控制点映射（预留给 Codex 绑定 authStore.hasPermission('system:file:...')）
 */
export interface ManagePermissions {
  canUpload: boolean
  canNewFolder: boolean
  canDownload: boolean
  canBatchDownload: boolean
  canRemove: boolean
  canMove: boolean
  canTag: boolean
  canInvalid: boolean
  canVersionList: boolean
  canUploadVersion: boolean
  canReplace: boolean
  canToggleInvalid: boolean
  isAdmin: boolean
}

export interface ManageListQuery {
  parentPath: string
  parentId?: string
  keyword?: string
  hideInvalid?: '1'
}

export interface ManageListResult {
  rows: RequirementFileRow[]
  total: number
  currentFolder?: {
    fileId: string
    projectName: string
    tags: string[]
  } | null
}

export interface CreateFolderPayload {
  fileName: string
  parentId: string
  parentPath: string
  projectName: string
  tags: string[]
  remark: string
}

export interface UploadDraftFile {
  id: string
  file: File
  relativePath: string
  baseName: string
  ext: string
  size: number
}

export interface UploadBatchPayload {
  mode: 'files' | 'folder'
  parentId: string
  parentPath: string
  projectName: string
  tags: string[]
  remark: string
  stripTopLevel: boolean
  files: UploadDraftFile[]
}

export interface UploadBatchItemResult {
  fileName: string
  relativePath: string
  code: number
  skipped?: boolean
  message: string
}

export interface UploadVersionPayload {
  fileId: string
  file: File
  versionDesc: string
  tags: string[]
}

export interface UploadVersionResult {
  requireAudit: boolean
  versionNumber: string
  message: string
}

export interface UpdateTagsPayload {
  targetType: 'file' | 'folder' | 'version'
  fileId: string
  versionId?: string
  tags: string[]
}

export interface MovePathPayload {
  fileId: string
  targetPath: string
}

export interface SubmitInvalidAuditPayload {
  fileId: string
  versionId?: string
  fileName: string
  projectName: string
  versionNumber: string
  auditUserId: string
  auditUserName: string
  auditUserNickName: string
  applyReason?: string
}

/**
 * 页面动作回调契约：Codex 接入真实接口时仅需替换此实现集合，无需改动视图模板。
 */
export interface ManageDataHandlers {
  fetchList: (query: ManageListQuery) => Promise<ManageListResult>
  fetchVersions: (fileId: string) => Promise<RequirementVersionItem[]>
  fetchTimeline: (fileId: string) => Promise<RequirementTimelineData>
  fetchDirTree: () => Promise<DirTreeNode[]>
  fetchAuditUsers: () => Promise<AuditUserOption[]>
  fetchBusinessTags: () => Promise<BusinessTagOption[]>
  createFolder: (payload: CreateFolderPayload) => Promise<void>
  uploadBatch: (payload: UploadBatchPayload) => Promise<UploadBatchItemResult[]>
  uploadNewVersion: (payload: UploadVersionPayload) => Promise<UploadVersionResult>
  updateTags: (payload: UpdateTagsPayload) => Promise<void>
  movePath: (payload: MovePathPayload) => Promise<void>
  submitInvalidAudit: (payload: SubmitInvalidAuditPayload) => Promise<void>
  restoreFile: (row: RequirementFileRow) => Promise<void>
  restoreVersion: (version: RequirementVersionItem) => Promise<void>
  deleteFile: (row: RequirementFileRow) => Promise<void>
  deleteFolder: (row: RequirementFileRow) => Promise<void>
  batchDelete: (
    rows: RequirementFileRow[],
  ) => Promise<{ message: string }>
  deleteVersion: (version: RequirementVersionItem) => Promise<{ fileDeleted: boolean }>
  downloadFile: (row: RequirementFileRow) => Promise<void>
  batchDownload: (rows: RequirementFileRow[]) => Promise<void>
  downloadVersion: (version: RequirementVersionItem, file: RequirementFileRow) => Promise<void>
  openReplacePage: () => void
}

export type NaiveTagType = 'default' | 'primary' | 'info' | 'success' | 'warning' | 'error'

export const AUDIT_STATUS_META: Record<AuditStatusCode, { label: string; type: NaiveTagType }> = {
  '10': { label: '待审核', type: 'warning' },
  '20': { label: '已驳回', type: 'error' },
  '30': { label: '待归档', type: 'info' },
  '40': { label: '已归档', type: 'primary' },
  '50': { label: '开发中', type: 'info' },
  '60': { label: '已完成', type: 'success' },
}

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

export function getOperTypeLabel(operType?: string): string {
  if (!operType) return '操作'
  return OPER_TYPE_LABELS[operType] || '其他操作'
}

export function formatFileSize(size?: number | string | null): string {
  const n = Number(size)
  if (!Number.isFinite(n) || n <= 0) return '0 B'
  const k = 1024
  const units = ['B', 'KB', 'MB', 'GB']
  const i = Math.min(units.length - 1, Math.floor(Math.log(n) / Math.log(k)))
  const value = n / Math.pow(k, i)
  return `${i === 0 ? value : Number(value.toPrecision(3))} ${units[i]}`
}

export function getRowDisplayName(row: RequirementFileRow): string {
  if (row.isFolder === '1') return row.fileName
  return row.currentVersionOriginalName || row.fileName
}

export function getRowDisplayUploader(row: RequirementFileRow): string {
  return (
    row.currentVersionCreateByNickName ||
    row.createByNickName ||
    row.currentVersionCreateBy ||
    row.createBy ||
    '--'
  )
}

export function getRowDisplayTime(row: RequirementFileRow): string {
  return formatDateTime(row.currentVersionCreateTime || row.createTime)
}

export function isArchivedLocked(row: RequirementFileRow | null | undefined, isAdmin: boolean): boolean {
  if (isAdmin) return false
  if (!row || row.isFolder === '1') return false
  if (!row.auditStatus) return true
  return String(row.auditStatus) >= '40'
}

export function normalizeDirPath(path: string): string {
  const cleaned = path.trim().replace(/\/+/g, '/')
  if (!cleaned || cleaned === '/') return '/'
  const withLead = cleaned.startsWith('/') ? cleaned : `/${cleaned}`
  return withLead.endsWith('/') ? withLead : `${withLead}/`
}

export function buildMergedTimeline(data: RequirementTimelineData): MergedTimelineEntry[] {
  const entries: MergedTimelineEntry[] = []

  ;(data.checks || []).forEach((c, idx) => {
    const isReject = c.checkResult === '2'
    entries.push({
      id: `check-${idx}-${c.checkTime}`,
      time: formatDateTime(c.checkTime),
      sortKey: parseTimeMillis(c.checkTime) ?? 0,
      kind: 'check',
      tone: isReject ? 'error' : 'success',
      title: isReject ? '审核驳回' : '审核通过',
      detail: c.checkRemark || '',
      operator: c.checkByName || c.checkBy || '',
    })
  })

  ;(data.logs || []).forEach((l, idx) => {
    const tone: MergedTimelineEntry['tone'] =
      l.operType === 'archive' || l.operType === 'replace_archived'
        ? 'success'
        : l.operType === 'invalid' || l.operType === 'invalid_version'
          ? 'warning'
          : 'info'
    entries.push({
      id: `log-${idx}-${l.operTime}`,
      time: formatDateTime(l.operTime),
      sortKey: parseTimeMillis(l.operTime) ?? 0,
      kind: 'log',
      tone,
      title: getOperTypeLabel(l.operType),
      detail: l.remark || '',
      operator: l.operUserNickName || l.operUserName || '',
    })
  })

  return entries.sort((a, b) => b.sortKey - a.sortKey)
}

export function resolveTagLabels(tags: string[] | undefined, dict: BusinessTagOption[]): string[] {
  if (!tags?.length) return []
  const map = new Map(dict.map((d) => [d.value, d.label]))
  return tags.map((t) => map.get(t) || t)
}
