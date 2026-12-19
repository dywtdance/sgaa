<script setup lang="ts">
// 顶栏通知铃铛（sgaa/SPEC.md 4.10“管理员通知”）：未读角标，点击打开通知抽屉；点一条标为已读并跳到对应页面。
// 未读数在打开页面、切换页面时刷新，页面停留时每 2 分钟刷新一次（标签页在后台时不请求）。
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Bell } from '@element-plus/icons-vue'
import { errorMessage } from '@/api/http'
import { notificationApi, type AdminNotification } from '@/api/notifications'
import { formatTime } from '@/utils/labels'
import EmptyState from './EmptyState.vue'

const PAGE_SIZE = 20
const POLL_MS = 120_000

const route = useRoute()
const router = useRouter()

const unread = ref(0)
const open = ref(false)
const items = ref<AdminNotification[]>([])
const page = ref(0)
const total = ref(0)
const loading = ref(false)

const label = computed(() => (unread.value > 0 ? `通知，${unread.value} 条未读` : '通知'))
const hasMore = computed(() => items.value.length < total.value)

async function refreshUnread() {
  try {
    unread.value = (await notificationApi.unreadCount()).count
  } catch {
    // 角标取不到不影响页面
  }
}

async function loadPage(next: number) {
  loading.value = true
  try {
    const result = await notificationApi.page(next, PAGE_SIZE)
    items.value = next === 1 ? result.records : [...items.value, ...result.records]
    page.value = result.page
    total.value = result.total
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

function show() {
  open.value = true
  void loadPage(1)
  void refreshUnread()
}

async function select(item: AdminNotification) {
  if (!item.read) {
    item.read = true
    unread.value = Math.max(0, unread.value - 1)
    notificationApi.markRead([item.id]).catch(() => {
      // 标记失败不打扰，下次打开仍显示未读
    })
  }
  if (item.link) {
    open.value = false
    await router.push(item.link)
  }
}

async function markAllRead() {
  try {
    await notificationApi.markRead()
    items.value.forEach((n) => (n.read = true))
    await refreshUnread()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

let timer: number | undefined

function onVisible() {
  if (document.visibilityState === 'visible') void refreshUnread()
}

onMounted(() => {
  void refreshUnread()
  timer = window.setInterval(() => {
    if (document.visibilityState === 'visible') void refreshUnread()
  }, POLL_MS)
  document.addEventListener('visibilitychange', onVisible)
})

onBeforeUnmount(() => {
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', onVisible)
})

watch(() => route.fullPath, () => void refreshUnread())
</script>

<template>
  <el-badge :value="unread" :max="99" :hidden="unread === 0" class="bell">
    <el-button text class="bell__button" :aria-label="label" @click="show">
      <el-icon :size="20"><Bell /></el-icon>
    </el-button>
  </el-badge>

  <el-drawer v-model="open" size="min(420px, 100vw)" direction="rtl">
    <template #header>
      <div class="drawer-head">
        <h2 class="drawer-head__title">通知</h2>
        <el-button v-if="unread > 0" link type="primary" @click="markAllRead">全部已读</el-button>
      </div>
    </template>

    <div v-loading="loading && items.length === 0">
      <EmptyState v-if="!loading && items.length === 0" description="还没有通知" compact />
      <ul v-else class="notices">
        <li v-for="item in items" :key="item.id">
          <button type="button" class="notice" :class="{ 'notice--unread': !item.read }" @click="select(item)">
            <span class="notice__head">
              <span v-if="!item.read" class="notice__dot" aria-hidden="true" />
              <span class="notice__title">
                <span v-if="!item.read" class="visually-hidden">未读：</span>{{ item.title }}
              </span>
              <time class="notice__time" :datetime="item.createTime">{{ formatTime(item.createTime) }}</time>
            </span>
            <span class="notice__content">{{ item.content }}</span>
          </button>
        </li>
      </ul>
      <div v-if="hasMore" class="more">
        <el-button :loading="loading" @click="loadPage(page + 1)">加载更多</el-button>
      </div>
    </div>
  </el-drawer>
</template>

<style scoped>
.bell {
  margin-right: var(--space-2);
}

.bell :deep(.el-badge__content) {
  top: 6px;
  right: 8px;
  border: 2px solid var(--bg);
  background: var(--accent);
  font-family: var(--num);
}

.bell__button {
  width: 40px;
  min-width: 40px;
  height: 40px;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 50%;
  background: var(--paper);
  color: var(--ink2);
}

.bell__button:hover {
  border-color: var(--line2);
  background: var(--paper);
  color: var(--accent);
}

.drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
}

.drawer-head__title {
  margin: 0;
  color: var(--ink);
  font-family: var(--serif);
  font-size: var(--fs-md);
  font-weight: 700;
}

.notices {
  margin: 0;
  padding: 0;
  list-style: none;
}

.notice {
  display: block;
  width: 100%;
  padding: 12px 10px;
  border: none;
  border-bottom: 1px solid var(--line-soft);
  border-radius: 8px;
  transition: background-color 0.15s var(--ease-out);
  background: none;
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.notice:hover {
  background: #faf5ec;
}

.notice:hover .notice__title {
  color: var(--text-primary);
}

.notice__head {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.notice__dot {
  flex: 0 0 8px;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--accent);
}

.notice__title {
  flex: 1;
  min-width: 0;
  color: var(--text-secondary);
}

.notice--unread .notice__title {
  font-weight: 600;
  color: var(--text-strong);
}

.notice__time {
  flex: 0 0 auto;
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.notice__content {
  display: block;
  margin-top: var(--space-1);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.more {
  display: flex;
  justify-content: center;
  padding: var(--space-4) 0;
}
</style>
