<script setup lang="ts">
import { onUnmounted, ref } from 'vue'
import { Skeleton } from 'vant'

withDefaults(defineProps<{ layout?: 'list' | 'detail' | 'event' }>(), { layout: 'list' })

const motion = matchMedia('(prefers-reduced-motion: reduce)')
const reduced = ref(motion.matches)
function syncMotion() {
  reduced.value = motion.matches
}
motion.addEventListener('change', syncMotion)
onUnmounted(() => motion.removeEventListener('change', syncMotion))
</script>

<template>
  <div role="status">
    <span class="visually-hidden">加载中...</span>
    <Skeleton v-for="i in layout === 'list' ? 3 : 1" :key="i" :animate="!reduced" aria-hidden="true">
      <template #template>
        <div class="shape" :class="layout">
          <div v-if="layout !== 'event'" class="title" />
          <div v-if="layout === 'detail'" class="author" />
          <div class="cover" />
          <div v-for="n in layout === 'list' ? 1 : 4" :key="n" />
        </div>
      </template>
    </Skeleton>
  </div>
</template>

<style scoped>
.van-skeleton {
  padding: 0;
}

.shape {
  width: 100%;
  display: grid;
  gap: 12px;
  padding: 16px;
  margin-bottom: 16px;
  border-radius: var(--r-lg);
  background: var(--paper);
}

.shape > div {
  height: 14px;
  border-radius: 4px;
  background: var(--line);
}

.shape .title {
  width: 64%;
  height: 20px;
}

.shape .author {
  width: 34%;
}

.shape .cover {
  height: 160px;
}

.list .cover {
  order: -1;
}
</style>
