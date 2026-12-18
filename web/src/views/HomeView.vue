<script setup lang="ts">
// 首页（docs/plan/08-home.md；SPEC 4.1、4.10；DESIGN.md 方向 A；mobile/README.md 5.1、5.6）。
// 首屏数据由 GET /api/home 一次聚合返回，减少冷启动请求；切换文章栏目或继续下滑时复用 /api/articles 分页加载。
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Button, Icon, Tab, Tabs } from 'vant'
import { articleApi, type ArticleCard as ArticleCardItem } from '@/api/articles'
import { homeApi, type HomeAnnouncement, type HomePayload } from '@/api/home'
import BaseCard from '@/components/BaseCard.vue'
import BottomSheet from '@/components/BottomSheet.vue'
import ContentList from '@/components/ContentList.vue'
import ContentSkeleton from '@/components/ContentSkeleton.vue'
import EmptyState from '@/components/EmptyState.vue'
import PhotoLightbox from '@/components/PhotoLightbox.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import ArticleCard from '@/components/article/ArticleCard.vue'
import HomeBanner from '@/components/home/HomeBanner.vue'
import HomeStatusCard from '@/components/home/HomeStatusCard.vue'
import { useAuthStore } from '@/stores/auth'
import { formatCount, formatDate, formatShortTime } from '@/utils/format'

const ARTICLE_PAGE_SIZE = 10

const auth = useAuthStore()
const router = useRouter()

const home = ref<HomePayload | null>(null)
const homeLoading = ref(true)
const homeError = ref(false)

// 文章流状态：默认「全部」直接复用首页聚合首屏数据，切分类或滚动下一页再调 /api/articles
const activeCategory = ref<string>('all')
const articleItems = ref<ArticleCardItem[]>([])
const articlePage = ref(0)
const articleLoading = ref(false)
const articleFinished = ref(false)
const articleError = ref(false)
let articleGen = 0

// 照片精选灯箱
const lightboxOpen = ref(false)
const lightboxIndex = ref(0)

// 全站公告详情抽屉（无跳转链接时展示完整正文）
const activeAnnouncement = ref<HomeAnnouncement | null>(null)
const announcementSheetOpen = computed({
  get: () => activeAnnouncement.value !== null,
  set: (v: boolean) => {
    if (!v) activeAnnouncement.value = null
  },
})

const categoryTabs = computed(() => [
  { name: 'all', title: '全部' },
  ...(home.value?.articleCategories ?? []).map((c) => ({ name: String(c.id), title: c.name })),
])

const showPinnedSpotlight = computed(() => activeCategory.value === 'all' && home.value?.pinnedArticle !== null)

/** 「全部」标签页若顶部已展示置顶焦点卡，则在下方文章流中去重，避免同一篇文章连续出现两次。 */
const visibleArticles = computed(() => {
  const pinnedId = showPinnedSpotlight.value ? home.value?.pinnedArticle?.id : null
  if (!pinnedId) return articleItems.value
  return articleItems.value.filter((a) => a.id !== pinnedId)
})

const pinnedCover = computed(() => {
  const p = home.value?.pinnedArticle
  return p ? p.coverThumbUrl || p.coverUrl : null
})

const heroPhotos = computed(() => home.value?.featuredPhotos.slice(0, 3) ?? [])

const heroUpcomingEvent = computed(() => {
  const list = home.value?.upcomingEvents ?? []
  return list.find((e) => e.phase === 'open') ?? list[0] ?? null
})

const pageRef = ref<HTMLElement>()
let revealObserver: IntersectionObserver | null = null

function setupReveal() {
  revealObserver?.disconnect()
  revealObserver = null
  const root = pageRef.value
  if (!root) return
  const targets = Array.from(root.querySelectorAll<HTMLElement>('.reveal-item'))
  if (!targets.length) return
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  if (reduced || typeof IntersectionObserver === 'undefined') {
    targets.forEach((el) => el.classList.add('is-visible'))
    return
  }
  revealObserver = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting) {
          entry.target.classList.add('is-visible')
          revealObserver?.unobserve(entry.target)
        }
      }
    },
    { rootMargin: '0px 0px -6% 0px', threshold: 0.04 },
  )
  targets.forEach((el) => {
    const rect = el.getBoundingClientRect()
    if (rect.top < window.innerHeight * 0.96) {
      el.classList.add('is-visible')
    } else {
      el.classList.add('reveal-ready')
      revealObserver?.observe(el)
    }
  })
}

function seedArticlesFromHome(payload: HomePayload) {
  articleGen++
  activeCategory.value = 'all'
  articleItems.value = [...payload.articles]
  articlePage.value = 1
  articleError.value = false
  articleLoading.value = false
  articleFinished.value = payload.articles.length >= payload.articleTotal || payload.articles.length === 0
}

async function loadHome() {
  homeLoading.value = true
  homeError.value = false
  try {
    const payload = await homeApi.get()
    home.value = payload
    seedArticlesFromHome(payload)
    await nextTick()
    setupReveal()
  } catch {
    homeError.value = true
  } finally {
    homeLoading.value = false
  }
}

async function loadMoreArticles() {
  if (articleFinished.value) {
    articleLoading.value = false
    return
  }
  const current = articleGen
  articleLoading.value = true
  articleError.value = false
  try {
    const categoryId = activeCategory.value === 'all' ? null : Number(activeCategory.value)
    const result = await articleApi.page({
      categoryId,
      page: articlePage.value + 1,
      size: ARTICLE_PAGE_SIZE,
    })
    if (current !== articleGen) return
    articlePage.value = result.page
    articleItems.value.push(...result.records)
    articleFinished.value = articleItems.value.length >= result.total || result.records.length === 0
  } catch {
    if (current === articleGen) articleError.value = true
  } finally {
    if (current === articleGen) articleLoading.value = false
  }
}

function selectCategory(name: string | number) {
  const next = String(name)
  if (next === activeCategory.value) return
  activeCategory.value = next
  if (next === 'all' && home.value) {
    seedArticlesFromHome(home.value)
    return
  }
  articleGen++
  articleItems.value = []
  articlePage.value = 0
  articleError.value = false
  articleFinished.value = false
  articleLoading.value = false
  void loadMoreArticles()
}

function openPhoto(index: number) {
  lightboxIndex.value = index
  lightboxOpen.value = true
}

function isSafeInternalLink(link: string | null | undefined): link is string {
  return typeof link === 'string' && link.startsWith('/') && !link.startsWith('//')
}

function openAnnouncement(item: HomeAnnouncement) {
  if (isSafeInternalLink(item.link)) {
    void router.push(item.link)
    return
  }
  activeAnnouncement.value = item
}

function remainingSeats(capacity: number, registered: number): string {
  if (!capacity) return '不限名额'
  return `剩余 ${Math.max(0, capacity - registered)} 席`
}

onMounted(() => {
  void loadHome()
})

onBeforeUnmount(() => {
  revealObserver?.disconnect()
})

// 登录、退出或审核状态变化时刷新首页聚合，确保身份状态卡片实时同步
watch(
  () => `${auth.me?.id ?? 'guest'}:${auth.me?.status ?? 'guest'}`,
  (_now, prev) => {
    if (prev !== undefined) void loadHome()
  },
)
</script>

<template>
  <div ref="pageRef" class="container home-page">
    <!-- 首屏加载与错误重试 -->
    <div v-if="homeLoading && !home" class="home-skeleton">
      <ContentSkeleton layout="detail" />
      <ContentSkeleton layout="list" />
    </div>
    <EmptyState v-else-if="homeError && !home" image="network" @retry="loadHome" />

    <template v-else-if="home">
      <!-- 1. 首页活动轮播 / 滚动消息条 -->
      <HomeBanner v-if="home.banner.enabled && home.banner.items.length" :banner="home.banner" />

      <!-- 2. 首屏：桌面端与下方主栏/336px 侧栏严格对齐；移动端单列 + 紧凑地理信息条 -->
      <section class="hero-section">
        <div v-if="home.viewerStatus.role === 'guest'" class="glass-hero hero-primary">
          <p class="eyebrow">欢迎回家 · {{ home.profile.siteName }}</p>
          <h1 v-if="home.profile.slogan" class="hero-title">{{ home.profile.slogan }}</h1>
          <h1 v-else class="hero-title">北江由此出发，<br />你也是。<em>欢迎回家。</em></h1>
          <p class="hero-lead">
            {{ home.profile.intro || '浈江与武江在韶关汇成北江。一届届校友从丹霞山下走向各地。' }}
          </p>
          <div class="hero-actions">
            <Button type="primary" to="/apply">
              申请加入 <Icon name="arrow" aria-hidden="true" />
            </Button>
            <Button to="/login">账号登录</Button>
            <Button to="/guestbook">校友留言板</Button>
          </div>
        </div>
        <HomeStatusCard v-else class="hero-primary" :viewer="home.viewerStatus" :profile="home.profile" />

        <!-- 桌面端右侧 336px 展示卡（与下方实时统计侧栏同宽对齐） -->
        <aside class="hero-showcase" aria-label="校友会风貌与快捷预览">
          <div
            v-if="heroPhotos.length"
            class="hero-mosaic"
            :class="{
              'hero-mosaic--single': heroPhotos.length === 1,
              'hero-mosaic--pair': heroPhotos.length === 2,
            }"
          >
            <button
              v-for="(photo, idx) in heroPhotos"
              :key="photo.id"
              type="button"
              class="hero-mosaic__tile"
              :class="{ 'hero-mosaic__tile--lead': idx === 0 }"
              :aria-label="`查看大图：${photo.title}`"
              @click="openPhoto(idx)"
            >
              <img
                :src="photo.thumbUrl || photo.url"
                :alt="photo.title"
                decoding="async"
                class="hero-mosaic__img"
              />
              <span class="glass-caption hero-mosaic__caption">
                <span class="hero-mosaic__title">{{ photo.title }}</span>
              </span>
            </button>
          </div>

          <div v-else class="glass-hero hero-badge">
            <svg class="hero-badge__rings" viewBox="0 0 180 180" fill="none" aria-hidden="true">
              <circle cx="132" cy="48" r="96" stroke="currentColor" stroke-opacity=".11" stroke-width="1.2" />
              <circle cx="132" cy="48" r="72" stroke="currentColor" stroke-opacity=".16" stroke-width="1" />
              <circle cx="132" cy="48" r="48" stroke="currentColor" stroke-opacity=".22" stroke-width="1.3" />
              <circle cx="132" cy="48" r="26" stroke="currentColor" stroke-opacity=".28" stroke-width="1" />
              <circle cx="132" cy="48" r="7" fill="currentColor" fill-opacity=".26" />
            </svg>

            <div class="hero-badge__head">
              <span class="hero-badge__seal" aria-hidden="true">
                <img src="/rings.svg" alt="" width="24" height="24" />
              </span>
              <span class="hero-badge__kicker">丹霞年轮 · 母校印记</span>
            </div>

            <ul class="hero-geo" aria-label="学校概况">
              <li>
                <strong>1958</strong>
                <span>建校</span>
              </li>
              <li>
                <strong>广东韶关</strong>
                <span>北江起点</span>
              </li>
              <li>
                <strong>丹霞山</strong>
                <span>世界自然遗产</span>
              </li>
            </ul>

            <div v-if="heroUpcomingEvent" class="hero-badge__event">
              <div class="hero-badge__event-meta">
                <span class="hero-badge__event-date">
                  {{ Number(heroUpcomingEvent.startTime.slice(5, 7)) }} 月 {{ heroUpcomingEvent.startTime.slice(8, 10) }} 日
                </span>
                <span :class="{ 'hero-badge__event-open': heroUpcomingEvent.phase === 'open' }">
                  {{ heroUpcomingEvent.phaseText }}
                </span>
              </div>
              <p class="hero-badge__event-title">{{ heroUpcomingEvent.title }}</p>
              <RouterLink :to="`/event/${heroUpcomingEvent.id}`" class="hero-badge__link">
                查看报名 <Icon name="arrow" aria-hidden="true" />
              </RouterLink>
            </div>

            <nav v-else class="hero-badge__links" aria-label="快捷入口">
              <RouterLink to="/photos" class="hero-quick">
                <span>照片墙</span>
                <Icon name="arrow" aria-hidden="true" />
              </RouterLink>
              <RouterLink to="/guestbook" class="hero-quick">
                <span>校友留言板</span>
                <Icon name="arrow" aria-hidden="true" />
              </RouterLink>
              <RouterLink to="/join" class="hero-quick">
                <span>加入我们</span>
                <Icon name="arrow" aria-hidden="true" />
              </RouterLink>
            </nav>
          </div>
        </aside>

        <!-- 移动端 / 平板端紧凑地理信息条，避免首屏臃肿 -->
        <p class="hero-geo-strip" aria-label="学校概况">
          <span>1958 建校</span>
          <span class="hero-geo-strip__dot" aria-hidden="true">·</span>
          <span>广东韶关</span>
          <span class="hero-geo-strip__dot" aria-hidden="true">·</span>
          <span>丹霞山 世界自然遗产</span>
        </p>
      </section>

      <!-- 3. 全站系统公告（所有角色可见） -->
      <section v-if="home.announcements.length" class="announcements" aria-label="全站系统公告">
        <div class="announcements__head">
          <h2 class="announcements__title">全站公告</h2>
        </div>
        <ul class="announcements__list">
          <li v-for="item in home.announcements" :key="item.id">
            <button type="button" class="announce-row" @click="openAnnouncement(item)">
              <span class="announce-row__main">
                <strong class="announce-row__title">{{ item.title }}</strong>
                <span class="announce-row__excerpt">{{ item.content }}</span>
              </span>
              <span class="announce-row__right">
                <time :datetime="item.createTime">{{ formatDate(item.createTime) }}</time>
                <Icon name="arrow" aria-hidden="true" />
              </span>
            </button>
          </li>
        </ul>
      </section>

      <!-- 4. 主内容 + 侧边栏双栏（桌面双栏、平板侧边栏两列、手机单列） -->
      <div class="home-layout">
        <div class="home-main">
          <!-- 4.1 置顶焦点文章 -->
          <section v-if="showPinnedSpotlight && home.pinnedArticle" class="home-block" aria-label="置顶焦点文章">
            <RouterLink :to="`/articles/${home.pinnedArticle.id}`" class="pinned-card">
              <span v-if="pinnedCover" class="pinned-card__cover">
                <img :src="pinnedCover" alt="" decoding="async" />
              </span>
              <span class="pinned-card__body">
                <span class="pinned-card__kicker">
                  <span class="mark">置顶焦点</span>
                  <span v-if="home.pinnedArticle.type === 'wechat'" class="mark">公众号</span>
                  <span v-if="home.pinnedArticle.categoryName">{{ home.pinnedArticle.categoryName }}</span>
                </span>
                <h2 class="pinned-card__title">{{ home.pinnedArticle.title }}</h2>
                <span v-if="home.pinnedArticle.summary" class="pinned-card__summary">
                  {{ home.pinnedArticle.summary }}
                </span>
                <span class="pinned-card__meta">
                  <span v-if="home.pinnedArticle.authorName">{{ home.pinnedArticle.authorName }}</span>
                  <time v-if="home.pinnedArticle.publishedAt" :datetime="home.pinnedArticle.publishedAt">
                    {{ formatDate(home.pinnedArticle.publishedAt) }}
                  </time>
                  <span>阅读 {{ formatCount(home.pinnedArticle.viewCount) }}</span>
                  <span>赞 {{ formatCount(home.pinnedArticle.likeCount) }}</span>
                  <span>评 {{ formatCount(home.pinnedArticle.commentCount) }}</span>
                </span>
              </span>
            </RouterLink>
          </section>

          <!-- 4.2 文章卡片流（按栏目切换 + 滚动加载更多） -->
          <section class="home-block reveal-item" aria-label="最新文章">
            <SectionHeading title="最新文章">
              <RouterLink to="/articles" class="section-more">
                全部文章 <Icon name="arrow" aria-hidden="true" />
              </RouterLink>
            </SectionHeading>

            <Tabs
              v-if="categoryTabs.length > 1"
              :active="activeCategory"
              shrink
              background="transparent"
              :line-width="20"
              class="category-tabs"
              @change="selectCategory"
            >
              <Tab v-for="t in categoryTabs" :key="t.name" :name="t.name" :title="t.title" />
            </Tabs>

            <ContentList
              v-model:loading="articleLoading"
              v-model:error="articleError"
              :empty="visibleArticles.length === 0 && !showPinnedSpotlight"
              :finished="articleFinished"
              @load="loadMoreArticles"
            >
              <div v-if="visibleArticles.length" class="article-grid">
                <ArticleCard v-for="a in visibleArticles" :key="a.id" :article="a" :level="3" />
              </div>
              <template #empty>
                <div class="solid-empty">
                  <EmptyState
                    :description="activeCategory === 'all' ? '暂无已发布文章' : '该栏目暂无已发布文章'"
                  >
                    <Button v-if="activeCategory !== 'all'" type="primary" @click="selectCategory('all')">
                      查看全部栏目
                    </Button>
                    <Button v-else type="primary" to="/events">去看看活动</Button>
                  </EmptyState>
                </div>
              </template>
            </ContentList>
          </section>

          <!-- 4.3 近期活动（方向 A 毛玻璃活动卡 + 实色日期块） -->
          <section class="home-block reveal-item" aria-label="近期活动">
            <SectionHeading title="近期活动">
              <RouterLink to="/events" class="section-more">
                全部活动 <Icon name="arrow" aria-hidden="true" />
              </RouterLink>
            </SectionHeading>

            <div v-if="home.upcomingEvents.length" class="event-grid">
              <BaseCard
                v-for="ev in home.upcomingEvents"
                :key="ev.id"
                action
                event
                :featured="ev.showInBanner && ev.phase === 'open'"
                @click="router.push(`/event/${ev.id}`)"
              >
                <template #date>
                  <span>{{ Number(ev.startTime.slice(5, 7)) }} 月</span>
                  <strong class="event-day">{{ ev.startTime.slice(8, 10) }}</strong>
                </template>
                <span class="event-meta">
                  <strong :class="{ 'event-open': ev.phase === 'open' }">{{ ev.phaseText }}</strong>
                  <span v-if="ev.categoryName">{{ ev.categoryName }}</span>
                </span>
                <strong class="event-title">{{ ev.title }}</strong>
                <span class="event-info">
                  <Icon name="clock-o" aria-hidden="true" />
                  {{ ev.startTime.slice(0, 16).replace('T', ' ') }}
                </span>
                <span v-if="ev.location" class="event-info">
                  <Icon name="location-o" aria-hidden="true" />
                  {{ ev.location }}
                </span>
                <span v-if="ev.phase === 'open'" class="event-remaining">
                  {{ remainingSeats(ev.capacity, ev.registeredCount) }}
                </span>
              </BaseCard>
            </div>
            <div v-else class="solid-empty">
              <EmptyState description="近期暂无待开展活动">
                <Button type="primary" to="/events?filter=past">查看往期回顾</Button>
              </EmptyState>
            </div>
          </section>

          <!-- 4.4 照片精选（前 4 张，50% 毛玻璃图注，点击打开灯箱） -->
          <section class="home-block reveal-item" aria-label="照片精选">
            <SectionHeading title="照片精选">
              <RouterLink to="/photos" class="section-more">
                进入照片墙 <Icon name="arrow" aria-hidden="true" />
              </RouterLink>
            </SectionHeading>

            <div v-if="home.featuredPhotos.length" class="photo-grid">
              <button
                v-for="(photo, idx) in home.featuredPhotos"
                :key="photo.id"
                type="button"
                class="photo-tile"
                :aria-label="`查看大图：${photo.title}`"
                @click="openPhoto(idx)"
              >
                <img
                  :src="photo.thumbUrl || photo.url"
                  :alt="photo.title"
                  loading="lazy"
                  decoding="async"
                  class="photo-tile__img"
                />
                <span class="glass-caption photo-tile__caption">
                  <span class="photo-tile__title">{{ photo.title }}</span>
                </span>
              </button>
            </div>
            <div v-else class="solid-empty">
              <EmptyState description="暂无精选照片">
                <Button to="/photos">去照片墙看看</Button>
              </EmptyState>
            </div>
          </section>
        </div>

        <!-- 侧边栏：实时统计（受后台开关控制） + 热门文章 + 最新公开留言 -->
        <aside class="home-aside" aria-label="侧边栏">
          <!-- 统计卡片：后台关闭 showStats 时完全不渲染 -->
          <section v-if="home.profile.showStats && home.stats" class="aside-card" aria-label="校友会实时统计">
            <h2 class="aside-card__title">校友会实时统计</h2>
            <dl class="stats-grid">
              <div class="stat-cell">
                <dd class="stat-num">{{ formatCount(home.stats.approvedMembers) }}</dd>
                <dt class="stat-label">认证校友</dt>
              </div>
              <div class="stat-cell">
                <dd class="stat-num">{{ formatCount(home.stats.publishedPhotos) }}</dd>
                <dt class="stat-label">活动照片</dt>
              </div>
              <div class="stat-cell">
                <dd class="stat-num">{{ formatCount(home.stats.publishedArticles) }}</dd>
                <dt class="stat-label">上架文章</dt>
              </div>
              <div class="stat-cell">
                <dd class="stat-num">{{ formatCount(home.stats.approvedGuestbookPosts) }}</dd>
                <dt class="stat-label">公开留言</dt>
              </div>
            </dl>
          </section>

          <!-- 热门文章 -->
          <section class="aside-card reveal-item" aria-label="热门文章">
            <h2 class="aside-card__title">热门文章</h2>
            <ol v-if="home.hotArticles.length" class="hot-list">
              <li v-for="(item, idx) in home.hotArticles" :key="item.article.id">
                <RouterLink :to="`/articles/${item.article.id}`" class="hot-item">
                  <span class="hot-rank" aria-hidden="true">{{ String(idx + 1).padStart(2, '0') }}</span>
                  <span class="hot-body">
                    <span class="hot-title">
                      <span v-if="item.article.type === 'wechat'" class="mark">公众号 · </span>{{ item.article.title }}
                    </span>
                    <span class="hot-meta">
                      阅读 {{ formatCount(item.article.viewCount) }} · 赞 {{ formatCount(item.article.likeCount) }}
                      · 藏 {{ formatCount(item.article.favoriteCount) }} · 评 {{ formatCount(item.article.commentCount) }}
                    </span>
                  </span>
                </RouterLink>
              </li>
            </ol>
            <p v-else class="aside-empty">暂无已发布的热门文章</p>
          </section>

          <!-- 最新公开留言摘录 -->
          <section class="aside-card" aria-label="最新公开留言">
            <div class="aside-card__head">
              <h2 class="aside-card__title">最新留言</h2>
              <RouterLink to="/guestbook" class="aside-more">
                留言板 <Icon name="arrow" aria-hidden="true" />
              </RouterLink>
            </div>
            <ul v-if="home.latestGuestbook.length" class="gb-list">
              <li v-for="post in home.latestGuestbook" :key="post.id">
                <RouterLink to="/guestbook" class="gb-item">
                  <span class="gb-head">
                    <strong class="gb-author">{{ post.authorName }}</strong>
                    <span v-if="post.staff" class="mark">管理员</span>
                    <span v-if="post.categoryName" class="gb-cat">{{ post.categoryName }}</span>
                  </span>
                  <span class="gb-content">{{ post.content }}</span>
                  <span class="gb-foot">
                    <time :datetime="post.createTime">{{ formatShortTime(post.createTime) }}</time>
                    <span>{{ post.commentCount }} 条回复</span>
                  </span>
                </RouterLink>
              </li>
            </ul>
            <div v-else class="aside-empty-box">
              <p class="aside-empty">还没有公开留言</p>
              <RouterLink to="/guestbook" class="aside-more">去留言板看看</RouterLink>
            </div>
          </section>
        </aside>
      </div>

      <!-- 照片精选大图灯箱 -->
      <PhotoLightbox
        :open="lightboxOpen"
        :photos="home.featuredPhotos"
        :index="lightboxIndex"
        @update:index="lightboxIndex = $event"
        @close="lightboxOpen = false"
      />

      <!-- 全站公告全文查看面板 -->
      <BottomSheet v-model:show="announcementSheetOpen" :title="activeAnnouncement?.title || '全站公告'">
        <div v-if="activeAnnouncement" class="announce-detail">
          <p class="announce-detail__time">发布于 {{ formatShortTime(activeAnnouncement.createTime) }}</p>
          <p class="announce-detail__content">{{ activeAnnouncement.content }}</p>
        </div>
      </BottomSheet>
    </template>
  </div>
</template>

<style scoped>
.home-page {
  padding-block: var(--space-4) var(--space-8);
}

.home-skeleton {
  padding-block: var(--space-4);
}

/* ---- 首屏品牌区（桌面双栏严格对齐下方主栏 + 336px 侧栏） ---- */
.hero-section {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  padding-block: var(--space-4) var(--space-6);
}

.hero-primary {
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.glass-hero {
  padding: 28px 24px;
}

.hero-showcase {
  display: none;
  min-width: 0;
}

.hero-mosaic {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  grid-template-rows: minmax(196px, 1.35fr) minmax(112px, 1fr);
  gap: 10px;
  height: 100%;
}

.hero-mosaic--single {
  grid-template-columns: minmax(0, 1fr);
  grid-template-rows: minmax(280px, 1fr);
}

.hero-mosaic--pair {
  grid-template-columns: minmax(0, 1fr);
  grid-template-rows: minmax(170px, 1.25fr) minmax(126px, 1fr);
}

.hero-mosaic__tile {
  position: relative;
  display: block;
  width: 100%;
  height: 100%;
  padding: 0;
  border: 1px solid rgba(255, 255, 255, 0.72);
  border-radius: var(--r-lg);
  background: var(--line);
  box-shadow: var(--sh1);
  overflow: hidden;
  cursor: pointer;
  text-align: left;
  transition: transform 320ms var(--ease-out), box-shadow 320ms var(--ease-out);
}

.hero-mosaic__tile--lead {
  grid-column: 1 / -1;
}

.hero-mosaic__img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 480ms var(--ease-out);
}

.hero-mosaic__caption {
  position: absolute;
  left: 8px;
  right: 8px;
  bottom: 8px;
  display: block;
  padding: 5px 10px;
}

.hero-mosaic__title {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--ink);
}

.hero-badge {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 18px;
  height: 100%;
  padding: 24px 22px;
  overflow: hidden;
}

.hero-badge__rings {
  position: absolute;
  top: -10px;
  right: -10px;
  width: 180px;
  height: 180px;
  color: var(--accent);
  pointer-events: none;
}

.hero-badge__head {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
}

.hero-badge__seal {
  display: inline-grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: var(--accent-soft);
}

.hero-badge__kicker {
  font-size: var(--fs-sm);
  font-weight: 600;
  letter-spacing: 0.08em;
  color: var(--ochre);
}

.hero-geo {
  position: relative;
  display: grid;
  grid-template-columns: auto auto minmax(0, 1fr);
  gap: 14px;
  margin: 0;
  padding: 16px 0;
  list-style: none;
  border-top: 1px solid var(--line);
  border-bottom: 1px solid var(--line);
}

.hero-geo li {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.hero-geo strong {
  font: 700 16px/1.3 var(--serif);
  color: var(--ink);
  white-space: nowrap;
}

.hero-geo span {
  font-size: var(--fs-xs);
  line-height: 1.4;
  color: var(--muted);
  white-space: nowrap;
}

.hero-badge__event {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 14px 16px;
  border-radius: var(--r-md);
  background: var(--paper);
  border: 1px solid var(--line);
}

.hero-badge__event-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: var(--fs-xs);
  color: var(--muted);
}

.hero-badge__event-date {
  font-weight: 600;
  color: var(--ochre);
}

.hero-badge__event-open {
  color: var(--accent);
  font-weight: 600;
}

.hero-badge__event-title {
  margin: 0;
  font: 700 15px/1.45 var(--serif);
  color: var(--ink);
  display: -webkit-box;
  overflow: hidden;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.hero-badge__link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  align-self: flex-start;
  min-height: 32px;
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--accent);
  text-decoration: none;
}

.hero-badge__links {
  position: relative;
  display: grid;
  gap: 6px;
}

.hero-quick {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 44px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--paper);
  color: var(--ink);
  font-size: var(--fs-sm);
  font-weight: 600;
  text-decoration: none;
  transition: border-color 0.2s, color 0.2s, transform 0.25s var(--ease-out);
}

.hero-geo-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 4px 8px;
  margin: 0;
  padding: 10px 14px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--paper);
  color: var(--ink2);
  font-size: var(--fs-xs);
  font-weight: 500;
}

.hero-geo-strip__dot {
  color: var(--ochre);
}

.reveal-ready {
  opacity: 0;
  transform: translateY(14px);
  transition: opacity 560ms var(--ease-out), transform 560ms var(--ease-out);
}

.reveal-ready.is-visible {
  opacity: 1;
  transform: none;
}

.hero-title {
  margin: 0;
  font: 700 clamp(36px, 6vw, 64px)/1.18 var(--serif);
  color: var(--ink);
}

.hero-title em {
  font-style: normal;
  color: var(--accent);
  white-space: nowrap;
}

.hero-lead {
  max-width: 30em;
  text-wrap: pretty;
  margin: 20px 0 24px;
  font-size: var(--fs-md);
  color: var(--ink2);
}

.hero-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

/* ---- 全站系统公告 ---- */
.announcements {
  margin-bottom: var(--space-6);
  padding: 16px 18px 8px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.announcements__title {
  margin: 0 0 6px;
  font: 700 var(--fs-sm)/1.4 var(--sans);
  letter-spacing: 0.04em;
  color: var(--ochre);
}

.announcements__list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.announcements__list li + li {
  border-top: 1px solid var(--line);
}

.announce-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  min-height: 48px;
  padding: 10px 0;
  border: none;
  background: none;
  color: var(--ink);
  text-align: left;
  cursor: pointer;
}

.announce-row__main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  flex: 1;
  min-width: 0;
}

.announce-row__title {
  font-size: var(--fs-base);
  font-weight: 600;
  line-height: 1.45;
  color: var(--ink);
}

.announce-row__excerpt {
  font-size: var(--fs-xs);
  color: var(--muted);
  display: -webkit-box;
  overflow: hidden;
  -webkit-line-clamp: 1;
  -webkit-box-orient: vertical;
}

.announce-row__right {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex: none;
  font-size: var(--fs-xs);
  color: var(--muted);
}

.announce-detail__time {
  margin: 0 0 10px;
  font-size: var(--fs-xs);
  color: var(--muted);
}

.announce-detail__content {
  margin: 0;
  font-size: var(--fs-base);
  line-height: 1.7;
  color: var(--ink);
  white-space: pre-line;
}

/* ---- 双栏主体 ---- */
.home-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--space-7);
}

.home-main {
  display: flex;
  flex-direction: column;
  gap: var(--section-gap);
  min-width: 0;
}

.home-block {
  min-width: 0;
}

.section-more,
.aside-more {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-height: 44px;
  padding-inline: 4px;
  color: var(--accent);
  font-size: var(--fs-sm);
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
}

/* ---- 置顶焦点文章 ---- */
.pinned-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
  color: var(--ink);
  text-decoration: none;
  transition: transform 350ms var(--ease-out), box-shadow 350ms var(--ease-out);
}

.pinned-card__cover {
  aspect-ratio: 16 / 9;
  background: var(--bg);
}

.pinned-card__cover img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.pinned-card__body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 18px 18px 20px;
}

.pinned-card__kicker,
.pinned-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  font-size: var(--fs-xs);
  line-height: 1.5;
}

.pinned-card__kicker {
  color: var(--ochre);
  font-weight: 600;
}

.mark {
  color: var(--accent);
  font-weight: 700;
}

.pinned-card__title {
  margin: 0;
  font: 700 clamp(20px, 2.5vw, 26px)/1.35 var(--serif);
  color: var(--ink);
}

.pinned-card__summary {
  color: var(--ink2);
  font-size: var(--fs-sm);
  line-height: 1.65;
  display: -webkit-box;
  overflow: hidden;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.pinned-card__meta {
  margin-top: auto;
  padding-top: 4px;
  color: var(--muted);
}

/* ---- 栏目切换与文章流 ---- */
.category-tabs {
  margin: -10px -8px 14px;
  --van-tabs-line-height: 44px;
  --van-tab-font-size: var(--fs-base);
  --van-tab-text-color: var(--ink2);
  --van-tab-active-text-color: var(--accent);
  --van-tabs-bottom-bar-color: var(--accent);
}

.category-tabs :deep(.van-tab--active) {
  font-weight: 700;
}

.article-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
}

/* ---- 近期活动 ---- */
.event-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
}

.event-grid :deep(.card) {
  align-items: flex-start;
  padding: 18px 16px;
}

.event-grid :deep(.date) {
  min-width: 64px;
  font-size: var(--fs-sm);
}

.event-day {
  display: block;
  font: 700 28px/1.1 var(--serif);
}

.event-meta,
.event-info {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--muted);
  font-size: var(--fs-sm);
}

.event-meta {
  gap: 12px;
  flex-wrap: wrap;
}

.event-open {
  color: var(--accent);
}

.event-title {
  display: block;
  margin-block: 4px 8px;
  font: 700 var(--fs-lg)/1.4 var(--serif);
  color: var(--ink);
}

.event-remaining {
  display: block;
  margin-top: 6px;
  color: var(--ochre);
  font-size: var(--fs-sm);
  font-weight: 600;
}

/* ---- 照片精选（50% 毛玻璃图注） ---- */
.photo-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.photo-tile {
  position: relative;
  display: block;
  width: 100%;
  aspect-ratio: 4 / 3;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--line);
  overflow: hidden;
  cursor: pointer;
  text-align: left;
  transition: transform 280ms var(--ease-out), box-shadow 280ms var(--ease-out);
}

.photo-tile__img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.photo-tile__caption {
  position: absolute;
  left: 8px;
  right: 8px;
  bottom: 8px;
  display: block;
  padding: 6px 10px;
}

.photo-tile__title {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--ink);
}

.solid-empty {
  padding: 12px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
}

/* ---- 侧边栏（实色卡片） ---- */
.home-aside {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 20px;
  min-width: 0;
}

.aside-card {
  padding: 20px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.aside-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.aside-card__title {
  margin: 0;
  font: 700 18px/1.35 var(--serif);
  color: var(--ink);
}

.hot-list {
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin: 14px 0 0;
}

.stat-cell {
  padding: 12px;
  background: var(--bg);
  border-radius: var(--r-md);
  text-align: center;
}

.stat-num {
  margin: 0;
  font: 700 24px/1.2 var(--serif);
  color: var(--accent);
  font-variant-numeric: tabular-nums;
}

.stat-label {
  margin-top: 4px;
  font-size: var(--fs-xs);
  color: var(--ink2);
}

/* ---- 热门文章 ---- */

.hot-list li + li {
  border-top: 1px solid var(--line);
}

.hot-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  min-height: 44px;
  padding: 10px 0;
  color: var(--ink);
  text-decoration: none;
}

.hot-rank {
  flex: none;
  width: 24px;
  font: 700 16px/1.4 var(--serif);
  color: var(--accent);
  font-variant-numeric: tabular-nums;
}

.hot-body {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.hot-title {
  font-size: var(--fs-sm);
  font-weight: 600;
  line-height: 1.45;
  color: var(--ink);
  display: -webkit-box;
  overflow: hidden;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.hot-meta {
  font-size: var(--fs-xs);
  color: var(--muted);
  line-height: 1.45;
}

/* ---- 最新公开留言 ---- */
.gb-list {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
}

.gb-list li + li {
  border-top: 1px solid var(--line);
}

.gb-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-height: 44px;
  padding: 10px 0;
  color: var(--ink);
  text-decoration: none;
}

.gb-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  font-size: var(--fs-xs);
}

.gb-author {
  color: var(--ink);
  font-weight: 600;
}

.gb-cat {
  color: var(--ochre);
  font-weight: 600;
}

.gb-content {
  font-size: var(--fs-sm);
  line-height: 1.55;
  color: var(--ink2);
  display: -webkit-box;
  overflow: hidden;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.gb-foot {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  font-size: var(--fs-xs);
  color: var(--muted);
}

.aside-empty {
  margin: 12px 0 0;
  font-size: var(--fs-sm);
  color: var(--muted);
}

.aside-empty-box {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

@media (hover: hover) {
  .announce-row:hover .announce-row__title,
  .hot-item:hover .hot-title,
  .gb-item:hover .gb-content,
  .section-more:hover,
  .aside-more:hover {
    color: var(--accent-d);
  }

  .pinned-card:not(:active):hover {
    box-shadow: var(--sh2);
  }

  .pinned-card:hover .pinned-card__title {
    color: var(--accent-d);
  }

  .photo-tile:hover,
  .hero-mosaic__tile:hover {
    box-shadow: var(--sh2);
  }

  .hero-badge__link:hover {
    color: var(--accent-d);
  }

  .hero-quick:hover {
    border-color: var(--accent);
    color: var(--accent);
  }
}

@media (hover: hover) and (prefers-reduced-motion: no-preference) {
  .pinned-card:not(:active):hover,
  .photo-tile:hover,
  .hero-mosaic__tile:hover {
    transform: translateY(-4px);
  }

  .hero-mosaic__tile:hover .hero-mosaic__img {
    transform: scale(1.04);
  }

  .hero-quick:hover {
    transform: translateY(-1px);
  }
}

/* ---- 小屏微调（<= 420px：SPEC 5 首页照片预览单列） ---- */
@media (max-width: 420px) {
  .photo-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 380px) {
  .glass-hero {
    padding: 24px 16px;
  }
}

@media (max-width: 360px) {
  .hero-actions .van-button {
    padding-inline: 12px;
  }
}

/* ---- 平板端（681px–1023px：文章两列、侧边栏卡片两列并排） ---- */
@media (min-width: 681px) {
  .glass-hero {
    padding: 40px 44px 36px;
  }

  .hero-actions .van-button {
    padding-inline: 22px;
  }

  .pinned-card {
    flex-direction: row;
  }

  .pinned-card__cover {
    flex: 0 0 42%;
    aspect-ratio: auto;
  }

  .pinned-card__body {
    flex: 1;
    padding: 22px 24px;
  }

  .article-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 18px;
  }

  .home-aside {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    align-items: start;
  }
}

/* ---- 桌面端（>= 1024px：左主内容 + 右侧边栏双栏） ---- */
@media (min-width: 1024px) {
  .home-page {
    padding-top: var(--space-6);
  }

  .hero-section {
    grid-template-columns: minmax(0, 1fr) 336px;
    gap: 32px;
    align-items: stretch;
    padding-block: var(--space-6) var(--space-7);
  }

  .hero-showcase {
    display: block;
  }

  .hero-geo-strip {
    display: none;
  }

  .home-layout {
    grid-template-columns: minmax(0, 1fr) 336px;
    gap: 32px;
    align-items: start;
  }

  .home-aside {
    grid-template-columns: minmax(0, 1fr);
  }

  .event-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 18px;
  }
}
</style>
