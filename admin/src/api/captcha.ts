// 拼图滑块安全验证接口（server：auth.captcha.CaptchaService，后台在 /admin/auth 下）。
// 前台与后台各有一份 api/captcha.ts，只有路径不同，供 components/SliderCaptcha.vue 使用。
import { http } from './http'

/** 一道拼图题。尺寸与坐标都是逻辑像素，图片按 2 倍像素绘制 */
export interface Captcha {
  captchaId: string
  /** 带缺口的背景（JPEG data URL） */
  background: string
  /** 拼块（PNG data URL，形状以外透明） */
  piece: string
  width: number
  height: number
  pieceSize: number
  /** 拼块的纵坐标，只能左右拖 */
  pieceY: number
  expiresIn: number
}

export interface CaptchaCheck {
  captchaId: string
  /** 松手时拼块的横坐标 */
  x: number
  /** 拖动轨迹，每点 [从按下起的毫秒数, 横坐标] */
  track: number[][]
}

/** 通过后的一次性凭证，随登录或获取邮箱验证码一起提交 */
export interface CaptchaPass {
  captchaToken: string
  expiresIn: number
}

export const captchaApi = {
  create: () => http.get<Captcha>('/admin/auth/captcha'),
  check: (body: CaptchaCheck) => http.post<CaptchaPass>('/admin/auth/captcha/check', body),
}
