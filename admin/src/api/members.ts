// 会员管理接口（server：member.controller.AdminMemberController）。
import { http } from './http'
import type { PageResult, TempPassword } from './system'

export type MemberStatus = 'pending' | 'approved' | 'rejected' | 'disabled'

export interface MemberItem {
  id: number
  username: string
  nickname: string
  realName: string
  gradYear: number
  major: string
  phone: string | null
  email: string | null
  status: MemberStatus
  submittedAt: string
  approvedAt: string | null
  wechatBound: boolean
}

export interface MemberAuditLog {
  id: number
  action: string
  fromStatus: string | null
  toStatus: string | null
  reason: string | null
  /** 后台操作人；会员自己提交时为空 */
  operator: string | null
  /** 提交时的届别与专业（JSON） */
  snapshot: string | null
  createTime: string
}

export interface MemberDetail extends Omit<MemberItem, 'wechatBound'> {
  studentNo: string | null
  emailVerified: boolean
  recommender: string | null
  applyNote: string | null
  rejectReason: string | null
  lastLoginTime: string | null
  createTime: string
  wechat: { subscribed: boolean; boundAt: string } | null
  logs: MemberAuditLog[]
}

export type MemberContact = Pick<MemberDetail, 'phone' | 'email' | 'studentNo'>

export const memberApi = {
  page: (query: { keyword?: string; status?: string; gradYear?: number; page: number; size: number }) =>
    http.get<PageResult<MemberItem>>('/admin/members', query),
  detail: (id: number) => http.get<MemberDetail>(`/admin/members/${id}`),
  contact: (id: number) => http.post<MemberContact>(`/admin/members/${id}/contact`),
  approve: (id: number) => http.post<void>(`/admin/members/${id}/approve`),
  reject: (id: number, reason: string) => http.post<void>(`/admin/members/${id}/reject`, { reason }),
  disable: (id: number, reason: string | null) => http.post<void>(`/admin/members/${id}/disable`, { reason }),
  restore: (id: number) => http.post<void>(`/admin/members/${id}/restore`),
  /** 生成临时密码（72 小时有效），同时以站内信发给会员；返回值只此一次 */
  resetPassword: (id: number) => http.post<TempPassword>(`/admin/members/${id}/reset-password`),
}

export const memberStatusLabels: Record<MemberStatus, string> = {
  pending: '待审核',
  approved: '已认证',
  rejected: '已驳回',
  disabled: '已停用',
}

export const memberActionLabels: Record<string, string> = {
  submit: '提交申请',
  resubmit: '重新提交',
  approve: '审核通过',
  reject: '驳回',
  disable: '停用',
  restore: '恢复',
  reset_password: '重置密码',
  rebind_wechat: '换绑微信',
}
