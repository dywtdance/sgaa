// 统一请求封装。后端返回 { code, message, data }，code 为 0 表示成功。
//
// 登录态（一期计划“选型 · 登录态”，已确认）：双令牌。
// - access JWT 约 15 分钟有效，只放在内存里（本模块变量），随 Authorization 请求头发送；
//   不写 localStorage / sessionStorage，刷新页面后通过 refresh 重新换取。
// - refresh token 由后端写入 HttpOnly + Secure + SameSite=Strict 的 Cookie，只发往刷新接口，
//   前端读不到也不处理它；每次刷新后端都会轮换。
// - 收到 401 时自动刷新一次再重试；刷新失败视为未登录。

export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: number,
    message: string,
    /** 后端响应头 X-Trace-Id；出错提示里附上它，用户报错时管理员凭它在日志里找到这次请求 */
    public readonly traceId: string | null = null,
  ) {
    super(message)
  }
}

const API_BASE = '/api'
const REFRESH_PATH = '/auth/refresh'

let accessToken: string | null = null
let refreshing: Promise<boolean> | null = null

export function setAccessToken(token: string | null): void {
  accessToken = token
}

export function hasAccessToken(): boolean {
  return accessToken !== null
}

/** 用 refresh Cookie 换新的 access token；并发请求共用同一次刷新。 */
export function refreshAccessToken(): Promise<boolean> {
  refreshing ??= (async () => {
    try {
      const res = await fetch(API_BASE + REFRESH_PATH, { method: 'POST', credentials: 'same-origin' })
      const body = (await res.json().catch(() => null)) as ApiResponse<{ accessToken: string }> | null
      if (!res.ok || !body || body.code !== 0) {
        accessToken = null
        return false
      }
      accessToken = body.data.accessToken
      return true
    } catch {
      accessToken = null
      return false
    } finally {
      refreshing = null
    }
  })()
  return refreshing
}

async function send(path: string, init: RequestInit): Promise<Response> {
  const headers = new Headers(init.headers)
  if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json')
  if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)
  return fetch(API_BASE + path, { ...init, headers, credentials: 'same-origin' })
}

export async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  let res = await send(path, init)
  if (res.status === 401 && path !== REFRESH_PATH && (await refreshAccessToken())) {
    res = await send(path, init)
  }
  const body = (await res.json().catch(() => null)) as ApiResponse<T> | null
  if (!res.ok || !body || body.code !== 0) {
    throw new ApiError(
      res.status,
      body?.code ?? res.status,
      body?.message ?? `请求失败（${res.status}）`,
      res.headers.get('X-Trace-Id'),
    )
  }
  return body.data
}
