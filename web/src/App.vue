<script setup lang="ts">
import { ConfigProvider } from 'vant'
import ContourBackground from '@/components/ContourBackground.vue'
import { useRoute } from 'vue-router'
import { computed, onBeforeUnmount, onMounted, watch } from 'vue'
import PrimaryHeader from '@/components/PrimaryHeader.vue'
import SiteFooter from '@/components/SiteFooter.vue'
import { useApplyDraftStore } from '@/stores/applyDraft'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'

const route = useRoute()
const auth = useAuthStore()
const notifications = useNotificationStore()
const applyDraft = useApplyDraftStore()
const theme = {
  primaryColor: 'var(--accent)',
  textColor: 'var(--ink)',
  textColor2: 'var(--muted)',
  background: 'var(--bg)',
  background2: 'var(--paper)',
  activeColor: '#f1ece3',
  skeletonParagraphBackground: 'var(--line)',
  skeletonAvatarBackground: 'var(--line)',
}
const wechat = /MicroMessenger/i.test(navigator.userAgent)
const showTabbar = computed(() => route.meta.tabbar === true)

// 未读数：登录、换账号时立即取；切换页面、回到本页、停留每 60 秒时刷新（30 秒内不重复请求）；退出后清零
const POLL_MS = 60_000
let timer: number | undefined

function refreshIfVisible() {
  if (auth.loggedIn && document.visibilityState === 'visible') void notifications.refresh()
}

onMounted(() => {
  timer = window.setInterval(refreshIfVisible, POLL_MS)
  document.addEventListener('visibilitychange', refreshIfVisible)
})

onBeforeUnmount(() => {
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', refreshIfVisible)
})

// 登录、退出、换账号：未读数重新取；认证申请的草稿（含密码）清掉
watch(
  () => auth.me?.id,
  (id, previous) => {
    if (id !== previous) applyDraft.clear()
    if (id) void notifications.refresh(true)
    else notifications.reset()
  },
  { immediate: true },
)
// 来了新通知（如审核通过、驳回、停用）：账号状态可能变了，重新读取，状态卡片与权限相关的入口随之更新
watch(
  () => notifications.unread,
  (now, before) => {
    if (auth.loggedIn && now > before) auth.loadMe().catch(() => {})
  },
)
watch(
  () => route.fullPath,
  () => {
    if (auth.loggedIn) void notifications.refresh()
  },
)
</script>

<template>
  <ConfigProvider :theme-vars="theme" theme-vars-scope="global" :class="{ wechat }">
    <ContourBackground />
    <PrimaryHeader v-if="showTabbar" />
    <main class="page" :class="{ 'page--with-tabbar': showTabbar, 'page--reading': route.name !== 'home' }">
      <RouterView />
      <!-- 备案号挂在一级页面底部（一期需求 5.1）；没有备案信息时不渲染 -->
      <SiteFooter v-if="showTabbar" />
    </main>
  </ConfigProvider>
</template>
