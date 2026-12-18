<script setup lang="ts">
import { Button } from 'vant'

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
  <div class="empty-state" role="status">
    <svg class="empty-state__mark" viewBox="0 0 96 96" fill="none" aria-hidden="true">
      <circle cx="48" cy="48" r="42" stroke="#d9d2c6" stroke-width="1.2" />
      <circle cx="48" cy="48" r="31" stroke="#b3361f" stroke-opacity=".24" stroke-width="1.2" stroke-dasharray="4 5" />
      <circle cx="48" cy="48" r="20" stroke="#8a581c" stroke-opacity=".35" stroke-width="1.3" />
      <!-- 默认：年轮中心印记 -->
      <template v-if="image === 'default'">
        <circle cx="48" cy="48" r="9" stroke="#b3361f" stroke-opacity=".7" stroke-width="1.6" />
        <circle cx="48" cy="48" r="2.6" fill="#b3361f" />
      </template>
      <!-- 搜索无结果：极简放大镜 -->
      <template v-else-if="image === 'search'">
        <circle cx="45" cy="45" r="8.5" stroke="#b3361f" stroke-width="1.8" />
        <path d="M51.5 51.5 L59 59" stroke="#b3361f" stroke-width="1.8" stroke-linecap="round" />
      </template>
      <!-- 网络异常：断开的波形 -->
      <template v-else-if="image === 'network'">
        <path d="M35 46 C40 40, 56 40, 61 46" stroke="#b3361f" stroke-width="1.8" stroke-linecap="round" />
        <path d="M40 53 C44 49, 52 49, 56 53" stroke="#8a581c" stroke-width="1.6" stroke-linecap="round" />
        <path d="M37 59 L59 37" stroke="#b3361f" stroke-width="1.6" stroke-linecap="round" />
      </template>
      <!-- 错误 / 不存在：轻巧感叹号 -->
      <template v-else>
        <path d="M48 38 L48 51" stroke="#b3361f" stroke-width="2" stroke-linecap="round" />
        <circle cx="48" cy="57" r="1.5" fill="#b3361f" />
      </template>
    </svg>

    <p class="empty-state__desc">{{ description || messages[image] }}</p>

    <div v-if="$slots.default || image === 'network' || image === 'error'" class="empty-state__actions">
      <slot>
        <Button v-if="image === 'network'" type="primary" @click="$emit('retry')">重新加载</Button>
        <template v-else-if="image === 'error'">
          <Button type="primary" to="/">返回首页</Button>
          <Button to="/articles">浏览文章</Button>
        </template>
      </slot>
    </div>
  </div>
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 36px 20px;
  text-align: center;
}

.empty-state__mark {
  width: 84px;
  height: 84px;
  margin-bottom: 14px;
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
  gap: 12px;
  margin-top: 18px;
}
</style>
