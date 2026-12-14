// 我的通知（server：notify.controller.MemberNotificationController）。
// 临时密码改密前也能调用：微信内免密登录的会员要在这里看到管理员重置的临时密码。
import { http } from './http'

export interface NotificationItem {
  id: number
  /** 事件编码，如 member.approved、password.reset */
  type: string
  title: string
  content: string
  /** 点击后跳转的前台路径，可为空 */
  link: string | null
  read: boolean
  createTime: string
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export const notificationApi = {
  page: (page: number, size = 20) => http.get<PageResult<NotificationItem>>('/me/notifications', { page, size }),
  unreadCount: () => http.get<{ count: number }>('/me/notifications/unread-count'),
  /** 不传 ids 表示全部已读 */
  markRead: (ids?: number[]) => http.post<void>('/me/notifications/read', ids ? { ids } : {}),
}
