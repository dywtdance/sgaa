<script setup lang="ts">
// 文章互动：点赞、收藏、评论、分享四项等分（docs/spec/design/mobile/README.md 5.2）。
// bar：固定在底部的工具栏，高 52，加底部安全区；inline：公众号落地页正文里的一排，底部工具栏让给「前往公众号阅读原文」。
import { Icon } from 'vant'
import { formatCount } from '@/utils/format'

withDefaults(defineProps<{
  liked: boolean
  favorited: boolean
  likeCount: number
  favoriteCount: number
  commentCount: number
  busy?: boolean
  variant?: 'bar' | 'inline'
}>(), { variant: 'bar' })

defineEmits<{ like: []; favorite: []; comment: []; share: [] }>()
</script>

<template>
  <div class="article-actions" :class="variant" role="group" aria-label="文章互动">
    <div class="article-actions__inner">
      <button type="button" :aria-pressed="liked" :disabled="busy" :class="{ on: liked }" @click="$emit('like')">
        <Icon :name="liked ? 'good-job' : 'good-job-o'" aria-hidden="true" />
        <span>{{ likeCount ? formatCount(likeCount) : '点赞' }}</span>
        <span class="visually-hidden">{{ liked ? '，已点赞' : '' }}</span>
      </button>
      <button type="button" :aria-pressed="favorited" :disabled="busy" :class="{ on: favorited }"
        @click="$emit('favorite')">
        <Icon :name="favorited ? 'star' : 'star-o'" aria-hidden="true" />
        <span>{{ favorited ? '已收藏' : '收藏' }}</span>
      </button>
      <button type="button" @click="$emit('comment')">
        <Icon name="comment-o" aria-hidden="true" />
        <span>{{ commentCount ? formatCount(commentCount) : '评论' }}</span>
        <span v-if="commentCount" class="visually-hidden">条评论</span>
      </button>
      <button type="button" aria-haspopup="dialog" @click="$emit('share')">
        <Icon name="share-o" aria-hidden="true" />
        <span>分享</span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.bar {
  position: fixed;
  inset: auto 0 0;
  z-index: 20;
  padding-bottom: env(safe-area-inset-bottom);
  background: var(--paper);
  box-shadow: 0 -1px var(--line);
}

.article-actions__inner {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  max-width: 720px;
  margin-inline: auto;
}

.inline .article-actions__inner {
  margin: 20px 0 0;
  border-block: 1px solid var(--line);
}

button {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-width: 0;
  height: 52px;
  padding: 0 4px;
  border: none;
  background: none;
  color: var(--ink2);
  font-size: var(--fs-sm);
  cursor: pointer;
  transition: color .2s;
}

button .van-icon {
  flex: none;
  font-size: 22px;
}

button span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

button.on {
  color: var(--accent);
  font-weight: 600;
}

button:disabled {
  cursor: progress;
}

@media (hover: hover) {
  button:not(:disabled):hover {
    color: var(--accent-d);
  }
}
</style>
