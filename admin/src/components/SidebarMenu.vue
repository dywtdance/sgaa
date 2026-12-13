<script setup lang="ts">
// 侧边栏：按 /admin/auth/me 返回的菜单树渲染。目录用 el-sub-menu，页面用 el-menu-item。
// 后端有、但前端还没有对应路由的页面不显示（新页面先上后端菜单、后上前端时不会出现死链）。
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { MenuNode } from '@/api/auth'
import { menuIcon } from './menuIcons'

const props = defineProps<{ menus: MenuNode[] }>()
const emit = defineEmits<{ navigate: [] }>()

const route = useRoute()
const router = useRouter()

interface Item {
  key: string
  name: string
  icon: MenuNode['icon']
  path: string | null
  children: Item[]
}

/** 侧边栏只显示两级：顶层目录展开为分组，更深的目录把其中的页面并入上一级。 */
function toItems(nodes: MenuNode[], nested = false): Item[] {
  const items: Item[] = []
  for (const node of nodes) {
    if (node.type === 'dir') {
      const children = toItems(node.children, true)
      if (nested) items.push(...children)
      else if (children.length) items.push({ key: `dir-${node.id}`, name: node.name, icon: node.icon, path: null, children })
    } else if (node.routeName && router.hasRoute(node.routeName)) {
      const path = router.resolve({ name: node.routeName }).path
      items.push({ key: path, name: node.name, icon: node.icon, path, children: [] })
    }
  }
  return items
}

const items = computed(() => toItems(props.menus))
const openeds = computed(() => items.value.filter((i) => i.path === null).map((i) => i.key))
</script>

<template>
  <el-menu
    class="sidebar-menu"
    :default-active="route.path"
    :default-openeds="openeds"
    router
    @select="emit('navigate')"
  >
    <el-menu-item index="/">
      <el-icon><component :is="menuIcon('House')" /></el-icon>
      <span>工作台</span>
    </el-menu-item>
    <template v-for="item in items" :key="item.key">
      <el-sub-menu v-if="item.path === null" :index="item.key">
        <template #title>
          <el-icon><component :is="menuIcon(item.icon)" /></el-icon>
          <span>{{ item.name }}</span>
        </template>
        <el-menu-item v-for="child in item.children" :key="child.key" :index="child.key">
          {{ child.name }}
        </el-menu-item>
      </el-sub-menu>
      <el-menu-item v-else :index="item.key">
        <el-icon><component :is="menuIcon(item.icon)" /></el-icon>
        <span>{{ item.name }}</span>
      </el-menu-item>
    </template>
  </el-menu>
</template>

<style scoped>
.sidebar-menu {
  border-right: none;
  --el-menu-bg-color: transparent;
  --el-menu-hover-bg-color: var(--bg-muted);
  --el-menu-active-color: var(--text-primary);
  --el-menu-item-height: 44px;
  --el-menu-sub-item-height: 44px;
}

/* 当前页：左侧红色指示条 + 浅底，强调色只用在指示条上（DESIGN.md 1、2.4） */
.sidebar-menu :deep(.el-menu-item.is-active) {
  position: relative;
  background-color: var(--bg-muted);
  font-weight: 600;
}

.sidebar-menu :deep(.el-menu-item.is-active)::before {
  content: '';
  position: absolute;
  left: 0;
  top: 10px;
  bottom: 10px;
  width: 3px;
  border-radius: 0 2px 2px 0;
  background-color: var(--accent);
}
</style>
