<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Button, Icon, Tab, Tabs } from 'vant'
import { eventsApi, type EventItem } from '@/api/events'
import BaseCard from '@/components/BaseCard.vue'
import ContentList from '@/components/ContentList.vue'
import EmptyState from '@/components/EmptyState.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const filters = computed(() => [
  { key: 'all', label: '全部' },
  { key: 'open', label: '报名中' },
  { key: 'closed', label: '满额/截止' },
  { key: 'past', label: '往期回顾' },
  ...(auth.approved ? [{ key: 'mine', label: '我已报名' }] : []),
])
const filter = computed(() => filters.value.find(f => f.key === route.query.filter)?.key ?? 'all')
const items = ref<EventItem[]>([])
const loading = ref(false)
const failed = ref(false)
const finished = ref(false)
let page = 0
let generation = 0

function select(key: string) {
  void router.replace({ query: key === 'all' ? {} : { filter: key } })
}

async function load() {
  const current = generation
  loading.value = true
  try {
    const result = await eventsApi.page(filter.value, page + 1)
    if (current !== generation) return
    items.value.push(...result.records)
    page++
    finished.value = items.value.length >= result.total || result.records.length === 0
  } catch {
    if (current === generation) failed.value = true
  } finally {
    if (current === generation) loading.value = false
  }
}

watch(filter, () => {
  generation++
  items.value = []
  page = 0
  failed.value = finished.value = false
  void load()
})
</script>

<template>
  <section class="container events">
    <SectionHeading title="校友活动" eyebrow="相聚韶院" page />
    <Tabs :active="filter" shrink background="transparent" class="filters" @change="select">
      <Tab v-for="f in filters" :key="f.key" :name="f.key" :title="f.label" />
    </Tabs>
    <ContentList v-model:loading="loading" v-model:error="failed" :empty="!items.length" :finished="finished"
      @load="load">
      <div class="events-grid">
        <BaseCard v-for="item in items" :key="item.id" action event
          :featured="item.showInBanner && item.phase === 'open'" @click="router.push('/event/' + item.id)">
          <template #date>
            <span>{{ Number(item.startTime.slice(5, 7)) }} 月</span>
            <strong class="day">{{ item.startTime.slice(8, 10) }}</strong>
          </template>
          <span class="meta">
            <strong :class="{ open: item.phase === 'open' }">{{ item.phaseText }}</strong>
            <span v-if="item.categoryName">{{ item.categoryName }}</span>
          </span>
          <strong class="title">{{ item.title }}</strong>
          <span class="info"><Icon name="clock-o" />{{ item.startTime.slice(0, 16).replace('T', ' ') }}</span>
          <span v-if="item.location" class="info"><Icon name="location-o" />{{ item.location }}</span>
          <span v-if="item.phase === 'open'" class="remaining">
            {{ item.capacity ? '剩余 ' + (item.capacity - item.registeredCount) + ' 席' : '不限名额' }}
          </span>
        </BaseCard>
      </div>
      <template #empty>
        <EmptyState :description="filter === 'mine' ? '你还没有报名活动' : '暂无符合条件的活动'">
          <Button v-if="filter !== 'all'" type="primary" @click="select('all')">查看全部活动</Button>
          <Button v-else type="primary" to="/articles">去看看文章</Button>
        </EmptyState>
      </template>
    </ContentList>
  </section>
</template>

<style scoped>
.events { padding-block: 28px; }
.filters {
  margin: 0 calc(-1 * var(--gutter)) 20px;
  --van-tabs-line-height: 46px;
  --van-tab-text-color: var(--ink2);
  --van-tab-active-text-color: var(--accent);
}
.filters :deep(.van-tab) { min-width: 44px; padding-inline: 7px; font-size: var(--fs-sm); }
.events-grid { display: grid; gap: 16px; grid-template-columns: minmax(0, 1fr); }
.events-grid :deep(.card) { align-items: flex-start; padding: 18px 16px; }
.events-grid :deep(.date) { min-width: 64px; font-size: var(--fs-sm); }
.day { display: block; font: 700 30px/1.1 var(--serif); }
.meta, .info { display: flex; align-items: center; gap: 8px; color: var(--muted); font-size: var(--fs-sm); }
.meta { gap: 14px; flex-wrap: wrap; }
.open { color: var(--accent); }
.title { display: block; margin-block: 5px 10px; font: 700 var(--fs-lg)/1.4 var(--serif); }
.remaining { display: block; margin-top: 6px; color: var(--ochre); font-size: var(--fs-sm); }
@media (min-width: 681px) {
  .filters { margin-inline: 0; }
  .filters :deep(.van-tab) { padding-inline: 14px; font-size: var(--fs-base); }
  .events-grid :deep(.card) { padding: 24px; gap: 24px; }
}
@media (min-width: 1024px) {
  .events-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 24px; }
}
</style>
