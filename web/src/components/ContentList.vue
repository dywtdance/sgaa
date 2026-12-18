<script setup lang="ts">
import { List } from 'vant'
import ContentSkeleton from './ContentSkeleton.vue'
import EmptyState from './EmptyState.vue'

defineProps<{ empty: boolean; finished: boolean }>()
defineEmits<{ load: [] }>()
const loading = defineModel<boolean>('loading', { required: true })
const error = defineModel<boolean>('error', { required: true })

function onKey(event: KeyboardEvent) {
  const target = event.target as HTMLElement
  if (target.classList.contains('van-list__error-text') && ['Enter', ' '].includes(event.key)) {
    event.preventDefault()
    target.click()
  }
}
</script>

<template>
  <EmptyState v-if="empty && error" image="network" @retry="error = false" />
  <slot v-else-if="empty && finished" name="empty"><EmptyState /></slot>
  <List v-else v-model:loading="loading" v-model:error="error" :finished="finished"
    loading-text="加载中..." finished-text="没有更多了" error-text="加载失败，点击重试"
    @keydown="onKey" @load="$emit('load')">
    <slot />
    <template v-if="empty" #loading><ContentSkeleton /></template>
  </List>
</template>
