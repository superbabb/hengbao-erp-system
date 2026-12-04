import request, { type ApiResponse } from '@/utils/request'

export type HomeIdentityKey =
  | 'devSystem'
  | 'devIndustrial'
  | 'dispatchSystem'
  | 'dispatchIndustrial'
  | 'data'

export interface HomeSubmitterCounts {
  auditing?: number
  rejected?: number
  archived?: number
  done?: number
}

export interface HomeAuditorCounts {
  pending?: number
  toAssign?: number
  toInvalid?: number
}

export interface HomeSummaryData {
  role?: 'submitter' | 'auditor' | 'developer' | 'none' | string
  identities?: string[]
  counts?: Record<string, Record<string, number>>
  submitter?: HomeSubmitterCounts
  auditor?: HomeAuditorCounts
}

export type HomeSummaryResponse = ApiResponse<HomeSummaryData>

export function getHomeSummaryApi(): Promise<HomeSummaryResponse> {
  return request({
    url: '/system/file/home/summary',
    method: 'get',
  }) as unknown as Promise<HomeSummaryResponse>
}
