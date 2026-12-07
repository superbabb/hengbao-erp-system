import type { AxiosResponse } from 'axios'
import service, { type ApiResponse } from '@/utils/request'

export interface SvnResourceItem {
  url: string
  path: string
  name: string
  ext: string
}

export interface SvnDirEntry {
  name: string
  path: string
  directory: boolean
  ext: string
  size: number
  lastModified?: string
}

export interface SvnListData {
  url: string
  path: string
  entries: SvnDirEntry[]
}

export interface SvnArchiveEntry {
  name: string
  directory: boolean
  size: number
}

export interface SvnArchiveData {
  name: string
  count: number
  entries: SvnArchiveEntry[]
}

export interface SvnTextData {
  name: string
  content: string
  limit: number
}

const prefix = '/system/file/svn'

export const svnApi = {
  remark: (remark: string) =>
    service
      .get<unknown, ApiResponse<SvnResourceItem[]>>(`${prefix}/remark`, { params: { remark } })
      .then((res) => res.data ?? []),
  list: (url: string) =>
    service
      .get<unknown, ApiResponse<SvnListData>>(`${prefix}/list`, { params: { url } })
      .then((res) => res.data),
  archive: (url: string) =>
    service
      .get<unknown, ApiResponse<SvnArchiveData>>(`${prefix}/archive`, { params: { url } })
      .then((res) => res.data),
  text: (url: string) =>
    service
      .get<unknown, ApiResponse<SvnTextData>>(`${prefix}/text`, { params: { url } })
      .then((res) => res.data),
  downloadBlob: (url: string, inline: boolean) =>
    service
      .get<unknown, AxiosResponse<Blob>>(`${prefix}/download`, {
        params: { url, inline: inline ? '1' : '0' },
        responseType: 'blob',
        timeout: 0,
      })
      .then((res) => res.data),
}
