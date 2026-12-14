<script setup lang="ts">
// 一级页面顶栏（sgaa/design/mobile/README.md 2.2）：左侧站名，右侧通知铃铛（带未读角标）。
// 搜索随搜索功能上线；游客的全站公告随公告功能上线，在此之前铃铛只对已登录会员显示。
import { computed } from 'vue'
import { Icon } from 'vant'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'

const auth = useAuthStore()
const notifications = useNotificationStore()

const bellLabel = computed(() => (notifications.unread > 0 ? `通知，${notifications.unread} 条未读` : '通知'))
</script>

<template>
  <header class="primary-header">
    <RouterLink to="/" class="primary-header__brand">SGAA 校友会</RouterLink>
    <RouterLink v-if="auth.loggedIn" to="/me/notifications" class="primary-header__bell" :aria-label="bellLabel">
      <Icon name="bell" size="22" :badge="notifications.badge" aria-hidden="true" />
    </RouterLink>
  </header>
</template>

<style scoped>
.primary-header {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 52px;
  padding: 0 var(--space-2) 0 var(--space-4);
  background: rgba(255, 255, 255, 0.94);
  border-bottom: 1px solid var(--border-hairline);
}

.primary-header__brand {
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--text-strong);
  text-decoration: none;
}

.primary-header__bell {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  color: var(--text-primary);
}
</style>
