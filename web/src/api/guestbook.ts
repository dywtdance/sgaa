// 前台留言板（server：interaction.controller.GuestbookController）。
// 列表、详情、主题标签与回复列表游客可调用；发布留言与回复只对认证会员开放，其他人后端返回 401 / 40301 / 40302。
import { http } from './http'
import type { PageResult } from './notifications'

export interface GuestbookCategory {
  id: number
  name: string
}

export interface GuestbookComment {
  id: number
  authorName: string
  authorAvatarUrl: string | null
  /** 作者同时是在用的后台账号，显示「管理员」标记 */
  staff: boolean
  mine: boolean
  content: string
  createTime: string
}

export interface GuestbookPost {
  id: number
  categoryId: number | null
  categoryName: string | null
  authorName: string
  authorAvatarUrl: string | null
  staff: boolean
  mine: boolean
  content: string
  commentCount: number
  comments: GuestbookComment[]
  createTime: string
}

export interface GuestbookQuery {
  categoryId?: number | null
  page: number
  size?: number
}

export const GUESTBOOK_MAX = 500

export const guestbookApi = {
  categories: () => http.get<GuestbookCategory[]>('/guestbook/categories'),
  page: (q: GuestbookQuery) =>
    http.get<PageResult<GuestbookPost>>('/guestbook', {
      categoryId: q.categoryId,
      page: q.page,
      size: q.size ?? 15,
    }),
  detail: (id: number) => http.get<GuestbookPost>(`/guestbook/${id}`),
  comments: (id: number, page: number, size = 20) =>
    http.get<PageResult<GuestbookComment>>(`/guestbook/${id}/comments`, { page, size }),
  createPost: (categoryId: number | null, content: string) =>
    http.post<GuestbookPost>('/guestbook', { categoryId, content }),
  createComment: (postId: number, content: string) =>
    http.post<GuestbookComment>(`/guestbook/${postId}/comments`, { content }),
}
