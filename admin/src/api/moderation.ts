// 后台留言与评论治理、敏感词管理（server：moderation.controller.AdminModerationController）。
// 权限：查看 comment:view；复核/下架/恢复 comment:moderate；敏感词维护 sensitive-word:manage。
import { http } from './http'

export type ModerationItemType = 'guestbook_post' | 'comment'
export type ModerationSource = 'guestbook_post' | 'guestbook_comment' | 'article_comment'
export type ModerationStatus = 'approved' | 'hidden'
export type ReviewStatus = 'pending' | 'reviewed'

export const SOURCE_LABELS: Record<ModerationSource, string> = {
  guestbook_post: '留言板主留言',
  guestbook_comment: '留言板回复',
  article_comment: '文章评论',
}

export const STATUS_LABELS: Record<ModerationStatus, string> = {
  approved: '公开中',
  hidden: '已下架',
}

export const REVIEW_LABELS: Record<ReviewStatus, string> = {
  pending: '待复核',
  reviewed: '已复核',
}

export const HIDE_REASON_MAX = 255
export const SENSITIVE_WORD_MAX = 50

export interface ModerationItem {
  itemType: ModerationItemType
  id: number
  source: ModerationSource
  targetId: number | null
  targetTitle: string | null
  targetStatus: string | null
  targetLink: string | null
  categoryId: number | null
  categoryName: string | null
  memberId: number
  authorRealName: string
  authorDisplayName: string
  content: string
  status: ModerationStatus
  reviewStatus: ReviewStatus
  reviewedAt: string | null
  reviewerName: string | null
  hideReason: string | null
  createTime: string | null
}

export interface ModerationQueuePage {
  records: ModerationItem[]
  total: number
  page: number
  size: number
  pendingCount: number
}

export interface ModerationQuery {
  source?: string
  status?: string
  reviewStatus?: string
  keyword?: string
  page: number
  size: number
}

export interface SensitiveWordItem {
  id: number
  word: string
  createTime: string | null
  updateTime: string | null
}

export const moderationApi = {
  items: (q: ModerationQuery) => http.get<ModerationQueuePage>('/admin/moderation/items', { ...q }),
  review: (itemType: ModerationItemType, id: number) =>
    http.post<ModerationItem>(`/admin/moderation/${itemType}/${id}/review`),
  hide: (itemType: ModerationItemType, id: number, reason?: string) =>
    http.post<ModerationItem>(`/admin/moderation/${itemType}/${id}/hide`, reason ? { reason } : {}),
  restore: (itemType: ModerationItemType, id: number) =>
    http.post<ModerationItem>(`/admin/moderation/${itemType}/${id}/restore`),
  sensitiveWords: (keyword?: string) =>
    http.get<SensitiveWordItem[]>('/admin/moderation/sensitive-words', { keyword }),
  createSensitiveWord: (word: string) =>
    http.post<SensitiveWordItem>('/admin/moderation/sensitive-words', { word }),
  updateSensitiveWord: (id: number, word: string) =>
    http.put<SensitiveWordItem>(`/admin/moderation/sensitive-words/${id}`, { word }),
  deleteSensitiveWord: (id: number) => http.delete<void>(`/admin/moderation/sensitive-words/${id}`),
}
