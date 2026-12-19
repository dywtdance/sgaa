<script setup lang="ts">
// 我的（docs/spec/design/mobile/README.md 5.5；SPEC 4.8）：
// 身份区 + 认证状态卡片 + 三格数据概览（已认证会员）+ 三组入口（我的记录 / 账号与资料 / 关于与条款）。
// 每次进入本页重新读取账号信息与汇总数：审核通过、驳回、停用或新增报名/收藏/留言后立即同步。
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Button, Cell, CellGroup, Icon, Loading, showConfirmDialog } from 'vant'
import { meApi, type MeSummary } from '@/api/me'
import { siteApi } from '@/api/site'
import BottomSheet from '@/components/BottomSheet.vue'
import MemberAvatar from '@/components/MemberAvatar.vue'
import { AVATAR_ACCEPT, useAvatarUpload } from '@/composables/useAvatarUpload'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'

const auth = useAuthStore()
const notifications = useNotificationStore()
const router = useRouter()
const { uploading: avatarUploading, uploadFile: uploadAvatarFile, confirmRemoveAvatar } = useAvatarUpload()

const avatarInput = ref<HTMLInputElement | null>(null)
const avatarMenuOpen = ref(false)
const canChangeAvatar = computed(() => auth.loggedIn && auth.me?.status !== 'disabled')
const hasCustomAvatar = computed(() => Boolean(auth.me?.avatarUrl))

function onAvatarClick() {
  if (!canChangeAvatar.value || avatarUploading.value) return
  if (hasCustomAvatar.value) {
    avatarMenuOpen.value = true
    return
  }
  avatarInput.value?.click()
}

function chooseNewAvatar() {
  avatarMenuOpen.value = false
  if (!canChangeAvatar.value || avatarUploading.value) return
  avatarInput.value?.click()
}

async function onResetAvatar() {
  avatarMenuOpen.value = false
  await confirmRemoveAvatar()
}

async function onAvatarChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  await uploadAvatarFile(file)
}

const summary = ref<MeSummary | null>(null)
const secretaryEmail = ref('')

const unreadText = computed(() => (notifications.unread > 0 ? `${notifications.unread} 条未读` : ''))
const regCountText = computed(() => (summary.value ? `${summary.value.registrationCount}` : ''))
const favCountText = computed(() => (summary.value ? `${summary.value.favoriteCount}` : ''))
const contentCountText = computed(() => (summary.value ? `${summary.value.contentCount}` : ''))

async function refresh() {
  siteApi.brandCached().then((b) => {
    secretaryEmail.value = b.secretaryEmail
  }).catch(() => {})

  if (auth.loggedIn) {
    await auth.loadMe().catch(() => {
      // 取不到就先显示已有的信息，下次进入再取
    })
  }
  if (auth.approved) {
    summary.value = await meApi.summary().catch(() => null)
  } else {
    summary.value = null
  }
}

onMounted(refresh)

const statusCard = computed(() => {
  switch (auth.me?.status) {
    case 'pending':
      return { tone: 'info', title: '认证审核中', text: '秘书处审核后会通知你。审核通过前，报名、点赞、收藏、留言与个人记录暂不可用。' }
    case 'rejected':
      return { tone: 'warn', title: '认证申请未通过', text: auth.me.rejectReason ? `原因：${auth.me.rejectReason}` : '' }
    case 'disabled':
      return {
        tone: 'off',
        title: '账号已停用',
        text: secretaryEmail.value
          ? `账号已停用，如有疑问请联系秘书处：${secretaryEmail.value}`
          : '账号已停用，如有疑问请联系秘书处。',
      }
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
  summary.value = null
  await router.replace('/')
}
</script>

<template>
  <div class="container me">
    <section class="me__identity">
      <div v-if="canChangeAvatar" class="me__avatar-box">
        <button
          type="button"
          class="me__avatar-btn"
          :disabled="avatarUploading"
          :aria-label="avatarUploading ? '正在上传头像' : hasCustomAvatar ? '管理头像' : '更换头像'"
          :aria-haspopup="hasCustomAvatar ? 'dialog' : undefined"
          @click="onAvatarClick"
        >
          <MemberAvatar
            :src="auth.me?.avatarUrl"
            :name="auth.me?.nickname ?? '游'"
            :size="56"
            :alt="`${auth.me?.nickname ?? '会员'}的头像`"
          />
          <span v-if="avatarUploading" class="me__avatar-mask me__avatar-mask--loading" aria-hidden="true">
            <Loading size="18" color="#fff" />
          </span>
          <span v-else class="me__avatar-mask me__avatar-mask--hover" aria-hidden="true">更换</span>
          <span class="me__avatar-badge" aria-hidden="true">
            <Icon name="photograph" />
          </span>
        </button>
        <input
          ref="avatarInput"
          type="file"
          :accept="AVATAR_ACCEPT"
          class="me__avatar-input"
          tabindex="-1"
          @change="onAvatarChange"
        />
      </div>
      <MemberAvatar
        v-else
        :src="auth.me?.avatarUrl"
        :name="auth.me?.nickname ?? '游'"
        :size="56"
      />
      <div v-if="auth.me" class="me__who">
        <div class="me__name-row">
          <h1 class="me__name">{{ auth.me.nickname }}</h1>
          <span v-if="auth.approved" class="me__badge">已认证校友</span>
        </div>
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

    <!-- 已认证会员：三格等分数据概览（design/mobile/README.md 5.5） -->
    <section v-if="auth.approved" class="me__stats" aria-label="个人数据概览">
      <RouterLink to="/me/registrations" class="stat-tile">
        <span class="stat-tile__num">{{ summary ? summary.registrationCount : '–' }}</span>
        <span class="stat-tile__label">我的报名</span>
      </RouterLink>
      <RouterLink to="/me/favorites" class="stat-tile">
        <span class="stat-tile__num">{{ summary ? summary.favoriteCount : '–' }}</span>
        <span class="stat-tile__label">我的收藏</span>
      </RouterLink>
      <RouterLink to="/me/contents" class="stat-tile">
        <span class="stat-tile__num">{{ summary ? summary.contentCount : '–' }}</span>
        <span class="stat-tile__label">留言与评论</span>
      </RouterLink>
    </section>

    <div v-if="!auth.me" class="me__guest-actions">
      <Button block type="primary" to="/apply">申请校友认证</Button>
      <Button block plain to="/login">已有账号，去登录</Button>
    </div>

    <!-- 分组入口：三组（我的记录 / 账号与通知 / 关于与条款） -->
    <div v-if="auth.approved" class="me__groups">
      <CellGroup inset class="me__entries">
        <Cell title="我的报名" is-link to="/me/registrations" :value="regCountText" />
        <Cell title="我的收藏" is-link to="/me/favorites" :value="favCountText" />
        <Cell title="我的留言与评论" is-link to="/me/contents" :value="contentCountText" />
        <Cell title="校友留言板" is-link to="/guestbook" />
      </CellGroup>

      <CellGroup inset class="me__entries">
        <Cell title="资料编辑" is-link to="/me/profile" />
        <Cell title="我的通知" is-link to="/me/notifications" :value="unreadText" />
        <Cell title="修改密码" is-link to="/me/password" />
      </CellGroup>

      <CellGroup inset class="me__entries">
        <Cell title="关于我们" is-link to="/about" />
        <Cell title="联系我们" is-link to="/contact" />
        <Cell title="隐私政策" is-link to="/privacy" />
        <Cell title="退出登录" is-link @click="logout" />
      </CellGroup>
    </div>

    <div v-else-if="auth.me" class="me__groups">
      <CellGroup inset class="me__entries">
        <Cell title="我的通知" is-link to="/me/notifications" :value="unreadText" />
        <Cell title="修改密码" is-link to="/me/password" />
        <Cell title="校友留言板" is-link to="/guestbook" />
      </CellGroup>

      <CellGroup inset class="me__entries">
        <Cell title="关于我们" is-link to="/about" />
        <Cell title="加入我们" is-link to="/join" />
        <Cell title="联系我们" is-link to="/contact" />
        <Cell title="隐私政策" is-link to="/privacy" />
        <Cell title="退出登录" is-link @click="logout" />
      </CellGroup>
    </div>

    <div v-else class="me__groups">
      <CellGroup inset class="me__entries">
        <Cell title="校友留言板" is-link to="/guestbook" />
        <Cell title="关于我们" is-link to="/about" />
        <Cell title="加入我们" is-link to="/join" />
        <Cell title="联系我们" is-link to="/contact" />
        <Cell title="隐私政策" is-link to="/privacy" />
      </CellGroup>
    </div>

    <BottomSheet v-model:show="avatarMenuOpen" title="头像设置">
      <div class="avatar-sheet">
        <Button block type="primary" :loading="avatarUploading" @click="chooseNewAvatar">更换头像</Button>
        <Button block plain :disabled="avatarUploading" @click="onResetAvatar">恢复默认</Button>
      </div>
    </BottomSheet>
  </div>
</template>

<style scoped>
.me {
  max-width: 760px;
  padding-block: var(--space-4) var(--space-7);
}

.me__identity {
  display: flex;
  align-items: center;
  gap: var(--space-4);
  padding: var(--space-4) 0;
}

.me__avatar-box {
  position: relative;
  flex: 0 0 56px;
}

.me__avatar-btn {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 56px;
  height: 56px;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: transparent;
  cursor: pointer;
}

.me__avatar-btn:disabled {
  cursor: progress;
}

.me__avatar-btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 3px;
}

.me__avatar-mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: rgba(28, 25, 23, 0.5);
  color: #fff;
  font-size: var(--fs-xs);
  font-weight: 600;
  pointer-events: none;
}

.me__avatar-mask--hover {
  opacity: 0;
  transition: opacity 0.2s var(--ease-out);
}

@media (hover: hover) {
  .me__avatar-btn:hover:not(:disabled) .me__avatar-mask--hover {
    opacity: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .me__avatar-mask--hover {
    transition: none;
  }
}

.me__avatar-badge {
  position: absolute;
  right: -2px;
  bottom: -2px;
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--paper);
  border: 1px solid var(--line2);
  color: var(--ink2);
  box-shadow: var(--sh1);
  font-size: 13px;
  line-height: 1;
  pointer-events: none;
}

.me__avatar-input {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  clip-path: inset(50%);
  white-space: nowrap;
}

.avatar-sheet {
  display: grid;
  gap: var(--space-3);
  padding-top: var(--space-2);
}

.avatar-sheet :deep(.van-button) {
  min-height: 44px;
}

.me__who {
  min-width: 0;
}

.me__name-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

.me__name {
  margin: 0;
  font-size: var(--fs-lg);
  color: var(--ink);
}

.me__badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--ok-text);
  background: var(--ok-bg);
}

.me__meta {
  margin: 2px 0 0;
  font-size: var(--fs-xs);
  color: var(--muted);
}

.status-card {
  margin-bottom: var(--space-4);
  padding: var(--space-4);
  border-radius: var(--r-md);
  background: var(--paper);
  border: 1px solid var(--line);
  border-left: 3px solid var(--line2);
}

.status-card--info {
  border-left-color: var(--ink2);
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
  color: var(--ink);
}

.status-card__text {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-sm);
  color: var(--ink2);
}

.status-card__text:last-child {
  margin-bottom: 0;
}

.me__stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.stat-tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 76px;
  padding: var(--space-3) var(--space-2);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
  color: var(--ink);
  text-decoration: none;
  transition: border-color 0.2s var(--ease-out), transform 0.25s var(--ease-out);
}

.stat-tile__num {
  font: 700 var(--fs-lg)/1.25 var(--serif);
  color: var(--accent);
}

.stat-tile__label {
  margin-top: 2px;
  font-size: var(--fs-xs);
  color: var(--ink2);
  text-align: center;
}

@media (hover: hover) {
  .stat-tile:hover {
    border-color: var(--accent);
  }
}

@media (hover: hover) and (prefers-reduced-motion: no-preference) {
  .stat-tile:hover {
    transform: translateY(-2px);
  }
}

.me__guest-actions {
  display: grid;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.me__groups {
  display: grid;
  gap: var(--space-4);
}

.me__entries {
  margin: 0 !important;
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  overflow: hidden;
}

.me__entries :deep(.van-cell) {
  min-height: 52px;
  align-items: center;
}

@media (min-width: 681px) {
  .me__guest-actions {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
