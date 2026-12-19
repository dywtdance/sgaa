 // 前台登录态与认证申请接口（server：member.controller）。
import { http } from './http'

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
  avatarUrl: string | null
}

export interface LoginForm {
  /** 登录名，或验证过的邮箱 */
  account: string
  password: string
  /** 拼图滑块通过后的一次性凭证（components/SliderCaptcha.vue） */
  captchaToken: string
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

/** 获取邮箱验证码：先过拼图滑块 */
export interface EmailCodeForm {
  email: string
  captchaToken: string
}

export interface EmailCodeSent {
  /** 多少秒后才能再次获取 */
  cooldown: number
  /** 验证码有效秒数 */
  expiresIn: number
}

export interface ResetPasswordForm {
  /** 已验证的会员邮箱 */
  email: string
  /** 邮箱收到的 6 位验证码（一次有效） */
  emailCode: string
  newPassword: string
}

export interface ApplyForm extends ProfileForm {
  /** 可选：已拿到微信身份（如在微信内打开网站）时随申请一起绑定；不传则只建网站账号 */
  wechatTicket?: string
  username: string
  password: string
  /** 邮箱收到的 6 位验证码；邮箱必填并验证，手机号选填 */
  emailCode: string
  privacyAgreed: boolean
}

export interface ResubmitForm extends ProfileForm {
  /** 邮箱改了、或原邮箱还没验证过时必填 */
  emailCode?: string
}

export interface Application extends ProfileForm {
  /** 当前邮箱已验证：重新提交时邮箱不改就不用再收验证码 */
  emailVerified: boolean
  status: MemberStatus
  rejectReason: string | null
  submittedAt: string
}

export const authApi = {
  emailCode: (form: EmailCodeForm) => http.post<EmailCodeSent>('/auth/email-code', form),
  passwordResetEmailCode: (form: EmailCodeForm) => http.post<EmailCodeSent>('/auth/password-reset/email-code', form),
  resetPassword: (form: ResetPasswordForm) => http.post<void>('/auth/password-reset', form),
  login: (form: LoginForm) => http.post<TokenResponse>('/auth/login', form),
  apply: (form: ApplyForm) => http.post<TokenResponse>('/auth/apply', form),
  logout: () => http.post<void>('/auth/logout'),
  me: () => http.get<Me>('/auth/me'),
  changePassword: (form: { oldPassword: string; newPassword: string }) =>
    http.post<TokenResponse>('/auth/password', form),
  myApplication: () => http.get<Application>('/me/application'),
  resubmit: (form: ResubmitForm) => http.put<void>('/me/application', form),
  /** 仅开发联调：模拟扫码拿到微信身份凭据（后端 SGAA_WECHAT_SIMULATE=true 时才有），供 M1-5“关联微信”使用 */
  simulateWechat: () => http.post<{ wechatTicket: string }>('/dev/wechat-ticket'),
}
