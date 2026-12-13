<script setup lang="ts">
// 工作台：按当前账号可见的菜单列出入口。统计与待办在后续里程碑补充。
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import type { MenuNode } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

interface Group {
  name: string
  pages: { name: string; routeName: string }[]
}

const groups = computed<Group[]>(() => {
  const result: Group[] = []
  const collect = (nodes: MenuNode[]): Group['pages'] =>
    nodes.flatMap((n) =>
      n.type === 'dir'
        ? collect(n.children)
        : n.routeName && router.hasRoute(n.routeName)
          ? [{ name: n.name, routeName: n.routeName }]
          : [],
    )
  for (const node of auth.me?.menus ?? []) {
    const pages = collect(node.type === 'dir' ? node.children : [node])
    if (pages.length) result.push({ name: node.type === 'dir' ? node.name : '常用', pages })
  }
  return result
})
</script>

<template>
  <h1 class="home__title">你好，{{ auth.me?.realName }}</h1>
  <p v-if="!groups.length" class="home__empty">当前账号还没有分配任何页面，请联系超级管理员分配角色。</p>
  <section v-for="group in groups" :key="group.name" class="home__group">
    <h2 class="home__group-title">{{ group.name }}</h2>
    <div class="home__links">
      <RouterLink v-for="page in group.pages" :key="page.routeName" :to="{ name: page.routeName }" class="home__link">
        {{ page.name }}
      </RouterLink>
    </div>
  </section>
</template>

<style scoped>
.home__title {
  margin: 0 0 var(--space-6);
  font-size: var(--fs-xl);
  color: var(--text-strong);
}

.home__empty {
  color: var(--text-muted);
}

.home__group + .home__group {
  margin-top: var(--space-6);
}

.home__group-title {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--text-muted);
}

.home__links {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: var(--space-3);
}

.home__link {
  display: flex;
  align-items: center;
  min-height: 56px;
  padding: 0 var(--space-4);
  background: var(--bg-surface);
  border: 1px solid var(--border-hairline);
  border-radius: var(--radius-md);
  color: var(--text-primary);
  font-size: var(--fs-base);
  text-decoration: none;
  transition: border-color 0.2s var(--ease-out), background-color 0.2s var(--ease-out);
}

.home__link:hover {
  border-color: var(--border-strong);
  background: var(--bg-subtle);
}
</style>
