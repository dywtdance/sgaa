<script setup lang="ts">
import { useRouter } from 'vue-router'
import EmptyState from '@/components/EmptyState.vue'

const router = useRouter()
</script>

<template>
  <section class="status-page panel" aria-labelledby="status-title">
    <h1 id="status-title" class="status-page__title">页面不存在</h1>
    <EmptyState image="search" description="链接可能已失效，或页面已被移除。">
      <el-button type="primary" @click="router.push('/')">回到工作台</el-button>
    </EmptyState>
  </section>
</template>

<style scoped>
.status-page {
  max-width: 560px;
  margin: 48px auto 0;
  padding: 32px 24px 8px;
  text-align: center;
}

.status-page__title {
  margin: 0;
  color: var(--ink);
  font-family: var(--serif);
  font-size: var(--fs-xl);
  font-weight: 700;
}
</style>
