import service, { type ApiResponse } from '@/utils/request'
import { formatDateTime } from '@/utils/dateTime'
import { downloadFileResponse } from './requirements'
import {
  getLineLabel,
  type DevUserOption,
  type DispatchOperLogItem,
  type DispatchOtherFileItem,
  type DispatchProcessStep,
  type DispatchProjectCandidate,
  type ProcessDispatchHandlers,
  type SubmitDispatchResult,
} from '@/views/requirements/dispatch.types'

const fileApi = '/system/file'

async function list<T>(path: string, params: Record<string, unknown>): Promise<T[]> {
  const response = await service.get<unknown, ApiResponse<T[]>>(fileApi + path, { params })
  return response.data ?? []
}

export function createProcessDispatchHandlers(goBack: ProcessDispatchHandlers['goBack']): ProcessDispatchHandlers {
  return {
    async fetchProcessDefs(lineType, fileId, taskId) {
      const rows = await list<DispatchProcessStep>('/devtask/processDefs', {
        lineType, fileId: fileId || undefined, taskId: taskId || undefined,
      })
      return rows.map((row) => ({
        ...row,
        devFinishTime: row.devFinishTime ? formatDateTime(row.devFinishTime) : '',
        lineType,
        lineLabel: getLineLabel(lineType),
        notApplicable: row.status === '9' && /^【不适用】/.test(row.devRemark || ''),
      }))
    },
    fetchDevUsers: (groupCode) =>
      list<DevUserOption>(`/req/devUsers/${encodeURIComponent(groupCode)}`, {}),
    async fetchNextTaskNo(category, lineType) {
      const response = await service.get<unknown, ApiResponse & { taskNo?: string }>(
        `${fileApi}/devtask/nextNo`, { params: { category: category || undefined, lineType } },
      )
      return response.taskNo ?? ''
    },
    searchProjects: (keyword) => list<DispatchProjectCandidate>('/project/search', { keyword }),
    fetchPendingFiles: (groupCode) => list<DispatchOtherFileItem>('/devtask/pendingDispatch', { groupCode }),
    fetchArchivedProjectFiles: (projectId, excludeFileId) =>
      list<DispatchOtherFileItem>('/devtask/searchArchivedByProject', { projectId, excludeFileId: excludeFileId || undefined }),
    async fetchRequirementItems(fileId, lineType) {
      const response = await service.get<unknown, ApiResponse<string[]> & { source?: 'task' | 'file' | 'project' | 'none' }>(
        `${fileApi}/devtask/reqItems`, { params: { fileId, lineType } },
      )
      return { items: response.data ?? [], source: response.source ?? 'none' }
    },
    async fetchOperLogs(fileId) {
      const response = await service.get<unknown, { rows: DispatchOperLogItem[] }>(
        `${fileApi}/operlog/list`, { params: { fileId, pageNum: 1, pageSize: 30 } },
      )
      return (response.rows ?? []).map((row) => ({
        ...row,
        createTime: row.createTime ? formatDateTime(row.createTime) : undefined,
        operTime: row.operTime ? formatDateTime(row.operTime) : undefined,
      }))
    },
    submitDispatch: (payload) => service.post<unknown, SubmitDispatchResult>(`${fileApi}/devtask/dispatch`, payload),
    async terminateLine(payload) {
      const response = await service.post<unknown, ApiResponse>(`${fileApi}/req/assign/terminate`, payload)
      return response.msg || '已结束本线'
    },
    downloadRequirementFile: (fileId, fileName) =>
      downloadFileResponse(`/download/${encodeURIComponent(fileId)}`, fileName || '需求表'),
    goBack,
  }
}
