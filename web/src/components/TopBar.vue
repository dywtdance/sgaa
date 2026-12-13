<script setup lang="ts">
// 二级页面顶栏（sgaa/design/mobile/README.md 2.2）：左侧返回；分享链接直达（没有站内上一页）时改为“首页”。
import { computed } from 'vue'
import { useRouter } from 'vue-router'

defineProps<{ title: string }>()

const router = useRouter()
// vue-router 在 history.state.back 记录站内上一页；首次进入时为 null
const canGoBack = computed(() => (window.history.state as { back?: string | null } | null)?.back != null)

function onLeft() {
  if (canGoBack.value) router.back()
  else void router.push('/')
}
</script>

<template>
  <header class="top-bar">
    <button type="button" class="top-bar__left" :aria-label="canGoBack ? '返回' : '回到首页'" @click="onLeft">
      <span v-if="canGoBack" class="top-bar__back" aria-hidden="true" />
      <span v-else>首页</span>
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
  grid-template-columns: 64px minmax(0, 1fr) 64px;
  align-items: center;
  height: 52px;
  padding: 0 var(--space-2);
  background: rgba(255, 255, 255, 0.94);
  border-bottom: 1px solid var(--border-hairline);
}

.top-bar__left {
  display: inline-flex;
  align-items: center;
  min-width: 44px;
  min-height: 44px;
  padding: 0 var(--space-2);
  border: none;
  background: none;
  color: var(--text-primary);
  font: inherit;
  font-size: var(--fs-sm);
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
}
</style>
