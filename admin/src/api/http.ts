// 统一请求封装。后端返回 { code, message, data }，code 为 0 表示成功。
//
// 登录态（AGENTS.md 3.3）：双令牌。
// - access JWT 15 分钟有效，只放在内存里（本模块变量），随 Authorization 请求头发送；
//   不写 localStorage / sessionStorage，刷新页面后通过 refresh 重新换取。
// - refresh token 由后端写入 HttpOnly Cookie（后台为 sgaa_admin_rt，路径 /api/admin/auth），
//   前端读不到也不处理它；每次刷新后端都会轮换。
// - 收到 401 时自动刷新一次再重试；刷新失败视为未登录，交给 onUnauthorized 注册的处理函数（跳登录页）。
// - 每个请求都带 X-Requested-With，后端据此防跨站请求伪造（auth.web.SameOriginGuard）。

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

/** 后端错误码（server/src/main/java/org/sgaa/common/ErrorCode.java），前端需要分支处理的几个。 */
export const ErrorCodes = {
  UNAUTHORIZED: 40100,
  FORBIDDEN: 40300,
  PASSWORD_CHANGE_REQUIRED: 40303,
  CAPTCHA_INVALID: 40002,
  LOGIN_FAILED: 40004,
  TOO_MANY_REQUESTS: 42900,
} as const

const API_BASE = '/api'
const REFRESH_PATH = '/admin/auth/refresh'
/** 这些接口返回 401 时不再尝试刷新 */
const NO_RETRY = new Set([REFRESH_PATH, '/admin/auth/login', '/admin/auth/logout'])
const BASE_HEADERS = { 'X-Requested-With': 'XMLHttpRequest' }

let accessToken: string | null = null
let refreshing: Promise<boolean> | null = null
let unauthorizedHandler: (() => void) | null = null

export function setAccessToken(token: string | null): void {
  accessToken = token
}

export function hasAccessToken(): boolean {
  return accessToken !== null
}

/** 会话失效（刷新也失败）时调用，由 main.ts 注册：清空登录信息并跳到登录页。 */
export function onUnauthorized(handler: () => void): void {
  unauthorizedHandler = handler
}

/** 用 refresh Cookie 换新的 access token；并发请求共用同一次刷新。 */
export function refreshAccessToken(): Promise<boolean> {
  refreshing ??= (async () => {
    try {
      const res = await fetch(API_BASE + REFRESH_PATH, {
        method: 'POST',
        headers: BASE_HEADERS,
        credentials: 'same-origin',
      })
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
  for (const [k, v] of Object.entries(BASE_HEADERS)) headers.set(k, v)
  if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json')
  if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)
  return fetch(API_BASE + path, { ...init, headers, credentials: 'same-origin' })
}

async function sendWithRefresh(path: string, init: RequestInit): Promise<Response> {
  let res: Response
  try {
    res = await send(path, init)
    if (res.status === 401 && !NO_RETRY.has(path)) {
      if (await refreshAccessToken()) {
        res = await send(path, init)
      } else {
        unauthorizedHandler?.()
      }
    }
  } catch {
    throw new ApiError(0, 0, '网络异常，请检查网络后重试')
  }
  return res
}

async function parseJson<T>(res: Response): Promise<T> {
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

export async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  return parseJson<T>(await sendWithRefresh(path, init))
}

export async function downloadCsv(path: string): Promise<Blob> {
  const res = await sendWithRefresh(path, {})
  if (!res.ok) return parseJson<never>(res)
  if (!res.headers.get('Content-Type')?.startsWith('text/csv')) {
    throw new ApiError(res.status, 0, '未收到名单文件，请重试')
  }
  return res.blob()
}

type Query = Record<string, string | number | boolean | null | undefined>

function withQuery(path: string, query?: Query): string {
  if (!query) return path
  const params = new URLSearchParams()
  for (const [k, v] of Object.entries(query)) {
    if (v !== null && v !== undefined && v !== '') params.set(k, String(v))
  }
  const qs = params.toString()
  return qs ? `${path}?${qs}` : path
}

export const http = {
  get: <T>(path: string, query?: Query) => request<T>(withQuery(path, query)),
  post: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) }),
  put: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'PUT', body: body === undefined ? undefined : JSON.stringify(body) }),
  delete: <T>(path: string) => request<T>(path, { method: 'DELETE' }),
}

/** 出错提示：服务端错误附上追踪号，便于在日志里查找。 */
export function errorMessage(e: unknown): string {
  if (e instanceof ApiError) {
    return e.status >= 500 && e.traceId ? `${e.message}（追踪号 ${e.traceId}）` : e.message
  }
  return '操作失败，请稍后重试'
}
