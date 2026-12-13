import type { RouteLocationRaw } from 'vue-router'

/** 登录后回到原页面；只接受站内路径，防止被构造成跳去外站的链接。 */
export function safeRedirect(value: unknown, fallback: RouteLocationRaw = '/'): RouteLocationRaw {
  if (typeof value === 'string' && value.startsWith('/') && !value.startsWith('//')) return value
  return fallback
}
