import service, { type ApiResponse } from '@/utils/request'

type Query = Record<string, string | number | undefined>

export interface SysPage<T> {
  rows: T[]
  total: string | number
}

export interface SysRoleRecord {
  roleId: number
  roleName: string
  roleKey: string
  roleSort: number
  status: '0' | '1'
  remark?: string
  createTime?: string
  flag?: boolean
  admin?: boolean
}

export interface SysUserRecord {
  userId: number
  userName: string
  nickName: string
  phonenumber?: string
  email?: string
  sex?: '0' | '1' | '2'
  status: '0' | '1'
  remark?: string
  createTime?: string
  roles?: SysRoleRecord[]
  roleIds?: number[]
  admin?: boolean
}

export interface UserDetailResponse extends ApiResponse<SysUserRecord> {
  roles?: SysRoleRecord[]
  roleIds?: number[]
}

export interface UserAuthRoleResponse extends ApiResponse {
  user?: SysUserRecord
  roles?: SysRoleRecord[]
}

export interface SaveUserPayload {
  userId?: number
  userName?: string
  nickName: string
  password?: string
  phonenumber?: string
  email?: string
  sex?: '0' | '1' | '2'
  status: '0' | '1'
  roleIds: number[]
  remark?: string
}

export interface SaveRolePayload {
  roleId?: number
  roleName: string
  roleKey: string
  roleSort: number
  status: '0' | '1'
  remark?: string
  menuIds?: number[]
  deptIds?: number[]
}

const enc = encodeURIComponent

export const systemApi = {
  // 用户管理
  listUsers: (params: Query) =>
    service.get<unknown, SysPage<SysUserRecord>>('/system/user/list', { params }),
  getUser: (userId?: number | string) =>
    service.get<unknown, UserDetailResponse>(`/system/user/${userId !== undefined && userId !== '' ? enc(String(userId)) : ''}`),
  addUser: (data: SaveUserPayload) =>
    service.post<unknown, ApiResponse>('/system/user', data),
  updateUser: (data: SaveUserPayload) =>
    service.put<unknown, ApiResponse>('/system/user', data),
  deleteUser: (userId: number | string) =>
    service.delete<unknown, ApiResponse>(`/system/user/${enc(String(userId))}`),
  resetUserPwd: (userId: number | string, password: string) =>
    service.put<unknown, ApiResponse>('/system/user/resetPwd', { userId, password }),
  changeUserStatus: (userId: number | string, status: '0' | '1') =>
    service.put<unknown, ApiResponse>('/system/user/changeStatus', { userId, status }),
  getUserAuthRole: (userId: number | string) =>
    service.get<unknown, UserAuthRoleResponse>(`/system/user/authRole/${enc(String(userId))}`),
  updateUserAuthRole: (userId: number | string, roleIds: number[]) =>
    service.put<unknown, ApiResponse>('/system/user/authRole', undefined, {
      params: { userId, roleIds: roleIds.join(',') },
    }),

  // 角色管理
  listRoles: (params: Query) =>
    service.get<unknown, SysPage<SysRoleRecord>>('/system/role/list', { params }),
  getRole: (roleId: number | string) =>
    service.get<unknown, ApiResponse<SysRoleRecord>>(`/system/role/${enc(String(roleId))}`),
  addRole: (data: SaveRolePayload) =>
    service.post<unknown, ApiResponse>('/system/role', data),
  updateRole: (data: SaveRolePayload) =>
    service.put<unknown, ApiResponse>('/system/role', data),
  deleteRole: (roleId: number | string) =>
    service.delete<unknown, ApiResponse>(`/system/role/${enc(String(roleId))}`),
  changeRoleStatus: (roleId: number | string, status: '0' | '1') =>
    service.put<unknown, ApiResponse>('/system/role/changeStatus', { roleId, status }),
  allocatedUsers: (params: Query) =>
    service.get<unknown, SysPage<SysUserRecord>>('/system/role/authUser/allocatedList', { params }),
  unallocatedUsers: (params: Query) =>
    service.get<unknown, SysPage<SysUserRecord>>('/system/role/authUser/unallocatedList', { params }),
  cancelRoleUser: (roleId: number | string, userId: number | string) =>
    service.put<unknown, ApiResponse>('/system/role/authUser/cancel', { roleId, userId }),
  selectRoleUsers: (roleId: number | string, userIds: Array<number | string>) =>
    service.put<unknown, ApiResponse>('/system/role/authUser/selectAll', undefined, {
      params: { roleId, userIds: userIds.join(',') },
    }),
}
