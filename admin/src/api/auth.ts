// 后台登录态接口（server：system.controller.AdminAuthController）。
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

export interface LoginForm {
  username: string
  password: string
  captchaId: string
  captchaCode: string
}

export interface ChangePasswordForm {
  oldPassword: string
  newPassword: string
}

/** 侧边栏节点：dir 为分组目录，menu 为页面（routeName 对应前端路由 name） */
export interface MenuNode {
  id: number
  type: 'dir' | 'menu'
  name: string
  icon: string | null
  routeName: string | null
  children: MenuNode[]
}

export interface AdminMe {
  id: number
  username: string
  realName: string
  mustChangePassword: boolean
  /** 权限编码，如 member:audit；按钮显示用 v-perm */
  permissions: string[]
  /** 侧边栏 */
  menus: MenuNode[]
  /** 可进入的页面路由 name（含不在侧边栏显示的） */
  routes: string[]
}

export const authApi = {
  captcha: () => http.get<Captcha>('/admin/auth/captcha'),
  login: (form: LoginForm) => http.post<TokenResponse>('/admin/auth/login', form),
  logout: () => http.post<void>('/admin/auth/logout'),
  me: () => http.get<AdminMe>('/admin/auth/me'),
  changePassword: (form: ChangePasswordForm) => http.post<TokenResponse>('/admin/auth/password', form),
}
