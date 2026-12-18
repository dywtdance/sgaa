<script setup lang="ts">
defineProps<{ action?: boolean; event?: boolean; featured?: boolean }>()
</script>

<template>
  <component :is="action ? 'button' : 'article'" :type="action ? 'button' : undefined"
    class="card" :class="event ? 'glass-event' : 'solid'">
    <span v-if="$slots.date" class="date" :class="{ featured }"><slot name="date" /></span>
    <span class="content"><slot /></span>
    <span v-if="$slots.caption" class="glass-caption"><slot name="caption" /></span>
  </component>
</template>

<style scoped>
.card {
  display: flex;
  align-items: center;
  position: relative;
  width: 100%;
  padding: 20px;
  gap: 16px;
  text-align: left;
  color: var(--ink);
  overflow-wrap: anywhere;
}

.solid {
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

button.card {
  cursor: pointer;
  transition: transform 350ms var(--ease-out), box-shadow 350ms var(--ease-out);
}

@media (hover: hover) {
  button.card:not(:disabled, :active):hover {
    box-shadow: var(--sh2);
  }
}

@media (hover: hover) and (prefers-reduced-motion: no-preference) {
  button.card:not(:disabled, :active):hover {
    transform: translateY(-4px);
  }
}

.date {
  flex: none;
  padding: 10px 14px;
  text-align: center;
  color: var(--accent);
  background: var(--paper);
  border-radius: var(--r-md);
}

.featured {
  background: var(--accent);
  color: var(--paper);
}

.content {
  min-width: 0;
  flex: 1;
}

.glass-caption {
  position: absolute;
  inset: auto 14px 14px;
  padding: 8px 12px;
  font-size: var(--fs-sm);
  /* 在最暗的照片上给文字补一层遮盖，保留图注的 50% 白底。 */
  background-image: linear-gradient(rgba(255,255,255,.15), rgba(255,255,255,.15));
}
</style>
