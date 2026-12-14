// 未读通知数：顶栏铃铛与“我的”页共用（sgaa/design/mobile/README.md 5.5：两处是同一份内容）。
// 何时刷新由 App.vue 决定（登录、切换页面、回到本页、每 60 秒）；30 秒内不重复请求。游客没有个人通知，未读数为 0。
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { notificationApi } from '@/api/notifications'

const MIN_INTERVAL_MS = 30_000

export const useNotificationStore = defineStore('notifications', () => {
  const unread = ref(0)
  let lastFetched = 0
  let pending: Promise<void> | null = null

  /** 角标文字：0 不显示，超过 99 显示 99+ */
  const badge = computed(() => (unread.value <= 0 ? undefined : unread.value > 99 ? '99+' : unread.value))

  function refresh(force = false): Promise<void> {
    if (!force && Date.now() - lastFetched < MIN_INTERVAL_MS) return Promise.resolve()
    pending ??= (async () => {
      try {
        unread.value = (await notificationApi.unreadCount()).count
        lastFetched = Date.now()
      } catch {
        // 角标取不到不影响页面，下次切换页面再试
      } finally {
        pending = null
      }
    })()
    return pending
  }

  /** 本地先减，不等下一次刷新 */
  function markedRead(count: number): void {
    unread.value = Math.max(0, unread.value - count)
  }

  function reset(): void {
    unread.value = 0
    lastFetched = 0
  }

  return { unread, badge, refresh, markedRead, reset }
})
