import service, { type ApiResponse } from '@/utils/request'
import { downloadFileResponse } from './requirements'
import type { RequirementFileRow } from '@/views/requirements/manage.types'
import type { TaskDetailFileItem } from '@/views/requirements/mytask.types'

type Query = Record<string, string | number | undefined>
export interface Page<T> { rows: T[]; total: string | number }
export interface NamedFile {
  fileId: string
  fileName?: string
  originalName?: string
  currentVersionOriginalName?: string
  projectName?: string
  reqCode?: string
  auditStatus?: string
  currentPath?: string
  versionNumber?: string
}
export interface SeriesCheck {
  duplicated: boolean
  series: Array<NamedFile & { versionDisplay?: string; auditStatusLabel?: string }>
}
export interface ArchiveMatch {
  matched: boolean
  fileId?: string
  targetPath?: string
  projectName?: string
  tags?: string[]
  targetDirId?: string
  canMerge?: boolean
}
export interface ArchivePayload {
  fileId: string
  remark?: string
  targetPath?: string
  projectName?: string
  tags?: string[]
  mergeIntoFileId?: string
}
export interface FileAudit {
  auditId: string
  fileId: string
  fileName: string
  projectName?: string
  auditStatus: string
  auditRemark?: string
  applyReason?: string
  applyUserNickName?: string
  createTime?: string
}
export interface Assignment extends NamedFile {
  assignId: string
  groupCode: string
  groupLabel?: string
  lineLabel?: string
  doneState?: string
  closeFlag?: string
  devUserNickName?: string
  assignTime?: string
  assignLevel?: string
  devUserId?: string
  taskTotal?: number
  processStatus?: string
  devFinishTime?: string
}
export interface DispatchRow extends NamedFile {
  assignCount: number
  groupCount: number
  lastAssignTime?: string
}
export interface ProjectRow {
  projectId: string
  projectName: string
  projectType?: string
  projectStatus?: string
  fileCount?: number
  taskCount?: number
  doneCount?: number
  lastAssignTime?: string
}
export interface FileLog {
  operId: string
  operType: string
  fileName?: string
  operUserNickName?: string
  operUserName?: string
  operTime?: string
  remark?: string
}
export interface Notice {
  noticeId: string
  title: string
  content?: string
  createTime?: string
  linkPath?: string
}
interface UnreadNotices {
  total: number
  items: Notice[]
}
export interface ComboMemberItem {
  fileId: string
  fileName?: string
  originalName?: string
}
export interface ComboSummary {
  comboId: string
  comboLabel?: string
  comboKey?: string
  elemCount?: number
  industrialCode?: string
  status?: string
  items?: ComboMemberItem[]
}
export interface ComboDetail extends ComboSummary {
  items: ComboMemberItem[]
}

const prefix = '/system/file'
const id = encodeURIComponent
const upload = { timeout: 0, headers: { 'Content-Type': undefined } }

function read<T>(path: string, params?: Query): Promise<T | undefined> {
  return service.get<unknown, ApiResponse<T>>(prefix + path, { params }).then((response) => response.data)
}
function page<T>(path: string, params: Query): Promise<Page<T>> {
  return service.get<unknown, Page<T>>(prefix + path, { params })
}
export function makeFileForm(fields: Record<string, string | undefined>, file?: File | null): FormData {
  const form = new FormData()
  for (const [key, value] of Object.entries(fields)) {
    if (value !== undefined) form.append(key, value)
  }
  if (file) form.append('file', file)
  return form
}

export const workflow = {
  checkSeries: (fileName: string) => read<SeriesCheck>('/req/seriesCheck', { fileName }),
  submit: (file: File, fileName: string, remark: string) =>
    service.post<unknown, ApiResponse>(prefix + '/req/submitNew', makeFileForm({ fileName, remark }, file), upload),
  submitChange: (fileId: string, remark: string, file?: File | null, tags?: string[]) =>
    service.post<unknown, ApiResponse>(prefix + '/req/submitChange',
      makeFileForm({ fileId, remark, tags: tags?.join(',') }, file), upload),
  submissions: (params: Query) => page<RequirementFileRow>('/req/mySubmit/list', params),
  auditCenter: (params: Query) => page<RequirementFileRow>('/req/auditCenter/list', params),
  check: (payload: ArchivePayload & { checkResult: '1' | '2' }) =>
    service.post<unknown, ApiResponse>(prefix + '/check', payload),
  archive: (payload: ArchivePayload) => service.post<unknown, ApiResponse>(prefix + '/req/archive', payload),
  mergeTargets: (parentId: string) => read<NamedFile[]>(`/req/mergeTargets/${id(parentId)}`),
  matchArchive: (fileId: string) => read<ArchiveMatch>(`/req/matchByName/${id(fileId)}`),
  audits: (params: Query) => page<FileAudit>('/audit/list', params),
  audit: (auditId: string) => read<FileAudit>(`/audit/${id(auditId)}`),
  fileAudits: (fileId: string) => read<FileAudit>(`/audit/file/${id(fileId)}`),
  reviewAudit: (auditId: string, auditStatus: '1' | '2', auditRemark: string) =>
    service.put<unknown, ApiResponse>(`${prefix}/audit/audit/${id(auditId)}`, undefined, { params: { auditStatus, auditRemark } }),
  assignGroup: (payload: { fileId: string; groupCodes: string[]; remark: string; requirementList: string[] }) =>
    service.post<unknown, ApiResponse>(prefix + '/req/assignGroup', payload),
  reassign: (assignId: string, newDevUserId: string, remark: string) =>
    service.post<unknown, ApiResponse>(prefix + '/req/assign/reassign', { assignId, newDevUserId, remark }),
  closeAssignment: (assignId: string, remark: string) =>
    service.post<unknown, ApiResponse>(prefix + '/req/assign/close', { assignId, remark }),
  dataLines: (done: '0' | '1') => read<Assignment[]>('/req/data/list', { done }),
  softwareTask: (taskId: string, kind: 'instruction' | 'requirements') =>
    downloadFileResponse(`/req/softwareTask/download/${id(taskId)}/${kind}`, kind === 'instruction' ? '软件开发任务指示书.docx' : '软件开发任务需求列表.docx'),
  allAttachments: (taskId: string) => downloadFileResponse(`/req/task/allAttachZip/${id(taskId)}`, '任务附件.zip'),
  dispatchOverview: (params: Query) => page<DispatchRow>('/dispatch-overview/list', params),
  dispatchLines: (fileId: string, includeStaff: boolean) => read<Assignment[]>('/dispatch-overview/lines', {
    fileId, includeStaff: includeStaff ? 'true' : undefined,
  }),
  processHistory: (taskId: string) => read<Array<{ histId: string; processId: string; processName?: string; processCode?: string; devFinishTime?: string; archivedTime?: string; devRemark?: string; attachName?: string }>>(`/devtask/processHistory/${id(taskId)}`),
  taskAttachment: (taskId: string) => downloadFileResponse(`/devtask/attach/${id(taskId)}`, '任务附件'),
  attachable: (taskId: string, keyword: string) => read<TaskDetailFileItem[]>(`/devtask/searchAttachable/${id(taskId)}`, { keyword }),
  updateTask: (payload: {
    taskId: string; projectName?: string; projectType?: string; category?: string; orderNo?: string; remark?: string;
    workerRemark?: string; expectFinishTime?: string; addFileIds: string[]; removeFileIds: string[]; requirements?: string[]
  }) => service.post<unknown, ApiResponse>(prefix + '/devtask/updateInfo', payload),
  redispatch: (fileId: string, lineType: string) =>
    service.post<unknown, ApiResponse>(prefix + '/devtask/deleteAndRedispatch', { fileId, lineType }),
  logs: (params: Query) => page<FileLog>('/operlog/list', params),
  log: (operId: string) => read<FileLog>(`/operlog/${id(operId)}`),
  logStats: (params: Query) => read<Record<string, string | number>>('/operlog/stats', params),
  deleteLogs: (ids: string[]) => service.delete<unknown, ApiResponse>(`${prefix}/operlog/${ids.map(id).join(',')}`),
  clearLogs: () => service.delete<unknown, ApiResponse>(prefix + '/operlog/clean'),
  exportLogs: (filters: Record<string, string>) => downloadFileResponse('/operlog/export', '文件业务日志.xlsx', new URLSearchParams(filters)),
  replacements: (keyword: string) => read<NamedFile[]>('/replaceCandidates', { keyword }),
  archiveInfo: (fileId: string) => read<{ projectName?: string; preSubmitLabel?: string; latestOriginalName?: string; currentPath?: string }>('/archiveInfo', { fileId }),
  replace: (fileId: string, file: File) =>
    service.post<unknown, ApiResponse>(`${prefix}/${id(fileId)}/replace`, makeFileForm({}, file), upload),
  projects: (params: Query) => page<ProjectRow>('/project/list', params),
  projectFiles: (projectId: string, groupCode?: string) => read<NamedFile[]>('/project/files', { projectId, groupCode }),
  projectStatus: (projectId: string) => read<ProjectRow>('/project/status', { projectId }),
  fileUsers: () => read<Array<{ userId: string; userName: string; nickName?: string }>>('/users'),
  unread: () => service.get<unknown, ApiResponse<UnreadNotices>>('/system/notice/unread').then((response) => ({
    total: response.data?.total ?? 0,
    items: response.data?.items ?? [],
  })),
  readNotices: (ids: string[]) => service.put<unknown, ApiResponse>('/system/notice/read', { ids }),
  readAllNotices: () => service.put<unknown, ApiResponse>('/system/notice/readAll'),
  combosByFile: (fileId: string) => read<ComboSummary[]>(`/combo/byFile/${id(fileId)}`),
  comboDetail: (comboId: string) => read<ComboDetail>(`/combo/detail/${id(comboId)}`),
  assignComboWithGroups: (comboId: string, groupCodes: string[], remark: string) =>
    service.post<unknown, ApiResponse>(prefix + '/combo/assignWithGroups', { comboId, groupCodes, remark }),
  assignComboBatch: (comboIds: string[], remark: string) =>
    service.post<unknown, ApiResponse<{ results?: Array<{ comboId?: string; ok?: boolean; msg?: string }> }>>(
      prefix + '/combo/assignBatch',
      { comboIds, remark },
    ),
}
