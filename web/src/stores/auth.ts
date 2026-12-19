// 当前会员。游客时 me 为 null。
// 前台互动资格只看会员状态：已认证（approved）才能报名、点赞、收藏、评论；待审核、已驳回、已停用与游客相同（SPEC 2.3）。
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { authApi, type ApplyForm, type LoginForm, type Me, type TokenResponse } from '@/api/auth'
import { refreshAccessToken, setAccessToken } from '@/api/http'

export const useAuthStore = defineStore('auth', () => {
  const me = ref<Me | null>(null)
  let initializing: Promise<void> | null = null
  let initialized = false

  const loggedIn = computed(() => me.value !== null)
  const approved = computed(() => me.value?.status === 'approved')

  /** 打开网站时调用一次：有 refresh Cookie 就换 access token 并加载当前会员，没有就是游客。 */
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

  async function signIn(tokens: TokenResponse): Promise<void> {
    setAccessToken(tokens.accessToken)
    await loadMe()
  }

  async function login(form: LoginForm): Promise<TokenResponse> {
    const tokens = await authApi.login(form)
    await signIn(tokens)
    return tokens
  }

  async function apply(form: ApplyForm): Promise<void> {
    await signIn(await authApi.apply(form))
  }

  async function logout(): Promise<void> {
    try {
      await authApi.logout()
    } catch {
      // 网络异常也照样清掉本地登录态
    } finally {
      clear()
    }
  }

  async function changePassword(form: { oldPassword: string; newPassword: string }): Promise<void> {
    await signIn(await authApi.changePassword(form))
  }

  function setAvatarUrl(url: string | null): void {
    if (me.value) {
      me.value = { ...me.value, avatarUrl: url }
    }
  }

  function clear(): void {
    setAccessToken(null)
    me.value = null
  }

  return { me, loggedIn, approved, init, loadMe, login, apply, logout, changePassword, setAvatarUrl, clear }
})
