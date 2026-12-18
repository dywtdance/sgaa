<script setup lang="ts">
// 二级页面顶栏（docs/spec/design/mobile/README.md 2.2）：左侧返回；分享链接直达（没有站内上一页）时改为“首页”。
import { Icon } from 'vant'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'

const props = defineProps<{ title: string; coverHeight?: number; maxWidth?: string }>()
const scroll = ref(window.scrollY)
function updateScroll() {
  scroll.value = window.scrollY
}
onMounted(() => {
  if (props.coverHeight) window.addEventListener('scroll', updateScroll, { passive: true })
})
onUnmounted(() => window.removeEventListener('scroll', updateScroll))

const router = useRouter()
// vue-router 在 history.state.back 记录站内上一页；首次进入时为 null
const canGoBack = computed(() => (window.history.state as { back?: string | null } | null)?.back != null)

function onLeft() {
  if (canGoBack.value) router.back()
  else void router.push('/')
}
</script>

<template>
  <header
    class="top-bar"
    :class="{ 'on-cover': coverHeight && scroll < coverHeight, overlay: coverHeight }"
    :style="maxWidth ? { '--top-bar-max': maxWidth } : undefined"
  >
    <button type="button" class="top-bar__left" :aria-label="canGoBack ? '返回' : '回到首页'" @click="onLeft">
      <span v-if="canGoBack" class="top-bar__back" aria-hidden="true" />
      <template v-else><Icon name="home-o" aria-hidden="true" />首页</template>
    </button>
    <h1 class="top-bar__title">{{ title }}</h1>
    <span class="top-bar__right"><slot name="right" /></span>
  </header>
</template>

<style scoped>
.top-bar {
  position: sticky;
  top: 0;
  z-index: 10;
  display: grid;
  grid-template-columns: minmax(64px, auto) minmax(0, 1fr) minmax(64px, auto);
  align-items: center;
  gap: 8px;
  height: calc(52px + var(--safe-top));
  padding: var(--safe-top) max(12px, calc((100% - var(--top-bar-max, 1200px)) / 2)) 0;
  background: var(--paper);
  border-bottom: 1px solid var(--border-hairline);
}

.overlay {
  margin-bottom: calc(-52px - var(--safe-top));
}

.on-cover {
  background: none;
  border: 0;
}

.on-cover::before {
  content: "";
  position: absolute;
  z-index: -1;
  inset: 0 0 -44px;
  pointer-events: none;
  background: linear-gradient(rgba(22,19,19,.78), rgba(22,19,19,.60) calc(52px + var(--safe-top)), transparent);
}

.on-cover .top-bar__title, .on-cover .top-bar__left, .on-cover .top-bar__right {
  color: var(--paper);
}

.top-bar__left {
  justify-self: start;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-width: 44px;
  min-height: 44px;
  padding: 0 var(--space-2) 0 0;
  border: none;
  background: none;
  color: var(--text-primary);
  font: inherit;
  font-size: var(--fs-sm);
  white-space: nowrap;
  cursor: pointer;
}

.top-bar__back {
  width: 10px;
  height: 10px;
  border-left: 2px solid currentColor;
  border-bottom: 2px solid currentColor;
  transform: rotate(45deg);
}

.top-bar__title {
  margin: 0;
  overflow: hidden;
  font-size: var(--fs-base);
  font-weight: 600;
  text-align: center;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-strong);
}

.top-bar__right {
  justify-self: end;
  white-space: nowrap;
}
</style>
