// 首页聚合接口（GET /api/home，server：site.controller.HomeController）。
// 游客与各状态会员均可访问；后台关闭统计或轮播时对应字段为 null / 空列表。
import { http } from './http'
import type { ArticleCard, ArticleCategory } from './articles'
import type { EventItem } from './events'
import type { PublicPhoto } from './photos'

export type HomeViewerRole = 'guest' | 'pending' | 'rejected' | 'disabled' | 'approved'
export type HomeBannerStyle = 'ticker' | 'banner'

export interface HomeProfile {
  siteName: string
  slogan: string
  intro: string
  secretaryEmail: string
  reviewEtaText: string
  showStats: boolean
}

export interface HomeViewerStatus {
  role: HomeViewerRole
  displayName: string | null
  nickname: string | null
  gradYear: number | null
  major: string | null
  submittedAt: string | null
  rejectReason: string | null
  reviewEtaText: string | null
  secretaryEmail: string | null
}

export interface HomeBannerEvent {
  id: number
  title: string
  categoryName: string | null
  bannerNotice: string
  location: string | null
  startTime: string
  endTime: string
  regDeadline: string
  capacity: number
  registeredCount: number
  coverUrl: string | null
  coverThumbUrl: string | null
}

export interface HomeBanner {
  enabled: boolean
  style: HomeBannerStyle
  autoplaySeconds: number
  headlinePrefix: string
  defaultCoverUrl: string | null
  items: HomeBannerEvent[]
}

export interface HomeAnnouncement {
  id: number
  title: string
  content: string
  link: string | null
  createTime: string
}

export interface HomeHotArticle {
  article: ArticleCard
  hotScore: number
}

export interface HomeGuestbookExcerpt {
  id: number
  categoryName: string | null
  authorName: string
  authorAvatarUrl: string | null
  staff: boolean
  content: string
  commentCount: number
  createTime: string
}

export interface HomeStats {
  approvedMembers: number
  publishedPhotos: number
  publishedArticles: number
  approvedGuestbookPosts: number
}

export interface HomePayload {
  profile: HomeProfile
  viewerStatus: HomeViewerStatus
  banner: HomeBanner
  announcements: HomeAnnouncement[]
  pinnedArticle: ArticleCard | null
  articleCategories: ArticleCategory[]
  articles: ArticleCard[]
  articleTotal: number
  hotArticles: HomeHotArticle[]
  upcomingEvents: EventItem[]
  featuredPhotos: PublicPhoto[]
  latestGuestbook: HomeGuestbookExcerpt[]
  stats: HomeStats | null
}

export const homeApi = {
  get: () => http.get<HomePayload>('/home'),
}
