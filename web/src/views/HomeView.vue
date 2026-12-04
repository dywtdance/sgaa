<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { request } from '@/api/http'

const backend = ref('检查中…')

onMounted(async () => {
  try {
    const data = await request<{ status: string; profile: string }>('/health')
    backend.value = `后端已连接（${data.profile}）`
  } catch {
    backend.value = '后端未连接'
  }
})
</script>

<template>
  <section class="home">
    <h1 class="home__title">SGAA 校友会</h1>
    <p class="home__meta">一期工程骨架 · {{ backend }}</p>
  </section>
</template>

<style scoped>
.home {
  padding: var(--space-6) var(--space-4);
}
.home__title {
  margin: 0 0 var(--space-2);
  font-size: var(--fs-xl);
  color: var(--text-strong);
}
.home__meta {
  margin: 0;
  font-size: var(--fs-sm);
  color: var(--text-muted);
}
</style>
