<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <section class="placeholder">
    <h1>{{ route.meta.title ?? '页面' }}</h1>
    <p>待开发，版面以 <code>sgaa/design/mobile/README.md</code> 与设计稿 v2 为准。</p>
  </section>
</template>

<style scoped>
.placeholder {
  padding: var(--space-6) var(--space-4);
  color: var(--text-secondary);
  font-size: var(--fs-base);
}
.placeholder h1 {
  margin: 0 0 var(--space-2);
  font-size: var(--fs-lg);
  color: var(--text-strong);
}
</style>
