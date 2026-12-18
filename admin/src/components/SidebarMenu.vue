<script setup lang="ts">
// 侧边栏：按 /admin/auth/me 返回的菜单树渲染。顶层目录渲染为分组标题，其下页面为导航项；更深的目录把页面并入上一级。
// 后端有、但前端还没有对应路由的页面不显示（新页面先上后端菜单、后上前端时不会出现死链）。
// 当前页：丹霞红浅底 + 左侧 3px 丹霞红竖条 + 丹霞红文字，避免整块大红（DESIGN.md 1）。
import { computed, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { MenuNode } from '@/api/auth'
import { menuIcon, routeIcon } from './menuIcons'

const props = withDefaults(defineProps<{ menus: MenuNode[]; collapsed?: boolean }>(), { collapsed: false })
const emit = defineEmits<{ navigate: [] }>()

const route = useRoute()
const router = useRouter()

interface Link {
  key: string
  name: string
  routeName: string
  icon: Component
}

interface Group {
  key: string
  title: string | null
  links: Link[]
}

function collect(nodes: MenuNode[], dirIcon: string | null): Link[] {
  return nodes.flatMap((node) => {
    if (node.type === 'dir') return collect(node.children, node.icon ?? dirIcon)
    if (!node.routeName || !router.hasRoute(node.routeName)) return []
    return [{ key: node.routeName, name: node.name, routeName: node.routeName, icon: routeIcon(node.routeName, node.icon ?? dirIcon) }]
  })
}

const groups = computed<Group[]>(() => {
  const result: Group[] = [{ key: 'home', title: null, links: [{ key: 'Home', name: '工作台', routeName: 'Home', icon: menuIcon('House') }] }]
  for (const node of props.menus) {
    const links = collect(node.type === 'dir' ? node.children : [node], node.icon)
    if (!links.length) continue
    if (node.type === 'dir') result.push({ key: `dir-${node.id}`, title: node.name, links })
    else result[0].links.push(...links)
  }
  return result
})

const activeName = computed(() => String(route.name ?? ''))
</script>

<template>
  <nav class="side-nav" :class="{ 'side-nav--collapsed': collapsed }" aria-label="后台导航">
    <section v-for="group in groups" :key="group.key" class="side-nav__group">
      <h2 v-if="group.title" class="side-nav__title">
        <span class="side-nav__title-text">{{ group.title }}</span>
      </h2>
      <ul class="side-nav__list">
        <li v-for="link in group.links" :key="link.key">
          <el-tooltip :content="link.name" placement="right" :disabled="!collapsed" :show-after="150">
            <RouterLink
              :to="{ name: link.routeName }"
              class="side-nav__link"
              :class="{ 'is-active': activeName === link.routeName }"
              :aria-current="activeName === link.routeName ? 'page' : undefined"
              :aria-label="collapsed ? link.name : undefined"
              @click="emit('navigate')"
            >
              <el-icon class="side-nav__icon" :size="18"><component :is="link.icon" /></el-icon>
              <span class="side-nav__label">{{ link.name }}</span>
            </RouterLink>
          </el-tooltip>
        </li>
      </ul>
    </section>
  </nav>
</template>

<style scoped>
.side-nav {
  padding: 4px 12px 16px;
}

.side-nav__group + .side-nav__group {
  margin-top: 14px;
}

.side-nav__title {
  display: flex;
  align-items: center;
  height: 28px;
  margin: 0 0 2px;
  padding: 0 12px;
  color: var(--muted);
  font-size: var(--fs-xs);
  font-weight: 600;
  letter-spacing: 0.08em;
  white-space: nowrap;
  overflow: hidden;
}

.side-nav__list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.side-nav__link {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 42px;
  margin: 2px 0;
  padding: 0 12px;
  border-radius: 10px;
  color: var(--ink2);
  font-size: var(--fs-sm);
  text-decoration: none;
  white-space: nowrap;
  overflow: hidden;
  transition: background-color 0.18s var(--ease-out), color 0.18s var(--ease-out);
}

.side-nav__link:hover {
  background: #f3ece1;
  color: var(--ink);
}

.side-nav__link.is-active {
  background: var(--accent-soft);
  color: var(--accent);
  font-weight: 600;
}

.side-nav__link.is-active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 9px;
  bottom: 9px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--accent);
}

.side-nav__icon {
  flex: none;
  color: inherit;
  opacity: 0.85;
}

.side-nav__link.is-active .side-nav__icon {
  opacity: 1;
}

.side-nav__label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: opacity 0.18s var(--ease-out);
}

/* ---- 收起：只留图标，分组标题收成细线 ---- */
.side-nav--collapsed {
  padding-inline: 10px;
}

.side-nav--collapsed .side-nav__title {
  height: 13px;
  padding: 0 12px;
}

.side-nav--collapsed .side-nav__title-text {
  display: block;
  width: 100%;
  height: 1px;
  background: var(--line);
  font-size: 0;
}

.side-nav--collapsed .side-nav__link {
  justify-content: center;
  padding: 0;
}

.side-nav--collapsed .side-nav__label {
  position: absolute;
  opacity: 0;
  pointer-events: none;
}
</style>
