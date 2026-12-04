<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <h1 class="title">{{ route.meta.title ?? '页面' }}</h1>
  <el-empty description="待开发" />
</template>

<style scoped>
.title {
  margin: 0 0 var(--space-4);
  font-size: var(--fs-lg);
  color: var(--text-strong);
}
</style>
