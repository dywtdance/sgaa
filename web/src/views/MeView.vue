<script setup lang="ts">
// 我的（sgaa/design/mobile/README.md 5.5）。本期先做身份区、认证状态卡片、我的通知、修改密码与退出；
// 我的报名、收藏、留言等入口随对应功能上线。“我的通知”的未读数与顶栏铃铛是同一份。
// 每次进入本页重新读取账号信息：审核通过、驳回、停用后，状态卡片要跟着变，不能停在登录时的状态。
import { computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Button, Cell, CellGroup, showConfirmDialog } from 'vant'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'

const auth = useAuthStore()
const notifications = useNotificationStore()
const unreadText = computed(() => (notifications.unread > 0 ? `${notifications.unread} 条未读` : ''))
const router = useRouter()

onMounted(() => {
  if (auth.loggedIn) auth.loadMe().catch(() => {
    // 取不到就先显示已有的信息，下次进入再取
  })
})

const statusCard = computed(() => {
  switch (auth.me?.status) {
    case 'pending':
      return { tone: 'info', title: '认证审核中', text: '秘书处审核后会通知你。审核通过前，报名、点赞、收藏和留言暂不可用。' }
    case 'rejected':
      return { tone: 'warn', title: '认证申请未通过', text: auth.me.rejectReason ? `原因：${auth.me.rejectReason}` : '' }
    case 'disabled':
      return { tone: 'off', title: '账号已停用', text: '如有疑问，请联系秘书处。' }
    default:
      return null
  }
})

async function logout() {
  try {
    await showConfirmDialog({ title: '退出登录', message: '确定退出当前账号？' })
  } catch {
    return
  }
  await auth.logout()
  await router.replace('/')
}
</script>

<template>
  <div class="me">
    <section class="me__identity">
      <div class="me__avatar" aria-hidden="true">{{ (auth.me?.nickname ?? '游').slice(0, 1) }}</div>
      <div v-if="auth.me" class="me__who">
        <h1 class="me__name">{{ auth.me.nickname }}</h1>
        <p class="me__meta">{{ auth.me.gradYear }} 届 · {{ auth.me.major }}</p>
        <p class="me__meta">{{ auth.me.wechatBound ? '已关联微信' : '未关联微信' }}</p>
      </div>
      <div v-else class="me__who">
        <h1 class="me__name">游客</h1>
        <p class="me__meta">认证校友可以报名活动、点赞收藏和参与留言</p>
      </div>
    </section>

    <section v-if="statusCard" class="status-card" :class="`status-card--${statusCard.tone}`" role="status">
      <h2 class="status-card__title">{{ statusCard.title }}</h2>
      <p v-if="statusCard.text" class="status-card__text">{{ statusCard.text }}</p>
      <Button v-if="auth.me?.status === 'rejected'" size="small" type="primary" to="/apply">修改资料重新提交</Button>
    </section>

    <div v-if="!auth.me" class="me__guest-actions">
      <Button block type="primary" to="/apply">申请校友认证</Button>
      <Button block plain to="/login">已有账号，去登录</Button>
      <Button block plain to="/guestbook">校友留言板</Button>
    </div>

    <CellGroup v-else inset class="me__entries">
      <Cell title="校友留言板" is-link to="/guestbook" />
      <Cell title="我的通知" is-link to="/me/notifications" :value="unreadText" />
      <Cell title="修改密码" is-link to="/me/password" />
      <Cell title="退出登录" is-link @click="logout" />
    </CellGroup>
  </div>
</template>

<style scoped>
.me {
  padding: var(--space-4) 0;
}

.me__identity {
  display: flex;
  align-items: center;
  gap: var(--space-4);
  padding: var(--space-4);
}

.me__avatar {
  display: grid;
  place-items: center;
  flex: 0 0 56px;
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background: var(--bg-muted);
  color: var(--text-secondary);
  font-size: var(--fs-lg);
}

.me__who {
  min-width: 0;
}

.me__name {
  margin: 0;
  font-size: var(--fs-lg);
  color: var(--text-strong);
}

.me__meta {
  margin: 2px 0 0;
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.status-card {
  margin: 0 var(--space-4) var(--space-4);
  padding: var(--space-4);
  border-radius: var(--radius-md);
  background: var(--bg-surface);
  border-left: 3px solid var(--border-strong);
}

.status-card--info {
  border-left-color: var(--text-secondary);
}

.status-card--warn {
  border-left-color: var(--warn-text);
  background: var(--warn-bg);
}

.status-card--off {
  border-left-color: var(--off-text);
  background: var(--off-bg);
}

.status-card__title {
  margin: 0 0 var(--space-1);
  font-size: var(--fs-base);
  color: var(--text-strong);
}

.status-card__text {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.status-card__text:last-child {
  margin-bottom: 0;
}

.me__guest-actions {
  display: grid;
  gap: var(--space-3);
  padding: 0 var(--space-4);
}

.me__entries :deep(.van-cell) {
  min-height: 52px;
  align-items: center;
}
</style>
