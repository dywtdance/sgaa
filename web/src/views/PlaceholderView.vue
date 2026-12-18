<script setup lang="ts">
import { Button } from 'vant'
import { useRoute } from 'vue-router'
import EmptyState from '@/components/EmptyState.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import TopBar from '@/components/TopBar.vue'

const route = useRoute()
</script>

<template>
  <TopBar v-if="!route.meta.tabbar" :title="route.meta.title ?? ''" />
  <section class="container placeholder">
    <EmptyState v-if="route.name === 'not-found'" image="error" />
    <template v-else>
      <SectionHeading v-if="route.meta.tabbar" page eyebrow="韶关学院校友会" :title="route.meta.title ?? ''" />
      <EmptyState :description="route.meta.title + '正在整理中，欢迎稍后再来。'">
        <Button to="/">返回首页</Button>
      </EmptyState>
    </template>
  </section>
</template>

<style scoped>
.placeholder {
  padding-block: var(--section-gap);
}
</style>
