import { http } from './http'

/** 页脚备案信息（GET /api/site/footer）。备案号为空串时不显示该行；链接由后端给出，前端不拼接。 */
export interface SiteFooter {
  icpNumber: string
  icpLink: string
  psbNumber: string
  psbLink: string
}

export const siteApi = {
  footer: () => http.get<SiteFooter>('/site/footer'),
}
