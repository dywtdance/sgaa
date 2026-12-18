<script setup lang="ts">
// 404 页面不存在（SPEC 第 3 节；design/mobile/README.md 5.6）：
// 提供「返回首页」与「浏览文章」主操作，并附常用页面快捷入口。
import { Button } from 'vant'
import EmptyState from '@/components/EmptyState.vue'
import TopBar from '@/components/TopBar.vue'
</script>

<template>
  <TopBar title="页面不存在" />
  <section class="container not-found">
    <div class="not-found__card">
      <p class="eyebrow">404 · 未找到页面</p>
      <EmptyState image="error" description="页面不存在，或所访问的内容已下架。">
        <Button type="primary" to="/">返回首页</Button>
        <Button plain to="/articles">浏览文章</Button>
      </EmptyState>
      <nav class="not-found__links" aria-label="常用入口">
        <RouterLink to="/events">活动栏目</RouterLink>
        <RouterLink to="/about">关于我们</RouterLink>
        <RouterLink to="/contact">联系我们</RouterLink>
      </nav>
    </div>
  </section>
</template>

<style scoped>
.not-found {
  max-width: 680px;
  padding-block: var(--space-7) var(--space-8);
}

.not-found__card {
  padding: var(--space-6) var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.not-found__links {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: var(--space-2) var(--space-5);
  margin-top: var(--space-4);
  padding-top: var(--space-4);
  border-top: 1px solid var(--line);
}

.not-found__links a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding-inline: var(--space-2);
  font-size: var(--fs-sm);
  color: var(--ink2);
  text-decoration: none;
  transition: color 0.2s var(--ease-out);
}

.not-found__links a:hover {
  color: var(--accent-d);
  text-decoration: underline;
}
</style>
