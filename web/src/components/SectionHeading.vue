<script setup lang="ts">
defineProps<{ title: string; eyebrow?: string; page?: boolean }>()
</script>

<template>
  <header class="section-heading">
    <div>
      <p v-if="eyebrow" class="eyebrow">{{ eyebrow }}</p>
      <component :is="page ? 'h1' : 'h2'">{{ title }}</component>
    </div>
    <slot />
  </header>
</template>

<style scoped>
.section-heading {
  display: flex;
  align-items: end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 24px;
}

h1, h2 {
  margin: 0;
  font: 700 clamp(26px, 3.4vw, 38px)/1.25 var(--serif);
}
</style>
