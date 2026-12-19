// 前台文章（server：article.controller.ArticleController、interaction.controller.ArticleCommentController）。
// 列表、详情、记阅读、评论列表游客可调用；点赞、收藏、发表评论只对认证会员开放，其他人后端返回 401 / 40301 / 40302。
import { http } from './http'
import type { PageResult } from './notifications'

export type ArticleType = 'rich' | 'wechat'

/** 列表、相关文章、我的收藏共用的卡片 */
export interface ArticleCard {
  id: number
  type: ArticleType
  title: string
  summary: string | null
  categoryId: number | null
  categoryName: string | null
  authorName: string | null
  coverUrl: string | null
  coverThumbUrl: string | null
  publishedAt: string | null
  readMinutes: number | null
  pinned: boolean
  viewCount: number
  likeCount: number
  favoriteCount: number
  commentCount: number
}

export interface ArticleNeighbor {
  id: number
  title: string
}

export interface ArticleDetail {
  article: ArticleCard
  /** 站内富文本正文，后端保存前与输出前都已按白名单清洗，可以 v-html；公众号文章为 null */
  contentHtml: string | null
  /** 公众号原文链接，只有公众号文章有 */
  wechatUrl: string | null
  viewer: { liked: boolean; favorited: boolean }
  /** 上一篇：发布时间更早的一篇 */
  prev: ArticleNeighbor | null
  /** 下一篇：发布时间更晚的一篇 */
  next: ArticleNeighbor | null
  related: ArticleCard[]
  /** 站点设置里的公众号二维码，未上传时为 null */
  wechatQrUrl: string | null
}

export interface ArticleCategory {
  id: number
  name: string
}

export interface Reaction {
  active: boolean
  count: number
}

export interface ArticleComment {
  id: number
  authorName: string
  authorAvatarUrl: string | null
  /** 作者同时是在用的后台账号，显示「管理员」标记 */
  staff: boolean
  mine: boolean
  content: string
  createTime: string
}

export interface ArticleQuery {
  categoryId?: number | null
  keyword?: string
  /** 只看我的收藏，仅认证会员 */
  favorites?: boolean
  page: number
  size?: number
}

export const COMMENT_MAX = 500

export const articleApi = {
  page: (q: ArticleQuery) => http.get<PageResult<ArticleCard>>('/articles', {
    categoryId: q.categoryId,
    keyword: q.keyword,
    favorites: q.favorites || undefined,
    page: q.page,
    size: q.size ?? 10,
  }),
  categories: () => http.get<ArticleCategory[]>('/articles/categories'),
  detail: (id: number) => http.get<ArticleDetail>(`/articles/${id}`),
  /** 打开详情时记一次阅读；同一读者在去重窗口内重复打开不再计数 */
  view: (id: number, visitorId: string | null) =>
    http.post<{ counted: boolean; viewCount: number }>(`/articles/${id}/view`, visitorId ? { visitorId } : {}),
  like: (id: number, on: boolean) =>
    on ? http.post<Reaction>(`/articles/${id}/like`) : http.delete<Reaction>(`/articles/${id}/like`),
  favorite: (id: number, on: boolean) =>
    on ? http.post<Reaction>(`/articles/${id}/favorite`) : http.delete<Reaction>(`/articles/${id}/favorite`),
  comments: (id: number, page: number, size = 20) =>
    http.get<PageResult<ArticleComment>>(`/articles/${id}/comments`, { page, size }),
  comment: (id: number, content: string) => http.post<ArticleComment>(`/articles/${id}/comments`, { content }),
}

const VISITOR_KEY = 'sgaa_visitor'

/**
 * 游客的阅读去重标识：每个标签页一个随机串，存在 sessionStorage，关闭标签页即失效，
 * 对应 SPEC 4.3「同一次访问只计一次」。它不是登录凭据，登录后后端改按会员 id 去重。
 * 不用 crypto.randomUUID：测试站点是 HTTP 裸 IP，非安全上下文里没有这个方法。
 */
export function visitorId(): string | null {
  try {
    let id = sessionStorage.getItem(VISITOR_KEY)
    if (!id || !/^[A-Za-z0-9_-]{16,64}$/.test(id)) {
      const bytes = crypto.getRandomValues(new Uint8Array(16))
      id = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
      sessionStorage.setItem(VISITOR_KEY, id)
    }
    return id
  } catch {
    // 隐私模式等禁用存储时，后端退回按 IP 去重
    return null
  }
}
