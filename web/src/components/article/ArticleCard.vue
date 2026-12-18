<script setup lang="ts">
// 文章卡片（docs/spec/design/mobile/README.md 5.1）：封面 16:9 在上，标题、摘要各最多两行，整卡可点。
// 列表、相关文章、我的收藏共用；公众号文章多一个「公众号」标记（SPEC 4.3）。标记用文字，不做装饰胶囊（DESIGN 第 1 节）。
import { computed } from 'vue'
import type { ArticleCard } from '@/api/articles'
import { formatCount, formatDate } from '@/utils/format'

const props = withDefaults(defineProps<{ article: ArticleCard; level?: 2 | 3 }>(), { level: 2 })
const cover = computed(() => props.article.coverThumbUrl || props.article.coverUrl)
</script>

<template>
  <RouterLink :to="`/articles/${article.id}`" class="article-card">
    <span v-if="cover" class="cover"><img :src="cover" alt="" loading="lazy" decoding="async" /></span>
    <span class="body">
      <span class="kicker">
        <span v-if="article.pinned" class="mark">置顶</span>
        <span v-if="article.type === 'wechat'" class="mark">公众号</span>
        <span v-if="article.categoryName">{{ article.categoryName }}</span>
      </span>
      <component :is="`h${level}`" class="title">{{ article.title }}</component>
      <span v-if="article.summary" class="summary">{{ article.summary }}</span>
      <span class="meta">
        <time v-if="article.publishedAt" :datetime="article.publishedAt">{{ formatDate(article.publishedAt) }}</time>
        <span>阅读 {{ formatCount(article.viewCount) }}</span>
        <span v-if="article.likeCount">赞 {{ formatCount(article.likeCount) }}</span>
      </span>
    </span>
  </RouterLink>
</template>

<style scoped>
.article-card {
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
  color: var(--ink);
  text-decoration: none;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
  overflow-wrap: anywhere;
  transition: transform 350ms var(--ease-out), box-shadow 350ms var(--ease-out);
}

@media (hover: hover) {
  .article-card:not(:active):hover {
    box-shadow: var(--sh2);
  }

  .article-card:hover .title {
    color: var(--accent-d);
  }
}

@media (hover: hover) and (prefers-reduced-motion: no-preference) {
  .article-card:not(:active):hover {
    transform: translateY(-4px);
  }
}

.cover {
  aspect-ratio: 16 / 9;
  background: var(--bg);
}

.cover img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.body {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 6px;
  padding: 14px 16px 16px;
}

.kicker, .meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  font-size: var(--fs-xs);
  line-height: 1.5;
}

.kicker {
  color: var(--ochre);
  font-weight: 600;
}

.mark {
  color: var(--accent);
}

.title {
  display: -webkit-box;
  margin: 0;
  overflow: hidden;
  font-size: var(--fs-md);
  font-weight: 700;
  line-height: 1.45;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.summary {
  display: -webkit-box;
  overflow: hidden;
  color: var(--ink2);
  font-size: var(--fs-sm);
  line-height: 1.6;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.meta {
  margin-top: auto;
  padding-top: 4px;
  color: var(--muted);
}
</style>
