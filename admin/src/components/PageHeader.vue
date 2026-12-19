<script setup lang="ts">
// 页面统一页头：左侧衬线标题 + 一句说明，右侧放主操作（如「新建文章」）。
defineProps<{ title: string; description?: string }>()
</script>

<template>
  <header class="page-header">
    <div class="page-header__text">
      <h1 class="page-header__title">{{ title }}</h1>
      <p v-if="description || $slots.description" class="page-header__desc">
        <slot name="description">{{ description }}</slot>
      </p>
    </div>
    <div v-if="$slots.default" class="page-header__actions">
      <slot />
    </div>
  </header>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3) var(--space-5);
  margin-bottom: var(--space-5);
}

.page-header__text {
  min-width: 0;
  flex: 1 1 320px;
}

.page-header__title {
  margin: 0;
  color: var(--ink);
  font-family: var(--serif);
  font-size: 26px;
  font-weight: 700;
  line-height: 1.3;
  letter-spacing: 0.01em;
}

.page-header__desc {
  margin: 6px 0 0;
  max-width: 46em;
  color: var(--ink2);
  font-size: var(--fs-sm);
  line-height: 1.65;
}

.page-header__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

.page-header__actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

@media (max-width: 680px) {
  .page-header {
    align-items: flex-start;
    margin-bottom: var(--space-4);
  }

  .page-header__title {
    font-size: 22px;
  }

  .page-header__actions {
    width: 100%;
  }

  .page-header__actions :deep(.el-button) {
    flex: 1;
    min-height: 44px;
  }
}
</style>
