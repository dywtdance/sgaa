<script setup lang="ts">
import { Icon } from 'vant'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { photosApi, type PhotoCategory, type PublicPhoto } from '@/api/photos'
import ContentList from '@/components/ContentList.vue'
import EmptyState from '@/components/EmptyState.vue'
import PhotoLightbox from '@/components/PhotoLightbox.vue'

type LayoutMode = 'masonry' | 'grid'

const PAGE_SIZE = 12

const categories = ref<PhotoCategory[]>([])
const activeCategoryId = ref<number | null>(null)
const layout = ref<LayoutMode>('masonry')

const photos = ref<PublicPhoto[]>([])
const page = ref(1)
const loading = ref(false)
const finished = ref(false)
const error = ref(false)

const lightboxOpen = ref(false)
const lightboxIndex = ref(0)

const isDesktop = ref(false)
let mediaQuery: MediaQueryList | null = null
let requestToken = 0

function syncDesktop() {
  isDesktop.value = mediaQuery ? mediaQuery.matches : window.innerWidth >= 1024
}

/** 瀑布流按行优先分配到各列，保持后台排序从左到右、自上而下，追加分页时既有照片不跳位。 */
const masonryColumns = computed(() => {
  const count = isDesktop.value ? 3 : 2
  const cols: Array<Array<{ photo: PublicPhoto; index: number }>> = Array.from({ length: count }, () => [])
  photos.value.forEach((photo, index) => {
    cols[index % count]?.push({ photo, index })
  })
  return cols
})

function cardAspectRatio(photo: PublicPhoto): string {
  if (layout.value === 'grid') return '4 / 3'
  if (photo.width > 0 && photo.height > 0) {
    // 限制极端长宽比，避免单张超长图撑破双列视觉节奏
    const ratio = Math.min(1.85, Math.max(0.62, photo.width / photo.height))
    return `${ratio.toFixed(3)}`
  }
  if (photo.aspect === 'tall') return '3 / 4'
  if (photo.aspect === 'wide') return '4 / 3'
  return '1 / 1'
}

async function loadCategories() {
  try {
    categories.value = await photosApi.categories()
  } catch {
    categories.value = []
  }
}

async function loadMore() {
  if (finished.value) {
    loading.value = false
    return
  }
  const token = ++requestToken
  loading.value = true
  error.value = false
  try {
    const res = await photosApi.page({
      categoryId: activeCategoryId.value,
      page: page.value,
      size: PAGE_SIZE,
    })
    if (token !== requestToken) return
    if (page.value === 1) {
      photos.value = res.records
    } else {
      photos.value = [...photos.value, ...res.records]
    }
    page.value += 1
    if (photos.value.length >= res.total || res.records.length < PAGE_SIZE) {
      finished.value = true
    }
  } catch {
    if (token !== requestToken) return
    error.value = true
  } finally {
    if (token === requestToken) {
      loading.value = false
    }
  }
}

function selectCategory(id: number | null) {
  if (activeCategoryId.value === id) return
  activeCategoryId.value = id
  lightboxOpen.value = false
  photos.value = []
  page.value = 1
  finished.value = false
  error.value = false
  void loadMore()
}

function toggleLayout() {
  layout.value = layout.value === 'masonry' ? 'grid' : 'masonry'
}

function openLightbox(index: number) {
  lightboxIndex.value = index
  lightboxOpen.value = true
}

onMounted(() => {
  mediaQuery = window.matchMedia('(min-width: 1024px)')
  syncDesktop()
  mediaQuery.addEventListener('change', syncDesktop)
  void loadCategories()
})

onBeforeUnmount(() => {
  mediaQuery?.removeEventListener('change', syncDesktop)
})
</script>

<template>
  <section class="container photos-page">
    <header class="photos-head">
      <div>
        <h1 class="photos-title">照片墙</h1>
        <p class="photos-lead">校园风光、返校聚会与校友活动影像集，点击任意照片可全屏滑动浏览。</p>
      </div>
      <button
        type="button"
        class="layout-toggle"
        :aria-label="layout === 'masonry' ? '切换为网格排布' : '切换为瀑布流排布'"
        :aria-pressed="layout === 'grid'"
        @click="toggleLayout"
      >
        <Icon :name="layout === 'masonry' ? 'apps-o' : 'bars'" aria-hidden="true" />
        <span>{{ layout === 'masonry' ? '网格' : '瀑布流' }}</span>
      </button>
    </header>

    <nav class="filter-bar" aria-label="照片分类筛选">
      <div class="filter-track" role="tablist">
        <button
          type="button"
          role="tab"
          class="filter-pill"
          :class="{ 'filter-pill--active': activeCategoryId === null }"
          :aria-selected="activeCategoryId === null"
          @click="selectCategory(null)"
        >
          全部
        </button>
        <button
          v-for="cat in categories"
          :key="cat.id"
          type="button"
          role="tab"
          class="filter-pill"
          :class="{ 'filter-pill--active': activeCategoryId === cat.id }"
          :aria-selected="activeCategoryId === cat.id"
          @click="selectCategory(cat.id)"
        >
          {{ cat.name }}
        </button>
      </div>
    </nav>

    <ContentList
      v-model:loading="loading"
      v-model:error="error"
      :empty="photos.length === 0"
      :finished="finished"
      @load="loadMore"
    >
      <template #empty>
        <EmptyState description="当前分类暂无照片" />
      </template>

      <div v-if="layout === 'masonry'" class="photo-masonry" :class="{ 'photo-masonry--desktop': isDesktop }">
        <div v-for="(col, colIdx) in masonryColumns" :key="colIdx" class="photo-masonry__col">
          <button
            v-for="entry in col"
            :key="entry.photo.id"
            type="button"
            class="photo-card"
            :style="{ aspectRatio: cardAspectRatio(entry.photo) }"
            :aria-label="`查看大图：${entry.photo.title}`"
            @click="openLightbox(entry.index)"
          >
            <img
              class="photo-card__img"
              :src="entry.photo.thumbUrl"
              :alt="entry.photo.title"
              :width="entry.photo.width || undefined"
              :height="entry.photo.height || undefined"
              loading="lazy"
              decoding="async"
            />
            <span class="glass-caption photo-card__caption">
              <span class="photo-card__title">{{ entry.photo.title }}</span>
            </span>
          </button>
        </div>
      </div>

      <div v-else class="photo-grid">
        <button
          v-for="(photo, idx) in photos"
          :key="photo.id"
          type="button"
          class="photo-card photo-card--grid"
          :aria-label="`查看大图：${photo.title}`"
          @click="openLightbox(idx)"
        >
          <img
            class="photo-card__img"
            :src="photo.thumbUrl"
            :alt="photo.title"
            :width="photo.width || undefined"
            :height="photo.height || undefined"
            loading="lazy"
            decoding="async"
          />
          <span class="glass-caption photo-card__caption">
            <span class="photo-card__title">{{ photo.title }}</span>
          </span>
        </button>
      </div>
    </ContentList>

    <PhotoLightbox
      :open="lightboxOpen"
      :photos="photos"
      :index="lightboxIndex"
      @update:index="lightboxIndex = $event"
      @close="lightboxOpen = false"
    />
  </section>
</template>

<style scoped>
.photos-page {
  padding-block: var(--space-4) var(--space-7);
}

.photos-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  margin-bottom: var(--space-3);
}

.photos-title {
  margin: 0;
  font: 700 clamp(22px, 3vw, 30px)/1.25 var(--serif);
  color: var(--ink);
}

.photos-lead {
  margin: 6px 0 0;
  font-size: var(--fs-sm);
  color: var(--muted);
  line-height: 1.5;
}

.layout-toggle {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-width: 44px;
  min-height: 44px;
  padding: 0 12px;
  border: 1px solid var(--line2);
  border-radius: var(--radius-md);
  background: var(--paper);
  color: var(--ink);
  font-size: var(--fs-sm);
  font-weight: 500;
  cursor: pointer;
  transition: border-color 0.18s var(--ease-out), color 0.18s var(--ease-out);
}

@media (hover: hover) {
  .layout-toggle:hover {
    border-color: var(--accent);
    color: var(--accent);
  }
}

.filter-bar {
  margin-bottom: var(--space-3);
  margin-inline: calc(var(--gutter) * -1);
  padding-inline: var(--gutter);
  overflow-x: auto;
  scrollbar-width: none;
}

.filter-bar::-webkit-scrollbar {
  display: none;
}

.filter-track {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding-block: 6px;
}

.filter-pill {
  position: relative;
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 32px;
  padding: 0 14px;
  border: 1px solid var(--line2);
  border-radius: var(--radius-pill);
  background: var(--paper);
  color: var(--ink2);
  font-size: var(--fs-sm);
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.18s var(--ease-out), border-color 0.18s var(--ease-out), color 0.18s;
}

/* 32px 视觉胶囊扩展至 44px 触控热区（docs/spec/design/mobile/README.md 3.1 / 5.4） */
.filter-pill::after {
  content: '';
  position: absolute;
  inset: -6px 0;
}

.filter-pill--active {
  background: var(--accent);
  border-color: var(--accent);
  color: #fff;
  font-weight: 600;
}

@media (hover: hover) {
  .filter-pill:not(.filter-pill--active):hover {
    border-color: var(--accent);
    color: var(--accent);
  }
}

.photo-masonry {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  align-items: start;
}

.photo-masonry--desktop {
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.photo-masonry__col {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.photo-masonry--desktop .photo-masonry__col {
  gap: 16px;
}

.photo-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.photo-card {
  position: relative;
  display: block;
  width: 100%;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--line);
  overflow: hidden;
  cursor: pointer;
  text-align: left;
  transition: transform 0.24s var(--ease-out), box-shadow 0.24s var(--ease-out);
}

.photo-card--grid {
  aspect-ratio: 4 / 3;
}

.photo-card__img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.32s var(--ease-out);
}

.photo-card__caption {
  position: absolute;
  left: 8px;
  right: 8px;
  bottom: 8px;
  display: block;
  padding: 5px 10px;
  text-align: left;
}

.photo-card__title {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--fs-xs);
  font-weight: 600;
  line-height: 1.4;
  color: var(--ink);
}

@media (hover: hover) and (prefers-reduced-motion: no-preference) {
  .photo-card:hover {
    box-shadow: var(--sh2);
  }

  .photo-card:hover .photo-card__img {
    transform: scale(1.03);
  }
}

@media (min-width: 681px) {
  .photos-page {
    padding-block: var(--space-5) var(--space-8);
  }

  .photo-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 12px;
  }
}

@media (min-width: 1024px) {
  .photos-page {
    padding-block: var(--space-6) var(--space-8);
  }

  .filter-bar {
    margin-inline: 0;
    padding-inline: 0;
    margin-bottom: var(--space-4);
  }

  .photo-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 16px;
  }

  .photo-card__caption {
    left: 10px;
    right: 10px;
    bottom: 10px;
    padding: 6px 12px;
  }
}
</style>
