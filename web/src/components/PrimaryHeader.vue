<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { Icon } from 'vant'
import { useRoute } from 'vue-router'
import EmptyState from './EmptyState.vue'
import BottomSheet from './BottomSheet.vue'
import { DEFAULT_SITE_NAME, siteApi, type SiteBrand } from '@/api/site'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'

const auth = useAuthStore()
const notifications = useNotificationStore()

const brand = ref<SiteBrand | null>(siteApi.brandSnapshot())
const siteName = computed(() => brand.value?.siteName?.trim() || DEFAULT_SITE_NAME)

onMounted(async () => {
  brand.value = await siteApi.brandCached().catch(() => brand.value)
})

const bellLabel = computed(() => (notifications.unread > 0 ? `通知，${notifications.unread} 条未读` : '通知'))

const tabs = [
  { to: '/', label: '首页', icon: 'home-o' },
  { to: '/photos', label: '照片', icon: 'photo-o' },
  { to: '/articles', label: '文章', icon: 'description-o' },
  { to: '/events', label: '活动', icon: 'calendar-o' },
  { to: '/me', label: '我的', icon: 'user-o' },
]

// 留言板、关于、加入、联系、隐私政策不是一级页面（docs/spec/design/mobile/README.md 2.1），从顶栏栏目检索、页脚或我的进入。
const channels = [
  ...tabs,
  { to: '/guestbook', label: '留言板', icon: 'chat-o' },
  { to: '/about', label: '关于我们', icon: 'info-o' },
  { to: '/join', label: '加入我们', icon: 'friends-o' },
  { to: '/contact', label: '联系我们', icon: 'envelop-o' },
  { to: '/privacy', label: '隐私政策', icon: 'shield-o' },
]

// 仅筛选现有导航，不请求内容搜索接口。
const open = ref(false)
const route = useRoute()
watch(() => route.fullPath, () => { open.value = false })
const query = ref('')
const matches = computed(() => channels.filter(tab => tab.label.includes(query.value.trim())))
</script>

<template>
  <header class="primary-header">
    <div class="glass-nav" aria-hidden="true" />
    <RouterLink to="/" class="brand" :aria-label="`${siteName} 首页`">
      <img src="/rings.svg" alt="" width="32" height="32" />
      <span class="brand__name">{{ siteName }}</span>
    </RouterLink>
    <nav aria-label="主导航">
      <RouterLink v-for="tab in tabs" :key="tab.to" :to="tab.to">
        <Icon :name="tab.icon" aria-hidden="true" />
        {{ tab.label }}
      </RouterLink>
    </nav>
    <div class="actions">
      <button class="icon-button" type="button" aria-label="查找栏目" aria-haspopup="dialog"
        @click="query = ''; open = true">
        <Icon name="search" aria-hidden="true" />
      </button>
      <RouterLink v-if="auth.loggedIn" to="/me/notifications" class="icon-button" :aria-label="bellLabel">
        <Icon name="bell" :badge="notifications.badge" aria-hidden="true" />
      </RouterLink>
      <RouterLink v-else to="/login" class="login">登录</RouterLink>
    </div>
  </header>
  <BottomSheet v-model:show="open" title="查找栏目">
    <input v-model="query" type="search" aria-label="栏目名称" placeholder="输入栏目名称" />
    <RouterLink v-for="tab in matches" :key="tab.to" :to="tab.to" class="jump" @click="open = false">
      <Icon :name="tab.icon" aria-hidden="true" />
      {{ tab.label }}
      <Icon name="arrow" aria-hidden="true" />
    </RouterLink>
    <EmptyState v-if="!matches.length" image="search" description="没有找到这个栏目">
      <button class="login" type="button" @click="query = ''">清除搜索</button>
    </EmptyState>
  </BottomSheet>
</template>

<style scoped>
.primary-header {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: calc(var(--top-bar) + var(--safe-top));
  padding: var(--safe-top) 10px 0 var(--gutter);
  background: var(--paper);
  border-bottom: 1px solid var(--line);
}

.glass-nav {
  display: none;
}

a {
  color: inherit;
  text-decoration: none;
}

.brand, .actions, .login, .jump {
  display: flex;
  align-items: center;
  min-height: 44px;
}

.brand {
  gap: 8px;
  min-width: 0;
  font-size: 16px;
  font-weight: 700;
  letter-spacing: .02em;
}

.brand img {
  flex-shrink: 0;
}

.brand__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.actions {
  flex-shrink: 0;
}

.login {
  justify-content: center;
  min-width: 44px;
  border: none;
  background: none;
  color: var(--accent);
  font-weight: 600;
  cursor: pointer;
}

nav {
  display: flex;
  position: fixed;
  inset: auto 0 0;
  padding-bottom: env(safe-area-inset-bottom);
  background: var(--paper);
  box-shadow: 0 -1px var(--line);
}

nav a {
  flex: 1;
  height: var(--tab-bar);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  color: var(--muted);
  font-size: var(--fs-xs);
  line-height: 1.3;
}

nav .van-icon {
  font-size: 24px;
}

nav [aria-current="page"] {
  color: var(--accent);
  font-weight: 700;
}

input {
  width: 100%;
  margin-bottom: 8px;
  padding: 0 14px;
  border: 1px solid var(--line2);
  border-radius: var(--r-md);
  color: var(--ink);
  background: var(--bg);
  font-size: 16px;
  transition: border-color .2s, box-shadow .2s;
}

input:focus-visible {
  outline: none;
  border-color: var(--accent);
  box-shadow: 0 0 0 3px rgba(179, 54, 31, .15);
}

input::placeholder {
  color: var(--muted);
}

.jump {
  gap: 12px;
  min-height: 50px;
  padding-inline: 8px;
  border-bottom: 1px solid var(--line);
}

.jump .van-icon {
  font-size: var(--fs-lg);
}

.jump .van-icon:last-child {
  margin-left: auto;
  color: var(--muted);
  font-size: var(--fs-sm);
}

@media (hover: hover) {
  a:hover {
    color: var(--accent-d);
  }
}

@media (min-width: 1024px) {
  .primary-header {
    top: 16px;
    margin: 16px auto 0;
    width: min(1200px, 100% - 40px);
    padding-inline: 22px;
    background: none;
    border: 0;
  }

  .glass-nav {
    display: block;
    position: absolute;
    inset: 0;
    z-index: -1;
  }

  nav {
    position: static;
    background: none;
    box-shadow: none;
    gap: 8px;
    padding-bottom: 0;
  }

  nav a {
    position: relative;
    min-width: 72px;
    height: 48px;
    color: var(--ink2);
    font-size: var(--fs-base);
  }

  nav [aria-current="page"]::after {
    content: "";
    position: absolute;
    bottom: 1px;
    width: 22px;
    height: 2px;
    background: currentColor;
  }

  nav .van-icon {
    display: none;
  }
}
</style>
