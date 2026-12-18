<script setup lang="ts">
// 我的收藏（SPEC 4.8；与文章列表共用 ArticleCard 样式，支持取消收藏）。
import { ref } from 'vue'
import { Button, List, Skeleton, showToast } from 'vant'
import { articleApi, type ArticleCard as ArticleCardItem } from '@/api/articles'
import { errorMessage } from '@/api/http'
import { meApi } from '@/api/me'
import ArticleCard from '@/components/article/ArticleCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import TopBar from '@/components/TopBar.vue'

const PAGE_SIZE = 20
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches

const items = ref<ArticleCardItem[]>([])
const page = ref(0)
const loading = ref(false)
const finished = ref(false)
const failed = ref(false)
const firstLoad = ref(true)
const firstError = ref(false)
const removingId = ref<number | null>(null)

async function loadMore() {
  loading.value = true
  failed.value = false
  firstError.value = false
  try {
    const res = await meApi.favorites(page.value + 1, PAGE_SIZE)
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

async function unfavorite(article: ArticleCardItem) {
  if (removingId.value !== null) return
  removingId.value = article.id
  try {
    await articleApi.favorite(article.id, false)
    items.value = items.value.filter((a) => a.id !== article.id)
    showToast('已取消收藏')
  } catch (e) {
    showToast(errorMessage(e))
  } finally {
    removingId.value = null
  }
}
</script>

<template>
  <TopBar title="我的收藏" />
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
      <ul v-if="items.length > 0" class="fav-grid">
        <li v-for="article in items" :key="article.id" class="fav-item">
          <ArticleCard :article="article" />
          <div class="fav-item__bar">
            <Button
              size="small"
              plain
              :loading="removingId === article.id"
              @click="unfavorite(article)"
            >
              取消收藏
            </Button>
          </div>
        </li>
      </ul>
    </List>

    <EmptyState
      v-if="!firstLoad && !firstError && finished && items.length === 0"
      description="还没有收藏文章。"
    >
      <Button type="primary" to="/articles">去看看文章</Button>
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

.fav-grid {
  display: grid;
  gap: var(--space-5);
  margin: 0;
  padding: 0;
  list-style: none;
}

.fav-item {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.fav-item__bar {
  display: flex;
  justify-content: flex-end;
}

@media (min-width: 768px) {
  .fav-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (min-width: 1120px) {
  .fav-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
</style>
