<script setup lang="ts">
// 暖纸丹霞空态：年轮印记 + 一句说明，可在默认插槽放操作按钮。与前台 web 的 EmptyState 同一套图形语言。
withDefaults(defineProps<{
  description?: string
  image?: 'default' | 'search' | 'lock'
  compact?: boolean
}>(), { description: '暂无内容', image: 'default', compact: false })
</script>

<template>
  <div class="empty-state" :class="{ 'empty-state--compact': compact }" role="status">
    <svg class="empty-state__mark" viewBox="0 0 96 96" fill="none" aria-hidden="true">
      <circle cx="48" cy="48" r="42" stroke="#d9d2c6" stroke-width="1.2" />
      <circle cx="48" cy="48" r="31" stroke="#b3361f" stroke-opacity=".24" stroke-width="1.2" stroke-dasharray="4 5" />
      <circle cx="48" cy="48" r="20" stroke="#8a581c" stroke-opacity=".35" stroke-width="1.3" />
      <template v-if="image === 'search'">
        <circle cx="45" cy="45" r="8.5" stroke="#b3361f" stroke-width="1.8" />
        <path d="M51.5 51.5 L59 59" stroke="#b3361f" stroke-width="1.8" stroke-linecap="round" />
      </template>
      <template v-else-if="image === 'lock'">
        <rect x="40" y="46" width="16" height="12" rx="2.5" stroke="#b3361f" stroke-width="1.7" />
        <path d="M43.5 46 v-3.5 a4.5 4.5 0 0 1 9 0 V46" stroke="#b3361f" stroke-width="1.7" />
      </template>
      <template v-else>
        <circle cx="48" cy="48" r="9" stroke="#b3361f" stroke-opacity=".7" stroke-width="1.6" />
        <circle cx="48" cy="48" r="2.6" fill="#b3361f" />
      </template>
    </svg>
    <p class="empty-state__desc">{{ description }}</p>
    <div v-if="$slots.default" class="empty-state__actions"><slot /></div>
  </div>
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 40px 20px;
  text-align: center;
}

.empty-state--compact {
  padding: 24px 16px;
}

.empty-state__mark {
  width: 76px;
  height: 76px;
  margin-bottom: 12px;
}

.empty-state--compact .empty-state__mark {
  width: 56px;
  height: 56px;
  margin-bottom: 8px;
}

.empty-state__desc {
  margin: 0;
  max-width: 28em;
  color: var(--ink2);
  font-size: var(--fs-sm);
  line-height: 1.65;
}

.empty-state__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: var(--space-2);
  margin-top: 16px;
}
</style>
