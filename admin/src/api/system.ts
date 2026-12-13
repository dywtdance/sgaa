// 系统管理接口：后台账号、角色、菜单、操作日志（server：system.controller）。
import { http } from './http'

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export type Status = 'enabled' | 'disabled'

// ---------------------------------------------------------------- 后台账号

export interface RoleRef {
  id: number
  code: string
  name: string
}

export interface SysUser {
  id: number
  username: string
  realName: string
  phone: string | null
  memberId: number | null
  status: Status
  mustChangePassword: boolean
  lastLoginTime: string | null
  lastLoginIp: string | null
  roles: RoleRef[]
  createTime: string
}

export interface SysUserCreate {
  username: string
  realName: string
  phone: string | null
  memberId: number | null
  roleIds: number[]
}

export interface SysUserUpdate {
  realName: string
  phone: string | null
  memberId: number | null
}

/** 新建账号、重置密码后返回的临时密码，只显示这一次 */
export interface TempPassword {
  id: number
  username: string
  tempPassword: string
  expiresAt: string
}

export const sysUserApi = {
  page: (query: { keyword?: string; status?: string; page: number; size: number }) =>
    http.get<PageResult<SysUser>>('/admin/sys-users', query),
  create: (body: SysUserCreate) => http.post<TempPassword>('/admin/sys-users', body),
  update: (id: number, body: SysUserUpdate) => http.put<void>(`/admin/sys-users/${id}`, body),
  enable: (id: number) => http.post<void>(`/admin/sys-users/${id}/enable`),
  disable: (id: number) => http.post<void>(`/admin/sys-users/${id}/disable`),
  resetPassword: (id: number) => http.post<TempPassword>(`/admin/sys-users/${id}/reset-password`),
  assignRoles: (id: number, roleIds: number[]) => http.put<void>(`/admin/sys-users/${id}/roles`, { roleIds }),
}

// ---------------------------------------------------------------- 角色

export interface Role {
  id: number
  code: string
  name: string
  remark: string | null
  builtin: boolean
  status: Status
  sort: number
  userCount: number
}

export interface RoleDetail extends Omit<Role, 'userCount'> {
  menuIds: number[]
  permissionIds: number[]
}

export interface RoleOption {
  id: number
  code: string
  name: string
  builtin: boolean
}

export interface RoleSave {
  code?: string
  name: string
  remark: string | null
  sort: number
  status: Status
  menuIds: number[]
  permissionIds: number[]
}

export interface PermissionItem {
  id: number
  code: string
  name: string
  remark: string | null
}

export interface PermissionNode {
  id: number
  type: 'dir' | 'menu'
  name: string
  routeName: string | null
  enabled: boolean
  permissions: PermissionItem[]
  children: PermissionNode[]
}

export const roleApi = {
  list: () => http.get<Role[]>('/admin/roles'),
  options: () => http.get<RoleOption[]>('/admin/roles/options'),
  permissionTree: () => http.get<PermissionNode[]>('/admin/roles/permission-tree'),
  detail: (id: number) => http.get<RoleDetail>(`/admin/roles/${id}`),
  create: (body: RoleSave) => http.post<number>('/admin/roles', body),
  update: (id: number, body: RoleSave) => http.put<void>(`/admin/roles/${id}`, body),
  remove: (id: number) => http.delete<void>(`/admin/roles/${id}`),
}

// ---------------------------------------------------------------- 菜单

export interface MenuItem {
  id: number
  parentId: number
  type: 'dir' | 'menu'
  name: string
  icon: string | null
  routeName: string | null
  sort: number
  visible: boolean
  status: Status
  remark: string | null
  permissions: string[]
  /** 管理账号、角色、菜单的页面及其目录：不能停用或隐藏 */
  locked: boolean
  children: MenuItem[]
}

export interface MenuUpdate {
  name: string
  icon: string | null
  sort: number
  visible: boolean
  status: Status
  parentId: number | null
  remark: string | null
}

export const menuApi = {
  tree: () => http.get<MenuItem[]>('/admin/menus'),
  update: (id: number, body: MenuUpdate) => http.put<void>(`/admin/menus/${id}`, body),
}

// ---------------------------------------------------------------- 操作日志

export interface OperationLog {
  id: number
  userId: number
  username: string | null
  realName: string | null
  module: string
  action: string
  targetType: string | null
  targetId: number | null
  /** JSON 字符串 */
  detail: string | null
  ip: string | null
  createTime: string
}

export const operationLogApi = {
  page: (query: { module?: string; action?: string; from?: string; to?: string; page: number; size: number }) =>
    http.get<PageResult<OperationLog>>('/admin/operation-logs', query),
}
