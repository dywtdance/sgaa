 // 前台登录态与认证申请接口（server：member.controller）。
import { http } from './http'

export interface Captcha {
  captchaId: string
  /** SVG 的 data URL，直接放进 img 的 src */
  image: string
  expiresIn: number
}

export interface TokenResponse {
  accessToken: string
  expiresIn: number
  mustChangePassword: boolean
}

export type MemberStatus = 'pending' | 'approved' | 'rejected' | 'disabled'

export interface Me {
  id: number
  username: string
  nickname: string
  /** 「昵称 · 2016 届」 */
  displayName: string
  realName: string
  gradYear: number
  major: string
  status: MemberStatus
  rejectReason: string | null
  mustChangePassword: boolean
  emailVerified: boolean
  wechatBound: boolean
}

export interface LoginForm {
  /** 登录名，或验证过的邮箱 */
  account: string
  password: string
  captchaId: string
  captchaCode: string
}

/** 认证申请资料（首次提交与重新提交共用的部分） */
export interface ProfileForm {
  realName: string
  gradYear: number | null
  major: string
  studentNo: string
  phone: string
  email: string
  recommender: string
  applyNote: string
}

export interface ApplyForm extends ProfileForm {
  wechatTicket: string
  username: string
  password: string
  privacyAgreed: boolean
  captchaId: string
  captchaCode: string
}

export interface Application extends ProfileForm {
  status: MemberStatus
  rejectReason: string | null
  submittedAt: string
}

export const authApi = {
  captcha: () => http.get<Captcha>('/auth/captcha'),
  login: (form: LoginForm) => http.post<TokenResponse>('/auth/login', form),
  apply: (form: ApplyForm) => http.post<TokenResponse>('/auth/apply', form),
  logout: () => http.post<void>('/auth/logout'),
  me: () => http.get<Me>('/auth/me'),
  changePassword: (form: { oldPassword: string; newPassword: string }) =>
    http.post<TokenResponse>('/auth/password', form),
  myApplication: () => http.get<Application>('/me/application'),
  resubmit: (form: ProfileForm) => http.put<void>('/me/application', form),
  /** 仅开发联调：模拟扫码关联微信（后端 SGAA_WECHAT_SIMULATE=true 时才有） */
  simulateWechat: () => http.post<{ wechatTicket: string }>('/dev/wechat-ticket'),
}
