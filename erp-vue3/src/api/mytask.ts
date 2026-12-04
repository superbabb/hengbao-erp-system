import service, { type ApiResponse } from '@/utils/request'
import { formatDateTime } from '@/utils/dateTime'
import { downloadFileResponse } from './requirements'
import {
  flattenMyDevTasks,
  hasRealFileId,
  type AdminAllTasksResult,
  type DevProcessItem,
  type DevTaskItem,
  type DevUserOption,
  type DispatcherTasksData,
  type MyTaskDataHandlers,
  type PendingDispatchItem,
  type ReqReportData,
  type TaskDetailFileItem,
  type TempSearchFileItem,
} from '@/views/requirements/mytask.types'

const fileApi = '/system/file'
const id = encodeURIComponent

async function read<T>(path: string, params?: Record<string, unknown>): Promise<T | undefined> {
  const response = await service.get<unknown, ApiResponse<T>>(fileApi + path, { params })
  return response.data
}

async function list<T>(path: string, params?: Record<string, unknown>): Promise<T[]> {
  return (await read<T[]>(path, params)) ?? []
}

async function write(path: string, data: Record<string, unknown> | FormData, fallback: string) {
  const config = data instanceof FormData ? { timeout: 0, headers: { 'Content-Type': undefined } } : undefined
  const response = await service.post<unknown, ApiResponse>(fileApi + path, data, config)
  return response.msg || fallback
}

function withAttachment<T extends DevProcessItem>(process: T) {
  const attachment = process as T & { attachPath?: string }
  return { ...process, hasAttach: process.hasAttach ?? Boolean(attachment.attachPath || process.attachName) }
}

const changeLabels: Record<string, string> = {
  terminate: '终止本线',
  reassign: '更换开发人员',
  update: '修改任务',
}

export function createMyTaskHandlers(navigation: Pick<MyTaskDataHandlers, 'openTaskDetail' | 'openDispatchPage'>): MyTaskDataHandlers {
  return {
    async fetchMyDevTasks(tab) {
      const tasks = await list<DevTaskItem>('/devtask/myTasks', { tab })
      return flattenMyDevTasks(tasks, tab).map(withAttachment)
    },
    async fetchDataGroupTasks(tab) {
      const processes = await list<DevProcessItem>('/req/myTasks', { status: tab === 'dataDone' ? '2' : '0' })
      return processes.filter((process) => process.lineType === 'data').map(withAttachment)
    },
    completeProcess({ processId, lineType, remark, file }) {
      const data = new FormData()
      data.append('processId', processId)
      if (lineType !== 'data') {
        if (remark) data.append('remark', remark)
        if (file) data.append('file', file)
      }
      return write('/req/process/complete', data, lineType === 'data' ? '已完成' : '已提交')
    },
    async fetchDispatcherTasks() {
      return (await read<DispatcherTasksData>('/req/dispatcher/tasks')) ?? {
        pendingAssign: [], pendingSubAssign: [], reassignable: [],
        reworkableSystem: [], reworkableIndustrial: [], myGroups: [],
      }
    },
    async fetchPendingDispatch(groups) {
      const rows = await Promise.all(groups.map(async (groupCode) =>
        (await list<PendingDispatchItem>('/devtask/pendingDispatch', { groupCode }))
          .map((row) => ({ ...row, groupCode: row.groupCode || groupCode })),
      ))
      return rows.flat()
    },
    async fetchUpperVerifyTasks() {
      const tasks = await list<DevTaskItem>('/devtask/pendingUpperVerify')
      return tasks.map((task) => ({ ...task, processes: (task.processes ?? []).map(withAttachment) }))
    },
    verifyProcess: (payload) => write('/req/process/verify', { ...payload }, payload.pass ? '已通过' : '已退回'),
    fetchDevUsers: (groupCode) => list<DevUserOption>(`/req/devUsers/${id(groupCode)}`),
    reassignProcess: (payload) => write('/devtask/reassignProcess', { ...payload }, '已换人'),
    terminateLine: (payload) => write('/req/assign/terminate', { ...payload }, '已终止本线'),
    async fetchReqReport(fileId, taskId) {
      const report = await read<ReqReportData>(`/req/report/${id(fileId)}`, { taskId: taskId || undefined })
      if (!report) throw new Error('未找到报告')
      return { ...report, taskId }
    },
    downloadProcessAttach: (process) =>
      downloadFileResponse(`/req/report/attach/${id(process.processId)}`, process.attachName || '工序附件'),
    downloadReportZip: (report) => downloadFileResponse(report.taskId
      ? `/req/task/attachZip/${id(report.taskId)}`
      : `/req/report/download/${id(report.fileId)}`, `${report.fileName || '报告附件'}.zip`),
    async downloadRequirementFile(fileId, fileName) {
      if (!hasRealFileId(fileId)) throw new Error('该任务没有需求表')
      await downloadFileResponse(`/download/${id(fileId)}`, fileName || '需求表')
    },
    async fetchReworkProcesses(fileId, { taskId, assignId, processLevel }) {
      if (!hasRealFileId(fileId)) return []
      const rows = (await list<DevProcessItem>(`/req/process/list/${id(fileId)}`))
        .filter((process) => taskId ? process.taskId === taskId : !!assignId && process.assignId === assignId)
        .filter((process) => !processLevel || process.status === '2'
          || (process.status === '9' && /^【不适用】/.test(process.devRemark || '')))
        .sort((first, second) => first.seqNo - second.seqNo)
      const points = new Map<string, { processId: string; processName: string; seqNo: number }>()
      for (const process of rows) {
        const processId = taskId ? process.processCode : process.processId
        if (processId && !points.has(processId)) {
          points.set(processId, { processId, processName: process.processName || process.processCode, seqNo: process.seqNo })
        }
      }
      return [...points.values()]
    },
    submitRework({ taskId, assignId, processLevel, fromProcessId, newDevUserId, remark }) {
      const shared = { newDevUserId, remark }
      if (processLevel && taskId) {
        return write('/req/assign/reworkProcess', { ...shared, taskId, processCode: fromProcessId }, '已提交返工')
      }
      if (taskId) {
        return write('/req/assign/reworkTask', { ...shared, taskId, fromProcessCode: fromProcessId }, '已提交返工')
      }
      if (assignId && !processLevel) {
        return write('/req/assign/rework', { ...shared, assignId, fromProcessId }, '已提交返工')
      }
      return Promise.reject(new Error('缺少返工任务'))
    },
    searchTempFiles: (keyword) => list<TempSearchFileItem>('/devtask/searchFiles', { keyword }),
    async fetchAdminAllTasks({ pageNum, pageSize, group, filter }) {
      const response = await read<AdminAllTasksResult>('/devtask/admin/all', {
        pageNum, pageSize, groupCodes: group,
        keyword: filter.keyword || undefined,
        categories: filter.categories.join(',') || undefined,
        developUserId: filter.developUserId || undefined,
        finishBegin: filter.finishRange?.[0],
        finishEnd: filter.finishRange?.[1],
        sortBy: filter.sortBy || undefined,
      })
      return { tasks: response?.tasks ?? [], dataProcesses: response?.dataProcesses ?? [], hasMore: !!response?.hasMore }
    },
    async fetchClosingTasks() {
      const response = await service.get<unknown, { rows: DevTaskItem[] }>(`${fileApi}/devtask/list`, {
        params: { statusIn: '20,30', pageNum: 1, pageSize: 200 },
      })
      return response.rows ?? []
    },
    async fetchTaskDetail(taskId) {
      const pathId = id(taskId)
      const [task, logs] = await Promise.all([
        read<DevTaskItem & { files?: TaskDetailFileItem[] }>(`/devtask/taskFiles/${pathId}`),
        list<{ logId: string; changedTime: string; changedBy: string; changeType: string }>(`/devtask/changeLogs/${pathId}`),
      ])
      if (!task) return null
      const { files = [], processes = [], ...fields } = task
      return {
        task: fields, files, processes: processes.map(withAttachment),
        changeLogs: logs.map((log) => ({
          id: log.logId, operTime: formatDateTime(log.changedTime), operBy: log.changedBy,
          summary: changeLabels[log.changeType] || '任务变更',
        })),
      }
    },
    ...navigation,
  }
}
