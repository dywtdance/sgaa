// 系统管理接口：后台账号、角色、菜单、操作日志、服务监控（server：system.controller）。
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

// ---------------------------------------------------------------- 服务监控
// 容量单位是字节，比例是 0–1 的小数，取不到的数值为 -1，时长单位是秒（server：system.dto.MonitorDto）。

export interface MonitorServer {
  os: string
  cpuModel: string
  logicalCores: number
  physicalCores: number
  cpuUsage: number
  load1: number
  load5: number
  load15: number
  memoryTotal: number
  memoryUsed: number
  swapTotal: number
  swapUsed: number
  uptime: number
}

export interface MonitorProcess {
  pid: number
  /** jar 的版本号；本机从 IDE 启动时为 null */
  version: string | null
  jarName: string | null
  /** jar 文件的修改时间，即最近一次发布的时间 */
  deployedAt: string | null
  profiles: string[]
  javaVersion: string
  vmName: string
  startedAt: string
  uptime: number
  cpuUsage: number
  /** 进程实际占用的物理内存，取不到为 -1 */
  residentMemory: number
  heapUsed: number
  heapCommitted: number
  heapMax: number
  nonHeapUsed: number
  threads: number
  peakThreads: number
  daemonThreads: number
  loadedClasses: number
  gcCount: number
  gcTimeMs: number
}

export interface MonitorDisk {
  mount: string
  type: string
  total: number
  used: number
  available: number
  usage: number
}

export interface MonitorPool {
  active: number
  idle: number
  total: number
  max: number
  waiting: number
}

export interface MonitorDependency {
  name: string
  status: 'up' | 'warn' | 'down'
  detail: string
  latencyMs: number | null
}

export interface MonitorSnapshot {
  sampledAt: string
  server: MonitorServer | null
  serverError: string | null
  process: MonitorProcess
  disks: MonitorDisk[]
  pool: MonitorPool | null
  dependencies: MonitorDependency[]
}

export const monitorApi = {
  snapshot: () => http.get<MonitorSnapshot>('/admin/monitor'),
}
