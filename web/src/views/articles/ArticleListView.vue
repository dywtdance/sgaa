<script setup lang="ts">
// 文章列表（SPEC 4.3）：按分类筛选、关键词实时搜索，认证会员多一个「我的收藏」。
// 筛选条件同步到地址栏（?category=&q=&fav=1），从详情返回时保留；列表用 Vant List 滚动加载（mobile/README.md 5.6）。
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Search, Tab, Tabs, showDialog } from 'vant'
import { articleApi, type ArticleCard as Card, type ArticleCategory } from '@/api/articles'
import { errorMessage } from '@/api/http'
import ArticleCard from '@/components/article/ArticleCard.vue'
import ContentList from '@/components/ContentList.vue'
import EmptyState from '@/components/EmptyState.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import { useAuthStore } from '@/stores/auth'

const PAGE_SIZE = 10
const FAVORITES = 'fav'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const categories = ref<ArticleCategory[]>([])
const keyword = ref(typeof route.query.q === 'string' ? route.query.q : '')
/** 'all'、分类 id 的字符串、或 'fav' */
const tab = ref(route.query.fav === '1' ? FAVORITES : typeof route.query.category === 'string' ? route.query.category : 'all')

const items = ref<Card[]>([])
const page = ref(0)
const loading = ref(false)
const finished = ref(false)
const failed = ref(false)
const total = ref(0)
let generation = 0

const searching = computed(() => keyword.value.trim() !== '')
const tabs = computed(() => [
  { name: 'all', title: '全部' },
  ...categories.value.map((c) => ({ name: String(c.id), title: c.name })),
  ...(auth.approved ? [{ name: FAVORITES, title: '我的收藏' }] : []),
])

async function load() {
  const current = generation
  loading.value = true
  failed.value = false
  try {
    const result = await articleApi.page({
      categoryId: tab.value !== 'all' && tab.value !== FAVORITES ? Number(tab.value) : null,
      keyword: keyword.value.trim(),
      favorites: tab.value === FAVORITES,
      page: page.value + 1,
      size: PAGE_SIZE,
    })
    if (current !== generation) return
    page.value = result.page
    total.value = result.total
    items.value.push(...result.records)
    finished.value = items.value.length >= result.total || result.records.length === 0
  } catch (e) {
    if (current !== generation) return
    failed.value = true
    if (items.value.length) void showDialog({ message: errorMessage(e) })
  } finally {
    if (current === generation) loading.value = false
  }
}

function reset() {
  generation++
  items.value = []
  page.value = 0
  total.value = 0
  failed.value = false
  finished.value = false
  loading.value = false
  void load()
  const query: Record<string, string> = {}
  if (tab.value === FAVORITES) query.fav = '1'
  else if (tab.value !== 'all') query.category = tab.value
  if (searching.value) query.q = keyword.value.trim()
  void router.replace({ query })
}

let timer: number | undefined
watch(keyword, () => {
  window.clearTimeout(timer)
  timer = window.setTimeout(reset, 300)
})
// 离开页面时取消未触发的搜索，避免卸载后仍去请求并改写路由
onBeforeUnmount(() => window.clearTimeout(timer))
watch(tab, reset)
// 退出登录或认证状态变化后，「我的收藏」不可用时回到全部
watch(() => auth.approved, (ok) => {
  if (!ok && tab.value === FAVORITES) tab.value = 'all'
})

function clearSearch() {
  keyword.value = ''
}

function aboutSubmission() {
  void showDialog({
    title: '会员投稿（二期）',
    message: '一期文章由秘书处统一编辑发布。会员投稿将在二期开放，如有稿件可先联系秘书处。',
    confirmButtonText: '知道了',
  })
}

onMounted(async () => {
  try {
    categories.value = await articleApi.categories()
  } catch {
    // 分类取不到时只显示「全部」，列表照常
  }
  if (tab.value !== 'all' && !tabs.value.some((t) => t.name === tab.value)) tab.value = 'all'
})
</script>

<template>
  <section class="container articles">
    <SectionHeading title="文章" eyebrow="会务动态 · 校友故事" page>
      <button type="button" class="submit-entry" @click="aboutSubmission">我要投稿（二期）</button>
    </SectionHeading>

    <Search v-model="keyword" class="search" shape="round" placeholder="搜索文章标题或摘要" aria-label="搜索文章"
      :clearable="true" @search="reset" />
    <Tabs v-model:active="tab" class="filters" shrink :line-width="20" background="transparent">
      <Tab v-for="t in tabs" :key="t.name" :name="t.name" :title="t.title" />
    </Tabs>

    <p v-if="searching && !loading && items.length" class="result-count" role="status">找到 {{ total }} 篇相关文章</p>

    <ContentList v-model:loading="loading" v-model:error="failed" :empty="items.length === 0" :finished="finished"
      @load="load">
      <div class="grid">
        <ArticleCard v-for="a in items" :key="a.id" :article="a" />
      </div>
      <template #empty>
        <EmptyState v-if="searching" image="search" description="没有找到相关文章">
          <button type="button" class="text-button" @click="clearSearch">清除搜索</button>
        </EmptyState>
        <EmptyState v-else-if="tab === FAVORITES" description="还没有收藏文章，看到喜欢的文章点「收藏」吧">
          <button type="button" class="text-button" @click="tab = 'all'">去看看文章</button>
        </EmptyState>
        <EmptyState v-else description="暂无文章" />
      </template>
    </ContentList>
  </section>
</template>

<style scoped>
.articles {
  padding-block: 24px 32px;
}

.articles :deep(.section-heading) {
  margin-bottom: 16px;
}

.submit-entry, .text-button {
  min-height: 44px;
  padding: 0 4px;
  border: none;
  background: none;
  color: var(--accent);
  font-size: var(--fs-sm);
  font-weight: 600;
  cursor: pointer;
}

.search {
  padding: 0;
  background: none;
  --van-search-content-background: var(--paper);
  --van-search-input-height: 44px;
}

.search :deep(.van-search__content) {
  border: 1px solid var(--line2);
}

.search :deep(input) {
  font-size: 16px;
}

.filters {
  margin: 8px -8px 12px;
  --van-tabs-line-height: 44px;
  --van-tab-font-size: var(--fs-base);
  --van-tab-text-color: var(--ink2);
  --van-tab-active-text-color: var(--accent);
  --van-tabs-bottom-bar-color: var(--accent);
}

.filters :deep(.van-tab--active) {
  font-weight: 700;
}

.result-count {
  margin: 0 0 12px;
  color: var(--muted);
  font-size: var(--fs-sm);
}

.grid {
  display: grid;
  gap: 12px;
}

@media (min-width: 681px) {
  .grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 20px;
  }
}

@media (min-width: 1024px) {
  .articles {
    padding-top: 48px;
  }

  .grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 24px;
  }
}

@media (hover: hover) {
  .submit-entry:hover, .text-button:hover {
    color: var(--accent-d);
  }
}
</style>
