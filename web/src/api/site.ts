import { http } from './http'

/** 页脚备案信息（GET /api/site/footer）。备案号为空串时不显示该行；链接由后端给出，前端不拼接。 */
export interface SiteFooter {
  icpNumber: string
  icpLink: string
  psbNumber: string
  psbLink: string
}

export interface OrgItem {
  name: string
  desc: string
}

export interface MilestoneItem {
  year: string
  text: string
}

export interface ChapterItem {
  name: string
  contact: string
}

/** 品牌页与站点基本信息（GET /api/site/brand，SPEC 4.9）。 */
export interface SiteBrand {
  siteName: string
  slogan: string
  intro: string
  secretaryEmail: string
  wechatQrUrl: string | null
  reviewEtaText: string
  about: {
    mission: string
    orgStructure: OrgItem[]
    milestones: MilestoneItem[]
  }
  join: {
    conditions: string[]
    steps: string[]
    benefits: string[]
  }
  contact: {
    chapters: ChapterItem[]
  }
}

/** 隐私政策（GET /api/site/privacy，PHASE1_REQUIREMENTS 3.4、3.6）。 */
export interface PrivacyPolicy {
  version: string | null
  effectiveDate: string | null
  /** 已由后端做白名单清洗与站内图片地址还原；未发布时为空串 */
  contentHtml: string
  /** false 时前台标示「待补充」，不代写正式隐私条款 */
  published: boolean
  secretaryEmail: string
}

export const DEFAULT_SITE_NAME = 'SGAA 校友会'

let brandCache: Promise<SiteBrand> | null = null
let brandValue: SiteBrand | null = null
let footerCache: Promise<SiteFooter> | null = null
let footerValue: SiteFooter | null = null

export const siteApi = {
  footer: () => http.get<SiteFooter>('/site/footer'),
  /** 页脚备案信息模块级会话缓存，出错时不缓存以便重试 */
  footerCached: () => {
    footerCache ??= http.get<SiteFooter>('/site/footer')
      .then((res) => {
        footerValue = res
        return res
      })
      .catch((err) => {
        footerCache = null
        throw err
      })
    return footerCache
  },
  footerSnapshot: () => footerValue,
  brand: () => http.get<SiteBrand>('/site/brand').then((res) => {
    brandValue = res
    brandCache = Promise.resolve(res)
    return res
  }),
  /** 顶栏、页脚与个人中心共用的站点基础信息模块级会话缓存，出错时不缓存以便重试 */
  brandCached: () => {
    brandCache ??= http.get<SiteBrand>('/site/brand')
      .then((res) => {
        brandValue = res
        return res
      })
      .catch((err) => {
        brandCache = null
        throw err
      })
    return brandCache
  },
  brandSnapshot: () => brandValue,
  privacy: () => http.get<PrivacyPolicy>('/site/privacy'),
}
