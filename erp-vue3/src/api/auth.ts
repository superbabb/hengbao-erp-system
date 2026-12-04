import request, { type ApiResponse } from '@/utils/request'

export interface LoginPayload {
  username: string
  password: string
}

export interface LoginResult extends ApiResponse {
  token: string
}

export interface UserProfile {
  userId?: number
  userName?: string
  nickName?: string
  avatar?: string
  dept?: { deptName?: string }
  [key: string]: unknown
}

export interface GetInfoResult extends ApiResponse {
  user: UserProfile
  roles: string[]
  permissions: string[]
  isDefaultModifyPwd?: boolean
  isPasswordExpired?: boolean
}

export interface BackendRouterVo {
  name?: string
  path?: string
  hidden?: boolean
  redirect?: string
  component?: string
  query?: string
  alwaysShow?: boolean
  meta?: {
    title?: string
    icon?: string
    noCache?: boolean
    link?: string | null
  }
  children?: BackendRouterVo[]
}

export interface GetRoutersResult extends ApiResponse<BackendRouterVo[]> {
  data: BackendRouterVo[]
}

export function loginApi(payload: LoginPayload): Promise<LoginResult> {
  return request({
    url: '/login',
    method: 'post',
    headers: { isToken: false },
    data: payload,
  }) as unknown as Promise<LoginResult>
}

export function getInfoApi(): Promise<GetInfoResult> {
  return request({
    url: '/getInfo',
    method: 'get',
  }) as unknown as Promise<GetInfoResult>
}

export function getRoutersApi(): Promise<GetRoutersResult> {
  return request({
    url: '/getRouters',
    method: 'get',
  }) as unknown as Promise<GetRoutersResult>
}

export function logoutApi(): Promise<ApiResponse> {
  return request({
    url: '/logout',
    method: 'post',
  }) as unknown as Promise<ApiResponse>
}
