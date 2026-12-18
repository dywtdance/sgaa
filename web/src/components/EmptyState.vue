<script setup lang="ts">
import { Button, Empty } from 'vant'

withDefaults(defineProps<{
  image?: 'default' | 'search' | 'network' | 'error'
  description?: string
}>(), { image: 'default' })

defineEmits<{ retry: [] }>()

const messages = {
  default: '暂无内容',
  search: '没有找到相关内容',
  network: '加载失败，请检查网络后重试',
  error: '页面不存在或内容已下架',
}
</script>

<template>
  <Empty :image="image" :image-size="120" :description="description || messages[image]" role="status">
    <slot>
      <Button v-if="image === 'network'" type="primary" @click="$emit('retry')">重新加载</Button>
      <template v-else-if="image === 'error'">
        <Button type="primary" to="/">返回首页</Button>
        <Button to="/articles">浏览文章</Button>
      </template>
    </slot>
  </Empty>
</template>

<style scoped>
.van-empty {
  --van-empty-description-padding: 0 16px;
}

:deep(.van-empty__bottom) {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 12px;
}
</style>
