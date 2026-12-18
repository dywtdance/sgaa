<script setup lang="ts">
// 我的留言与评论（SPEC 4.8）：列出本人提交的全部留言与评论，标明「公开中」或「已下架」及所属文章或留言。
// 纯文本内容仅用双花括号渲染，不使用 v-html（AGENTS.md 3.1）。
import { ref } from 'vue'
import { Button, List, Skeleton, showToast } from 'vant'
import { errorMessage } from '@/api/http'
import { meApi, type MyContentItem, type MyContentKind } from '@/api/me'
import EmptyState from '@/components/EmptyState.vue'
import TopBar from '@/components/TopBar.vue'
import { formatShortTime } from '@/utils/format'

const PAGE_SIZE = 20
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches

const items = ref<MyContentItem[]>([])
const page = ref(0)
const loading = ref(false)
const finished = ref(false)
const failed = ref(false)
const firstLoad = ref(true)
const firstError = ref(false)

async function loadMore() {
  loading.value = true
  failed.value = false
  firstError.value = false
  try {
    const res = await meApi.contents(page.value + 1, PAGE_SIZE)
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

function kindLabel(kind: MyContentKind): string {
  switch (kind) {
    case 'guestbook_post':
      return '留言板'
    case 'guestbook_comment':
      return '留言回复'
    case 'article_comment':
      return '文章评论'
  }
}

function targetPrefix(kind: MyContentKind): string {
  switch (kind) {
    case 'article_comment':
      return '所属文章：'
    case 'guestbook_comment':
      return '所属留言：'
    case 'guestbook_post':
      return '发布于：'
  }
}
</script>

<template>
  <TopBar title="我的留言与评论" />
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
      <ul v-if="items.length > 0" class="content-list">
        <li v-for="item in items" :key="`${item.kind}-${item.id}`" class="content-card">
          <div class="content-card__head">
            <span class="content-card__kind">{{ kindLabel(item.kind) }}</span>
            <span v-if="item.categoryName" class="content-card__tag">{{ item.categoryName }}</span>
            <span class="pill" :class="item.status === 'approved' ? 'pill--ok' : 'pill--off'">
              {{ item.statusText }}
            </span>
            <time class="content-card__time" :datetime="item.createTime">{{ formatShortTime(item.createTime) }}</time>
          </div>

          <p class="content-card__body">{{ item.content }}</p>

          <p v-if="item.status === 'hidden' && item.hideReason" class="content-card__reason">
            下架原因：{{ item.hideReason }}
          </p>

          <div class="content-card__foot">
            <span class="content-card__target">{{ targetPrefix(item.kind) }}{{ item.targetTitle }}</span>
            <RouterLink v-if="item.targetLink" :to="item.targetLink" class="content-card__go">
              前往查看
            </RouterLink>
          </div>
        </li>
      </ul>
    </List>

    <EmptyState
      v-if="!firstLoad && !firstError && finished && items.length === 0"
      description="还没有发表过留言或评论。"
    >
      <Button type="primary" to="/guestbook">去留言板</Button>
      <Button to="/articles">去看看文章</Button>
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

.content-list {
  display: grid;
  gap: var(--space-4);
  margin: 0;
  padding: 0;
  list-style: none;
  max-width: 800px;
}

.content-card {
  padding: var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.content-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
  margin-bottom: var(--space-3);
}

.content-card__kind {
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--ink);
}

.content-card__tag {
  font-size: var(--fs-xs);
  color: var(--ochre);
  font-weight: 600;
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

.pill--off {
  color: var(--off-text);
  background: var(--off-bg);
}

.content-card__time {
  margin-left: auto;
  font-size: var(--fs-xs);
  color: var(--muted);
}

.content-card__body {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-base);
  line-height: 1.7;
  color: var(--ink);
  white-space: pre-line;
}

.content-card__reason {
  margin: 0 0 var(--space-3);
  padding: var(--space-2) var(--space-3);
  border-radius: var(--r-md);
  background: var(--warn-bg);
  color: var(--warn-text);
  font-size: var(--fs-xs);
}

.content-card__foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
  padding-top: var(--space-2);
  border-top: 1px solid var(--line);
  font-size: var(--fs-xs);
  color: var(--muted);
}

.content-card__target {
  min-width: 0;
  overflow-wrap: anywhere;
}

.content-card__go {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding-inline: var(--space-2);
  color: var(--accent);
  font-size: var(--fs-sm);
  font-weight: 600;
  text-decoration: none;
}

.content-card__go:hover {
  color: var(--accent-d);
  text-decoration: underline;
}
</style>
