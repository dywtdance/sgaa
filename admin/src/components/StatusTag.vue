<script setup lang="ts">
// 启用 / 停用状态徽章（DESIGN.md 2.2：状态徽章只用于会变化的状态）。
defineProps<{ status: string }>()
</script>

<template>
  <span class="status-tag" :class="status === 'enabled' ? 'status-tag--ok' : 'status-tag--off'">
    {{ status === 'enabled' ? '启用' : '已停用' }}
  </span>
</template>

<style scoped>
.status-tag {
  display: inline-block;
  padding: 2px var(--space-2);
  border-radius: var(--radius-pill);
  font-size: var(--fs-xs);
  line-height: 1.5;
  white-space: nowrap;
}

.status-tag--ok {
  color: var(--ok-text);
  background: var(--ok-bg);
}

.status-tag--off {
  color: var(--off-text);
  background: var(--off-bg);
}
</style>
