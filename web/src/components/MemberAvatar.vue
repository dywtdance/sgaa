<script setup lang="ts">
// 会员头像展示组件：有 avatarUrl 且加载成功时显示圆形图片（object-fit: cover），
// 无值或图片加载失败时自动回退暖色首字圆形头像。
import { computed, ref, watch } from 'vue'

const props = withDefaults(
  defineProps<{
    src?: string | null
    name?: string | null
    size?: number
    alt?: string
  }>(),
  {
    src: null,
    name: '',
    size: 56,
    alt: '',
  },
)

const broken = ref(false)

watch(
  () => props.src,
  () => {
    broken.value = false
  },
)

const showImage = computed(() => Boolean(props.src) && !broken.value)

const initial = computed(() => {
  const text = (props.name ?? '').trim()
  if (!text) return '校'
  return Array.from(text)[0] ?? '校'
})

const boxStyle = computed(() => {
  const px = props.size
  // 字号守住 >= 13px 底线（docs/spec/DESIGN.md 3.2）
  const fontSize = Math.max(13, Math.round(px * 0.38))
  return {
    width: `${px}px`,
    height: `${px}px`,
    flexBasis: `${px}px`,
    fontSize: `${fontSize}px`,
  }
})
</script>

<template>
  <span class="member-avatar" :style="boxStyle" :aria-hidden="alt ? undefined : 'true'">
    <img
      v-if="showImage"
      :src="src!"
      :alt="alt"
      class="member-avatar__img"
      decoding="async"
      @error="broken = true"
    />
    <span v-else class="member-avatar__initial">{{ initial }}</span>
  </span>
</template>

<style scoped>
.member-avatar {
  display: inline-grid;
  place-items: center;
  flex: 0 0 auto;
  overflow: hidden;
  border-radius: 50%;
  background: var(--accent-soft);
  color: var(--accent);
  border: 1px solid rgba(179, 54, 31, 0.14);
  font-family: var(--serif);
  font-weight: 700;
  line-height: 1;
  user-select: none;
}

.member-avatar__img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.member-avatar__initial {
  line-height: 1;
}
</style>
