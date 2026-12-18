<script setup lang="ts">
// 年轮标识，与前台 web/public/rings.svg 同一图形。
withDefaults(defineProps<{ size?: number }>(), { size: 32 })
</script>

<template>
  <svg class="brand-mark" :width="size" :height="size" viewBox="0 0 32 32" aria-hidden="true">
    <g fill="none" stroke="#b3361f" stroke-width="1.6">
      <path d="M16 4c7 0 12 5 12 12s-5 12-12 12S4 23 4 16 9 4 16 4z" opacity=".35" />
      <path d="M16 8.5c4.6 0 8 3.2 8 7.6 0 4.6-3.6 7.4-8 7.4s-7.6-3-7.6-7.4S11.6 8.5 16 8.5z" opacity=".65" />
      <path d="M16 13c2 0 3.4 1.3 3.4 3.1S18 19.4 16 19.4s-3.2-1.4-3.2-3.3S14 13 16 13z" />
    </g>
  </svg>
</template>

<style scoped>
.brand-mark {
  flex: none;
  display: block;
}
</style>
