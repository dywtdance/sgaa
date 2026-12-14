<script setup lang="ts">
import { Tabbar, TabbarItem } from 'vant'
import { useRoute } from 'vue-router'
import { computed, onBeforeUnmount, onMounted, watch } from 'vue'
import PrimaryHeader from '@/components/PrimaryHeader.vue'
import { useApplyDraftStore } from '@/stores/applyDraft'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'

const route = useRoute()
const auth = useAuthStore()
const notifications = useNotificationStore()
const applyDraft = useApplyDraftStore()
// 底部标签栏与一级页面顶栏只在五个一级页面显示（sgaa/design/mobile/README.md 2.1、2.2 节），由路由 meta.tabbar 标记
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
  <PrimaryHeader v-if="showTabbar" />
  <main class="page" :class="{ 'page--with-tabbar': showTabbar }">
    <RouterView />
  </main>
  <Tabbar v-if="showTabbar" route safe-area-inset-bottom class="app-tabbar">
    <TabbarItem to="/" icon="home-o">首页</TabbarItem>
    <TabbarItem to="/photos" icon="photo-o">照片</TabbarItem>
    <TabbarItem to="/articles" icon="description-o">文章</TabbarItem>
    <TabbarItem to="/events" icon="calendar-o">活动</TabbarItem>
    <TabbarItem to="/me" icon="user-o">我的</TabbarItem>
  </Tabbar>
</template>
