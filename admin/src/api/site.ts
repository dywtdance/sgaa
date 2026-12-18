// 后台分类管理与站点设置接口（server：site.controller）。
import { http } from './http'
import type { UploadedImage } from './images'
import type { Status } from './system'

export type CategoryScope = 'article' | 'photo' | 'event' | 'guestbook'

export interface CategoryItem {
  id: number
  scope: CategoryScope
  name: string
  sort: number
  status: Status
  createTime: string | null
  updateTime: string | null
}

export interface CategoryCreateBody {
  scope: CategoryScope
  name: string
  sort: number
  status: Status
}

export interface CategoryUpdateBody {
  name: string
  sort: number
  status: Status
}

export type BannerStyle = 'ticker' | 'banner'

export interface SiteProfile {
  siteName: string
  slogan: string
  intro: string
  secretaryEmail: string
  wechatQrFileId: number | null
  wechatQrImage: UploadedImage | null
  reviewEtaText: string
  showStats: boolean
}

export interface SiteProfileBody {
  siteName: string
  slogan: string
  intro: string
  secretaryEmail: string
  wechatQrFileId: number | null
  reviewEtaText: string
  showStats: boolean
}

export interface HomeBanner {
  enabled: boolean
  style: BannerStyle
  autoplaySeconds: number
  headlinePrefix: string
  bannerFileId: number | null
  bannerImage: UploadedImage | null
}

export interface HomeBannerBody {
  enabled: boolean
  style: BannerStyle
  autoplaySeconds: number
  headlinePrefix: string
  bannerFileId: number | null
}

export interface OrgItem {
  name: string
  desc: string
}

export interface MilestoneItem {
  year: string
  text: string
}

export interface AboutBrand {
  mission: string
  orgStructure: OrgItem[]
  milestones: MilestoneItem[]
}

export interface JoinBrand {
  conditions: string[]
  steps: string[]
  benefits: string[]
}

export interface ChapterItem {
  name: string
  contact: string
}

export interface ContactBrand {
  chapters: ChapterItem[]
}

export interface IcpSetting {
  icpNumber: string
  icpLink: string
}

export interface AllSiteSettings {
  profile: SiteProfile
  banner: HomeBanner
  about: AboutBrand
  join: JoinBrand
  contact: ContactBrand
  icp: IcpSetting
}

export const categoryApi = {
  list: (query?: { scope?: string; status?: string; keyword?: string }) =>
    http.get<CategoryItem[]>('/admin/categories', query),
  create: (body: CategoryCreateBody) => http.post<CategoryItem>('/admin/categories', body),
  update: (id: number, body: CategoryUpdateBody) => http.put<CategoryItem>(`/admin/categories/${id}`, body),
  setStatus: (id: number, status: Status) => http.post<CategoryItem>(`/admin/categories/${id}/status`, { status }),
}

export const siteSettingApi = {
  getAll: () => http.get<AllSiteSettings>('/admin/site-settings'),
  getBanner: () => http.get<HomeBanner>('/admin/site-settings/banner'),
  updateProfile: (body: SiteProfileBody) => http.put<SiteProfile>('/admin/site-settings/profile', body),
  updateBanner: (body: HomeBannerBody) => http.put<HomeBanner>('/admin/site-settings/banner', body),
  updateAbout: (body: AboutBrand) => http.put<AboutBrand>('/admin/site-settings/about', body),
  updateJoin: (body: JoinBrand) => http.put<JoinBrand>('/admin/site-settings/join', body),
  updateContact: (body: ContactBrand) => http.put<ContactBrand>('/admin/site-settings/contact', body),
  updateIcp: (body: IcpSetting) => http.put<IcpSetting>('/admin/site-settings/icp', body),
}
