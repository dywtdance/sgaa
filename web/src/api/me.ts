// 个人中心接口（server：member.controller.MemberCenterController）。
// 所有接口均要求认证会员（MEMBER_APPROVED），只返回与修改当前登录会员本人数据。
import { http } from './http'
import type { ArticleCard } from './articles'
import type { MemberStatus } from './auth'
import type { PageResult } from './notifications'

export interface MeSummary {
  registrationCount: number
  favoriteCount: number
  contentCount: number
}

export interface MyRegistrationItem {
  registrationId: number
  eventId: number
  eventTitle: string
  categoryName: string | null
  location: string | null
  startTime: string
  endTime: string
  attendees: number
  checkedIn: boolean
  phase: 'open' | 'full' | 'deadline' | 'ended'
  phaseText: string
  canCancel: boolean
  registeredAt: string
}

export type MyContentKind = 'guestbook_post' | 'guestbook_comment' | 'article_comment'

export interface MyContentItem {
  kind: MyContentKind
  id: number
  content: string
  status: 'approved' | 'hidden'
  statusText: string
  hideReason: string | null
  categoryName: string | null
  targetTitle: string
  targetLink: string | null
  createTime: string
}

export interface MyProfile {
  id: number
  username: string
  nickname: string
  realName: string
  gradYear: number
  major: string
  phone: string
  email: string
  emailVerified: boolean
  bio: string
  wechatBound: boolean
  status: MemberStatus
  avatarUrl: string | null
}

export interface AvatarResult {
  avatarFileId: number | null
  avatarUrl: string | null
}

export interface UpdateProfileForm {
  nickname: string
  major: string
  phone: string
  bio: string
}

export const meApi = {
  summary: () => http.get<MeSummary>('/me/summary'),
  registrations: (page: number, size = 20) =>
    http.get<PageResult<MyRegistrationItem>>('/me/registrations', { page, size }),
  favorites: (page: number, size = 20) =>
    http.get<PageResult<ArticleCard>>('/me/favorites', { page, size }),
  contents: (page: number, size = 20) =>
    http.get<PageResult<MyContentItem>>('/me/contents', { page, size }),
  profile: () => http.get<MyProfile>('/me/profile'),
  updateProfile: (form: UpdateProfileForm) => http.put<MyProfile>('/me/profile', form),
  uploadAvatar: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return http.upload<AvatarResult>('/me/avatar', form)
  },
  deleteAvatar: () => http.delete<AvatarResult>('/me/avatar'),
}
