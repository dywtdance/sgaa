<script setup lang="ts">
// 我的报名（SPEC 4.8；列表三态按 design/mobile/README.md 5.6）：
// 仅展示当前认证会员的有效报名；未结束且未签到时可取消报名并释放活动名额。
import { ref } from 'vue'
import { Button, List, Skeleton, showConfirmDialog, showToast } from 'vant'
import { eventsApi } from '@/api/events'
import { errorMessage } from '@/api/http'
import { meApi, type MyRegistrationItem } from '@/api/me'
import EmptyState from '@/components/EmptyState.vue'
import TopBar from '@/components/TopBar.vue'
import { formatShortTime } from '@/utils/format'

const PAGE_SIZE = 20
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches

const items = ref<MyRegistrationItem[]>([])
const page = ref(0)
const loading = ref(false)
const finished = ref(false)
const failed = ref(false)
const firstLoad = ref(true)
const firstError = ref(false)
const cancellingId = ref<number | null>(null)

async function loadMore() {
  loading.value = true
  failed.value = false
  firstError.value = false
  try {
    const res = await meApi.registrations(page.value + 1, PAGE_SIZE)
    page.value = res.page
    items.value.push(...res.records)
    finished.value = items.value.length >= res.total || res.records.length === 0
  } catch (e) {
    failed.value = true
    if (items.value.length === 0) firstError.value = true
    showToast(errorMessage(e))
  } finally {
    loading.value = false
    firstLoad.value = false
  }
}

function retry() {
  items.value = []
  page.value = 0
  finished.value = false
  failed.value = false
  firstLoad.value = true
  firstError.value = false
  void loadMore()
}

async function cancelRegistration(item: MyRegistrationItem) {
  if (cancellingId.value !== null) return
  try {
    await showConfirmDialog({
      title: '取消报名',
      message: `确定取消《${item.eventTitle}》的报名吗？取消后将释放所占名额。`,
      confirmButtonText: '确认取消',
      cancelButtonText: '暂不取消',
    })
  } catch {
    return
  }
  cancellingId.value = item.eventId
  try {
    await eventsApi.cancel(item.eventId)
    items.value = items.value.filter((row) => row.registrationId !== item.registrationId)
    showToast('已取消报名')
  } catch (e) {
    showToast(errorMessage(e))
  } finally {
    cancellingId.value = null
  }
}

function phaseTone(phase: MyRegistrationItem['phase']): string {
  if (phase === 'open') return 'ok'
  if (phase === 'ended') return 'off'
  return 'warn'
}
</script>

<template>
  <TopBar title="我的报名" />
  <section class="container subpage">
    <div v-if="firstLoad" class="skeleton-stack">
      <Skeleton v-for="n in 3" :key="n" :row="3" :animate="!reducedMotion" class="skeleton-card" />
    </div>

    <EmptyState v-if="firstError" image="network" @retry="retry" />

    <List
      v-else
      v-model:loading="loading"
      v-model:error="failed"
      :finished="finished"
      :finished-text="items.length > 0 ? '没有更多了' : ''"
      error-text="加载失败，点击重试"
      @load="loadMore"
    >
      <template #loading>
        <span v-if="!firstLoad">加载中...</span>
      </template>
      <ul v-if="items.length > 0" class="reg-list">
        <li v-for="item in items" :key="item.registrationId" class="reg-card">
          <div class="reg-card__head">
            <span class="pill" :class="`pill--${phaseTone(item.phase)}`">{{ item.phaseText }}</span>
            <span v-if="item.checkedIn" class="pill pill--ok">已签到</span>
            <span v-if="item.categoryName" class="reg-card__cat">{{ item.categoryName }}</span>
          </div>
          <h2 class="reg-card__title">
            <RouterLink :to="`/event/${item.eventId}`" class="reg-card__link">{{ item.eventTitle }}</RouterLink>
          </h2>
          <dl class="reg-card__meta">
            <div>
              <dt>活动时间</dt>
              <dd>{{ formatShortTime(item.startTime) }} – {{ formatShortTime(item.endTime) }}</dd>
            </div>
            <div v-if="item.location">
              <dt>活动地点</dt>
              <dd>{{ item.location }}</dd>
            </div>
            <div>
              <dt>报名人数</dt>
              <dd>{{ item.attendees }} 人（报名于 {{ formatShortTime(item.registeredAt) }}）</dd>
            </div>
          </dl>
          <div class="reg-card__actions">
            <Button size="small" :to="`/event/${item.eventId}`">查看活动</Button>
            <Button
              v-if="item.canCancel"
              size="small"
              plain
              type="primary"
              :loading="cancellingId === item.eventId"
              @click="cancelRegistration(item)"
            >
              取消报名
            </Button>
            <span v-else-if="item.checkedIn" class="reg-card__note">已签到，如需调整请联系活动负责人</span>
          </div>
        </li>
      </ul>
    </List>

    <EmptyState
      v-if="!firstLoad && !firstError && finished && items.length === 0"
      description="还没有报名任何活动。"
    >
      <Button type="primary" to="/events">去看看活动</Button>
    </EmptyState>
  </section>
</template>

<style scoped>
.subpage {
  padding-block: var(--space-5) var(--space-8);
}

.skeleton-stack {
  display: grid;
  gap: var(--space-3);
}

.skeleton-card {
  padding: var(--space-4);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
}

.reg-list {
  display: grid;
  gap: var(--space-4);
  margin: 0;
  padding: 0;
  list-style: none;
}

.reg-card {
  padding: var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.reg-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
  margin-bottom: var(--space-2);
}

.pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 10px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-xs);
  font-weight: 600;
  line-height: 1.5;
}

.pill--ok {
  color: var(--ok-text);
  background: var(--ok-bg);
}

.pill--warn {
  color: var(--warn-text);
  background: var(--warn-bg);
}

.pill--off {
  color: var(--off-text);
  background: var(--off-bg);
}

.reg-card__cat {
  font-size: var(--fs-xs);
  color: var(--muted);
}

.reg-card__title {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-md);
  line-height: 1.45;
}

.reg-card__link {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  color: var(--ink);
  text-decoration: none;
}

.reg-card__link:hover {
  color: var(--accent-d);
}

.reg-card__meta {
  display: grid;
  gap: var(--space-1);
  margin: 0 0 var(--space-4);
  font-size: var(--fs-sm);
  color: var(--ink2);
}

.reg-card__meta div {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.reg-card__meta dt {
  flex: none;
  color: var(--muted);
}

.reg-card__meta dd {
  margin: 0;
}

.reg-card__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-3);
}

.reg-card__note {
  font-size: var(--fs-xs);
  color: var(--muted);
}

@media (min-width: 768px) {
  .reg-list {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
