<script setup lang="ts">
// 我的通知（sgaa/SPEC.md 4.10；列表三态按 sgaa/design/mobile/README.md 5.6）：最新的在前，点一条即标为已读，有链接的跳过去。
// 临时密码状态下也能进入本页：微信内免密登录的会员要在这里看到管理员重置的临时密码，再去改密。
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Button, List, Skeleton, showToast } from 'vant'
import { errorMessage } from '@/api/http'
import { notificationApi, type NotificationItem } from '@/api/notifications'
import EmptyState from '@/components/EmptyState.vue'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'
import { formatShortTime } from '@/utils/format'

const PAGE_SIZE = 20

const auth = useAuthStore()
const store = useNotificationStore()
const router = useRouter()

const items = ref<NotificationItem[]>([])
const page = ref(0)
const loading = ref(false)
const finished = ref(false)
const failed = ref(false)
const firstLoad = ref(true)

const forced = computed(() => auth.me?.mustChangePassword === true)
const hasUnread = computed(() => items.value.some((n) => !n.read) || store.unread > 0)

async function loadMore() {
  loading.value = true
  failed.value = false
  try {
    const result = await notificationApi.page(page.value + 1, PAGE_SIZE)
    page.value = result.page
    items.value.push(...result.records)
    finished.value = items.value.length >= result.total || result.records.length === 0
  } catch (e) {
    failed.value = true
    showToast(errorMessage(e))
  } finally {
    loading.value = false
    firstLoad.value = false
  }
}

async function open(item: NotificationItem) {
  if (!item.read) {
    item.read = true
    store.markedRead(1)
    notificationApi.markRead([item.id]).catch(() => {
      // 标记失败不打扰用户，下次进来仍显示未读
    })
  }
  if (item.link && item.link !== router.currentRoute.value.path) await router.push(item.link)
}

async function markAllRead() {
  try {
    await notificationApi.markRead()
    items.value.forEach((n) => (n.read = true))
    store.reset()
    await store.refresh(true)
  } catch (e) {
    showToast(errorMessage(e))
  }
}

onMounted(() => {
  void store.refresh(true)
})
</script>

<template>
  <TopBar title="我的通知" max-width="760px">
    <template #right>
      <button v-if="hasUnread" type="button" class="mark-all" @click="markAllRead">全部已读</button>
    </template>
  </TopBar>

  <section class="notices-page">
    <div v-if="forced" class="forced-tip" role="status">
      <span>当前是临时密码，请先设置自己的密码。</span>
      <Button size="small" type="primary" to="/me/password">去修改</Button>
    </div>

    <div class="notices-card">
      <Skeleton v-if="firstLoad" :row="3" class="notices__skeleton" />
      <List
        v-model:loading="loading"
        v-model:error="failed"
        :finished="finished"
        :finished-text="items.length > 0 ? '没有更多了' : ''"
        error-text="加载失败，点击重试"
        class="notices"
        @load="loadMore"
      >
        <template #loading>
          <span v-if="!firstLoad">加载中…</span>
        </template>
        <ul v-if="items.length > 0" class="notices__list">
          <li v-for="item in items" :key="item.id">
            <button type="button" class="notice" :class="{ 'notice--unread': !item.read }" @click="open(item)">
              <span class="notice__head">
                <span v-if="!item.read" class="notice__dot" aria-hidden="true" />
                <span v-if="!item.read" class="visually-hidden">未读：</span>
                <span class="notice__title">{{ item.title }}</span>
                <time class="notice__time" :datetime="item.createTime">{{ formatShortTime(item.createTime) }}</time>
              </span>
              <span class="notice__content">{{ item.content }}</span>
            </button>
          </li>
        </ul>
      </List>
      <EmptyState v-if="!firstLoad && finished && items.length === 0" description="还没有通知" />
    </div>
  </section>
</template>

<style scoped>
.mark-all {
  min-height: 44px;
  padding: 0 0 0 var(--space-2);
  border: none;
  background: none;
  color: var(--accent);
  font: inherit;
  font-size: var(--fs-sm);
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
}

.notices-page {
  width: min(760px, 100% - 2 * var(--gutter));
  margin: 0 auto;
  padding: var(--space-4) 0 var(--space-8);
}

.forced-tip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
  padding: var(--space-3) var(--space-4);
  border: 1px solid #f0d7a8;
  border-radius: var(--radius-md);
  background: var(--warn-bg);
  color: var(--warn-text);
  font-size: var(--fs-sm);
}

.notices-card {
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
  overflow: hidden;
}

.notices__skeleton {
  padding: var(--space-5);
}

.notices__list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.notices__list li + li .notice {
  border-top: 1px solid var(--border-hairline);
}

.notice {
  display: block;
  width: 100%;
  padding: var(--space-4) var(--space-5);
  border: none;
  background: var(--bg-surface);
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition: background-color 0.18s;
}

.notice__head {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-width: 0;
}

.notice__dot {
  flex: 0 0 8px;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--accent);
}

.notice__title {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  font-size: var(--fs-base);
  color: var(--text-secondary);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.notice--unread .notice__title {
  font-weight: 600;
  color: var(--text-strong);
}

.notice__time {
  flex: 0 0 auto;
  flex-shrink: 0;
  margin-left: var(--space-2);
  padding-right: 2px;
  font-family: var(--font-num);
  font-size: var(--fs-xs);
  color: var(--text-muted);
  white-space: nowrap;
}

.notice__content {
  display: block;
  margin-top: var(--space-1);
  font-size: var(--fs-sm);
  line-height: 1.65;
  color: var(--text-secondary);
  white-space: pre-line;
  overflow-wrap: anywhere;
  /* 临时密码要能长按选中复制 */
  user-select: text;
  -webkit-user-select: text;
}

@media (hover: hover) {
  .mark-all:hover {
    color: var(--accent-d);
  }

  .notice:hover {
    background: #fcfaf6;
  }
}

@media (max-width: 480px) {
  .notice {
    padding: var(--space-4);
  }
}

@media (min-width: 681px) {
  .notices-page {
    padding-top: var(--space-6);
  }
}
</style>
