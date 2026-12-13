// 当前后台账号：登录、退出、改密，以及菜单与权限。
// 前端的菜单、路由、按钮控制只为体验；真正的权限校验在后端每个接口上（AGENTS.md 3.2）。
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { authApi, type AdminMe, type ChangePasswordForm, type LoginForm, type TokenResponse } from '@/api/auth'
import { refreshAccessToken, setAccessToken } from '@/api/http'

export const useAuthStore = defineStore('auth', () => {
  const me = ref<AdminMe | null>(null)
  let initializing: Promise<void> | null = null
  let initialized = false

  const loggedIn = computed(() => me.value !== null)
  const permissions = computed(() => new Set(me.value?.permissions ?? []))
  const routes = computed(() => new Set(me.value?.routes ?? []))

  /** 打开页面时调用一次：用 refresh Cookie 换 access token，成功则加载当前账号。 */
  function init(): Promise<void> {
    if (initialized) return Promise.resolve()
    initializing ??= (async () => {
      try {
        if (await refreshAccessToken()) await loadMe()
      } catch {
        clear()
      } finally {
        initialized = true
        initializing = null
      }
    })()
    return initializing
  }

  async function loadMe(): Promise<void> {
    me.value = await authApi.me()
  }

  async function login(form: LoginForm): Promise<TokenResponse> {
    const tokens = await authApi.login(form)
    setAccessToken(tokens.accessToken)
    await loadMe()
    return tokens
  }

  async function logout(): Promise<void> {
    try {
      await authApi.logout()
    } catch {
      // 网络异常也照样清掉本地登录态；refresh token 到期或下次登录时自然失效
    } finally {
      clear()
    }
  }

  async function changePassword(form: ChangePasswordForm): Promise<void> {
    const tokens = await authApi.changePassword(form)
    setAccessToken(tokens.accessToken)
    await loadMe()
  }

  function clear(): void {
    setAccessToken(null)
    me.value = null
  }

  /** 有其中任意一个权限即为 true */
  function can(codes: string | readonly string[]): boolean {
    const list = typeof codes === 'string' ? [codes] : codes
    return list.some((code) => permissions.value.has(code))
  }

  function canRoute(name: string): boolean {
    return routes.value.has(name)
  }

  return { me, loggedIn, permissions, init, loadMe, login, logout, changePassword, clear, can, canRoute }
})
