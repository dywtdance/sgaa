// 当前后台账号的通知（server：notify.controller.AdminNotificationController）。
// 能看到哪些通知由账号的权限决定，例如新的认证申请只发给有“审核认证申请”权限的人。
import { http } from './http'
import type { PageResult } from './system'

export interface AdminNotification {
  id: number
  /** 事件编码，如 member.applied */
  type: string
  title: string
  content: string
  /** 点击后跳转的后台路径，可为空 */
  link: string | null
  read: boolean
  createTime: string
}

export const notificationApi = {
  page: (page: number, size = 20) =>
    http.get<PageResult<AdminNotification>>('/admin/me/notifications', { page, size }),
  unreadCount: () => http.get<{ count: number }>('/admin/me/notifications/unread-count'),
  /** 不传 ids 表示全部已读 */
  markRead: (ids?: number[]) => http.post<void>('/admin/me/notifications/read', ids ? { ids } : {}),
}
