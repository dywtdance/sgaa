// 后台文章（server：article.controller.AdminArticleController）。
// 查看 article:view；新建、修改、预览 article:edit；上架、下架、置顶 article:publish。
import { http } from './http'
import type { UploadedImage } from './images'
import type { CategoryItem } from './site'
import type { PageResult } from './system'

export type ArticleType = 'rich' | 'wechat'
export type ArticleStatus = 'published' | 'unpublished'

export const TYPE_LABELS: Record<ArticleType, string> = {
  rich: '站内富文本',
  wechat: '公众号文章链接',
}

export const STATUS_LABELS: Record<ArticleStatus, string> = {
  published: '已上架',
  unpublished: '未上架',
}

export const WECHAT_URL_PREFIX = 'https://mp.weixin.qq.com/'
export const WECHAT_URL_ERROR = '请填写以 https://mp.weixin.qq.com/ 开头的公众号文章链接'
export const TITLE_MAX = 100
export const SUMMARY_MAX = 300
export const AUTHOR_MAX = 32

export interface AdminArticleItem {
  id: number
  type: ArticleType
  title: string
  categoryId: number | null
  categoryName: string | null
  authorName: string | null
  coverThumbUrl: string | null
  pinned: boolean
  status: ArticleStatus
  publishedAt: string | null
  viewCount: number
  likeCount: number
  favoriteCount: number
  commentCount: number
  createTime: string | null
  updateTime: string | null
}

export interface AdminArticleDetail extends Omit<AdminArticleItem, 'coverThumbUrl'> {
  summary: string | null
  cover: UploadedImage | null
  wechatUrl: string | null
  /** 已换回完整图片地址并清洗过，可直接放进编辑器 */
  contentHtml: string | null
  readMinutes: number | null
}

export interface ArticleSaveBody {
  type: ArticleType
  title: string
  summary: string
  categoryId: number | null
  coverFileId: number | null
  authorName: string
  wechatUrl: string
  contentHtml: string
}

export interface ArticleQuery {
  type?: string
  status?: string
  categoryId?: number | null
  keyword?: string
  page: number
  size: number
}

export const articleApi = {
  page: (q: ArticleQuery) => http.get<PageResult<AdminArticleItem>>('/admin/articles', { ...q }),
  /** 文章分类，含已停用的（编辑旧文章时显示原分类） */
  categories: () => http.get<CategoryItem[]>('/admin/articles/categories'),
  detail: (id: number) => http.get<AdminArticleDetail>(`/admin/articles/${id}`),
  /** 按保存、输出两次清洗，返回与前台一致的正文 */
  preview: (contentHtml: string) =>
    http.post<{ html: string; readMinutes: number }>('/admin/articles/preview', { contentHtml }),
  create: (body: ArticleSaveBody) => http.post<AdminArticleDetail>('/admin/articles', body),
  update: (id: number, body: ArticleSaveBody) => http.put<AdminArticleDetail>(`/admin/articles/${id}`, body),
  publish: (id: number) => http.post<AdminArticleDetail>(`/admin/articles/${id}/publish`),
  unpublish: (id: number) => http.post<AdminArticleDetail>(`/admin/articles/${id}/unpublish`),
  pin: (id: number, pinned: boolean) => http.post<AdminArticleDetail>(`/admin/articles/${id}/pin`, { pinned }),
}

/** 与 server 的 ArticleRules.isWechatArticleUrl 一致：保存前在前端先拦一次，后端仍会再校验 */
export function isWechatArticleUrl(url: string): boolean {
  const u = url.trim()
  return u.startsWith(WECHAT_URL_PREFIX) && u.length <= 500 && !/\s/.test(u)
}
