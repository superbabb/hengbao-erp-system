import type { AxiosResponse } from 'axios'
import service, { type ApiResponse, type RequestConfig } from '@/utils/request'
import type {
  AuditUserOption,
  DirTreeNode,
  ManageDataHandlers,
  ManageListResult,
  RequirementTimelineData,
  RequirementVersionItem,
  UploadBatchItemResult,
  UploadBatchPayload,
  UploadDraftFile,
  UploadVersionResult,
} from '@/views/requirements/manage.types'

const fileApi = '/system/file'
const fileUrl = (id: string) => encodeURIComponent(id)
const uploadConfig = { timeout: 0, headers: { 'Content-Type': undefined } }
const maxFileBytes = 512 * 1024 ** 2
const maxBatchBytes = 2 * 1024 ** 3

function request<T = ApiResponse>(url: string, config?: RequestConfig): Promise<T> {
  return service.request<unknown, T>({ url: fileApi + url, ...config }) as Promise<T>
}

function readArray<T>(path: string): Promise<T[]> {
  return request<ApiResponse<T[]>>(path).then((response) => response.data ?? [])
}

function attachmentName(header: unknown, fallback: string): string {
  if (typeof header !== 'string') return fallback
  const encoded = header.match(/filename\*\s*=\s*UTF-8''([^;]+)/i)?.[1]
  if (encoded) {
    try {
      return decodeURIComponent(encoded.trim().replace(/^"|"$/g, ''))
    } catch {
      return fallback
    }
  }
  return header.match(/filename\s*=\s*(?:"([^"]+)"|([^;]+))/i)?.slice(1).find(Boolean)?.trim() || fallback
}

export async function downloadFileResponse(path: string, fallback: string, data?: { fileIds: string[] } | URLSearchParams) {
  const response = await request<AxiosResponse<Blob>>(path, {
    method: data ? 'post' : 'get',
    data,
    headers: data instanceof URLSearchParams ? { 'Content-Type': 'application/x-www-form-urlencoded' } : undefined,
    timeout: 0,
    responseType: 'blob',
  })
  if (!response.data.size) throw new Error('下载内容为空')
  const url = URL.createObjectURL(response.data)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = attachmentName(response.headers['content-disposition'], fallback)
  anchor.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

function uploadPath(draft: UploadDraftFile, payload: UploadBatchPayload) {
  const fileName = draft.baseName.trim() + (draft.ext ? `.${draft.ext}` : '')
  const directories = draft.relativePath.replace(/\\/g, '/').split('/').slice(0, -1)
  return [
    ...(payload.mode === 'folder' ? directories.slice(payload.stripTopLevel ? 1 : 0) : []),
    fileName,
  ].join('/')
}

async function uploadBatch(payload: UploadBatchPayload): Promise<UploadBatchItemResult[]> {
  const entries = payload.files.map((draft) => ({
    draft,
    path: uploadPath(draft, payload),
  }))
  const results = entries.map(({ draft, path }) => ({
    fileName: path.split('/').at(-1) || draft.file.name,
    relativePath: path,
    code: 500,
    message: draft.size > maxFileBytes ? '单文件不能超过 512 MB' : '未上传',
    skipped: false,
  }))
  const batches: Array<number[]> = []
  let batch: number[] = []
  let bytes = 0
  entries.forEach(({ draft }, index) => {
    if (draft.size > maxFileBytes) return
    if (batch.length === 50 || bytes + draft.size > maxBatchBytes) {
      batches.push(batch)
      batch = []
      bytes = 0
    }
    batch.push(index)
    bytes += draft.size
  })
  if (batch.length) batches.push(batch)

  const isRoot = !payload.parentId || payload.parentId === 'root'
  for (const indexes of batches) {
    const data = new FormData()
    data.append('projectName', payload.projectName)
    data.append('remark', payload.remark)
    payload.tags.forEach((tag) => data.append('tags', tag))
    data.append('parentPath', payload.parentPath)
    if (!isRoot) data.append('parentId', payload.parentId)
    if (payload.mode === 'folder') {
      data.append('isFolder', 'true')
      data.append('skipDuplicateCheck', 'true')
    }
    indexes.forEach((index) => {
      const entry = entries[index]!
      data.append('files', entry.draft.file, entry.path)
    })
    try {
      const response = await request<ApiResponse<Array<ApiResponse & { skipped?: boolean; message?: string }>>>(
        isRoot ? '/upload/batch' : '/upload/batchInDirectory',
        { ...uploadConfig, method: 'post', data },
      )
      indexes.forEach((index, position) => {
        const item = response.data?.[position]
        Object.assign(results[index]!, {
          code: item?.code ?? 500,
          skipped: item?.skipped === true,
          message: item?.message || item?.msg || '上传结果未确认',
        })
      })
    } catch (error) {
      indexes.forEach((index) => {
        results[index]!.message = error instanceof Error ? error.message : '上传结果未确认'
      })
      break
    }
  }
  return results
}

export function createManageHandlers(openReplacePage: () => void): ManageDataHandlers {
  return {
    async fetchList(query) {
      return request<ManageListResult>('/list', {
        params: {
          fileName: query.keyword,
          parentId: query.parentId,
          'params[parentPath]': query.parentPath === '/' ? '/' : query.parentPath.replace(/\/+$/, ''),
          'params[hideInvalid]': query.hideInvalid,
        },
      })
    },
    fetchVersions: (id) => readArray<RequirementVersionItem>(`/version/list/${fileUrl(id)}`),
    async fetchTimeline(id) {
      const response = await request<ApiResponse<RequirementTimelineData>>(`/req/timeline/${fileUrl(id)}`, {
        params: { scope: 'public' },
      })
      return response.data ?? { checks: [], logs: [] }
    },
    fetchDirTree: () => readArray<DirTreeNode>('/dirTree'),
    async fetchAuditUsers() {
      const users = await readArray<AuditUserOption>('/audit/users')
      return users.map((user) => ({ ...user, userId: String(user.userId) }))
    },
    async fetchBusinessTags() {
      const response = await service.get<unknown, ApiResponse<Array<{ dictLabel: string; dictValue: string }>>>(
        '/system/dict/data/type/sys_business_type',
      )
      return (response.data ?? []).map((item) => ({ label: item.dictLabel, value: item.dictValue }))
    },
    async createFolder({ parentPath, ...folder }) {
      await request('/folder', { method: 'post', data: { ...folder, params: { parentPath } } })
    },
    uploadBatch,
    async uploadNewVersion(payload) {
      if (payload.file.size > maxFileBytes) throw new Error('单文件不能超过 512 MB')
      const data = new FormData()
      data.append('file', payload.file)
      data.append('fileId', payload.fileId)
      data.append('versionDesc', payload.versionDesc)
      data.append('tags', payload.tags.join(','))
      return request<UploadVersionResult>('/upload/version', { ...uploadConfig, method: 'post', data })
    },
    async updateTags(payload) {
      if (payload.targetType === 'version' && !payload.versionId) throw new Error('缺少版本 ID')
      const target = payload.versionId && payload.targetType === 'version'
        ? `/tag/version/${fileUrl(payload.versionId)}`
        : `/tag/${fileUrl(payload.fileId)}`
      await request(target, { method: 'put', data: { tags: payload.tags } })
    },
    async movePath(payload) {
      await request(`/move/${fileUrl(payload.fileId)}`, {
        method: 'put',
        params: { targetPath: payload.targetPath },
      })
    },
    async submitInvalidAudit(payload) {
      await request('/audit', { method: 'post', data: payload })
    },
    async restoreFile(row) {
      await request(`/restore/${fileUrl(row.fileId)}`, { method: 'put' })
    },
    async restoreVersion(version) {
      await request(`/version/restore/${fileUrl(version.versionId)}`, { method: 'put' })
    },
    async deleteFile(row) {
      await request(`/${fileUrl(row.fileId)}`, { method: 'delete' })
    },
    async deleteFolder(row) {
      await request(`/folder/${fileUrl(row.fileId)}`, { method: 'delete' })
    },
    async batchDelete(rows) {
      if (rows.some((row) => row.isFolder === '1')) throw new Error('目录请单独删除')
      await request('/batchRemove', { method: 'post', data: rows.map((row) => row.fileId), timeout: 0 })
      return { message: '批量删除请求已处理' }
    },
    async deleteVersion(version) {
      await request(`/version/${fileUrl(version.versionId)}`, { method: 'delete' })
      const remaining = await readArray<RequirementVersionItem>(`/version/list/${fileUrl(version.fileId)}`)
      return { fileDeleted: remaining.length === 0 }
    },
    downloadFile: (row) => downloadFileResponse(`/download/${fileUrl(row.fileId)}`, row.isFolder === '1'
      ? `${row.fileName}.zip`
      : row.currentVersionOriginalName || row.fileName),
    batchDownload: (rows) => downloadFileResponse('/download/batch', '文件打包下载.zip', {
      fileIds: rows.map((row) => row.fileId),
    }),
    downloadVersion: (version) => downloadFileResponse(`/download/version/${fileUrl(version.versionId)}`,
      version.originalName || version.fileName),
    openReplacePage,
  }
}
