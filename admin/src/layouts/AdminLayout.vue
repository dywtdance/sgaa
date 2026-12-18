<script setup lang="ts">
// 后台框架：左侧导航（年轮标识 + 分组菜单，可折叠）+ 顶栏（面包屑、通知、账号）+ 内容区。
// 桌面（>= 1024px）侧边栏常驻，可收起为图标栏；平板和手机收进抽屉，由顶栏按钮打开（AGENTS.md 3.4）。
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown, DArrowLeft, DArrowRight, Menu as MenuIcon } from '@element-plus/icons-vue'
import type { MenuNode } from '@/api/auth'
import BrandMark from '@/components/BrandMark.vue'
import NotificationBell from '@/components/NotificationBell.vue'
import SidebarMenu from '@/components/SidebarMenu.vue'
import { useMediaQuery } from '@/composables/useMediaQuery'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const compact = useMediaQuery('(max-width: 1023px)')
const drawerOpen = ref(false)

// 侧边栏收起状态只是本机偏好：存不进去（隐私模式等）也不影响使用
const COLLAPSE_KEY = 'sgaa-admin:aside-collapsed'
function readCollapsed(): boolean {
  try {
    return localStorage.getItem(COLLAPSE_KEY) === '1'
  } catch {
    return false
  }
}
const collapsed = ref(readCollapsed())
watch(collapsed, (value) => {
  try {
    localStorage.setItem(COLLAPSE_KEY, value ? '1' : '0')
  } catch {
    // 忽略
  }
})

/** 面包屑：从菜单树里找到当前页所在的目录，如「内容管理 / 文章与富文本」 */
const crumbs = computed<string[]>(() => {
  const name = String(route.name ?? '')
  if (name === 'Home') return ['工作台']
  const find = (nodes: MenuNode[], trail: string[]): string[] | null => {
    for (const node of nodes) {
      if (node.type === 'dir') {
        const hit = find(node.children, [...trail, node.name])
        if (hit) return hit
      } else if (node.routeName === name) {
        return [...trail, node.name]
      }
    }
    return null
  }
  return find(auth.me?.menus ?? [], []) ?? [route.meta.title ?? '']
})

const displayName = computed(() => auth.me?.realName || auth.me?.username || '')
const initial = computed(() => displayName.value.trim().charAt(0) || '管')

async function onCommand(command: string) {
  if (command === 'password') {
    await router.push({ name: 'ChangePassword' })
  } else if (command === 'logout') {
    await auth.logout()
    await router.replace({ name: 'Login' })
  }
}
</script>

<template>
  <div class="layout" :class="{ 'layout--collapsed': collapsed && !compact }">
    <aside v-if="!compact" class="aside">
      <RouterLink to="/" class="aside__brand" aria-label="SGAA 管理后台 · 工作台">
        <BrandMark :size="32" />
        <span class="aside__brand-text">
          <strong>SGAA 管理后台</strong>
          <small>校友会运营工作台</small>
        </span>
      </RouterLink>
      <div class="aside__scroll">
        <SidebarMenu :menus="auth.me?.menus ?? []" :collapsed="collapsed" />
      </div>
      <button
        type="button"
        class="aside__collapse"
        :aria-label="collapsed ? '展开侧边栏' : '收起侧边栏'"
        :aria-expanded="!collapsed"
        @click="collapsed = !collapsed"
      >
        <el-icon :size="15"><component :is="collapsed ? DArrowRight : DArrowLeft" /></el-icon>
        <span class="aside__collapse-text">收起侧边栏</span>
      </button>
    </aside>
    <el-drawer v-else v-model="drawerOpen" direction="ltr" size="260px" :with-header="false" class="aside-drawer">
      <RouterLink to="/" class="aside__brand" @click="drawerOpen = false">
        <BrandMark :size="32" />
        <span class="aside__brand-text">
          <strong>SGAA 管理后台</strong>
          <small>校友会运营工作台</small>
        </span>
      </RouterLink>
      <SidebarMenu :menus="auth.me?.menus ?? []" @navigate="drawerOpen = false" />
    </el-drawer>

    <div class="layout__main-col">
      <header class="topbar">
        <el-button v-if="compact" class="topbar__toggle" text aria-label="打开菜单" @click="drawerOpen = true">
          <el-icon :size="20"><MenuIcon /></el-icon>
        </el-button>
        <nav class="crumbs" aria-label="当前位置">
          <ol>
            <li v-for="(crumb, index) in crumbs" :key="index" :aria-current="index === crumbs.length - 1 ? 'page' : undefined">
              {{ crumb }}
            </li>
          </ol>
        </nav>
        <div class="topbar__spacer" />
        <NotificationBell />
        <el-dropdown trigger="click" placement="bottom-end" @command="onCommand">
          <button type="button" class="user-chip" :aria-label="`账号菜单：${displayName}`">
            <span class="user-chip__avatar" aria-hidden="true">{{ initial }}</span>
            <span class="user-chip__name">{{ displayName }}</span>
            <el-icon class="user-chip__caret"><ArrowDown /></el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item disabled>登录名：{{ auth.me?.username }}</el-dropdown-item>
              <el-dropdown-item command="password" divided>修改密码</el-dropdown-item>
              <el-dropdown-item command="logout">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </header>

      <main class="layout__main">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<style scoped>
.layout {
  min-height: 100vh;
  display: flex;
}

/* ---------------------------------------------------------------- 侧边栏 */
.aside {
  position: sticky;
  top: 0;
  flex: none;
  display: flex;
  flex-direction: column;
  width: var(--aside-w);
  height: 100vh;
  background: var(--paper);
  border-right: 1px solid var(--line);
  transition: width 0.24s var(--ease-out);
  z-index: 11;
}

.layout--collapsed .aside {
  width: var(--aside-w-collapsed);
}

.aside__brand {
  display: flex;
  align-items: center;
  gap: 10px;
  height: var(--header-h);
  padding: 0 18px;
  box-sizing: border-box;
  color: var(--ink);
  text-decoration: none;
  white-space: nowrap;
  overflow: hidden;
  flex: none;
}

.aside__brand-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.25;
  transition: opacity 0.18s var(--ease-out);
}

.aside__brand-text strong {
  font-family: var(--serif);
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.aside__brand-text small {
  margin-top: 2px;
  color: var(--muted);
  font-size: var(--fs-xs);
}

.layout--collapsed .aside__brand {
  padding: 0 18px;
}

.layout--collapsed .aside__brand-text,
.layout--collapsed .aside__collapse-text {
  opacity: 0;
  pointer-events: none;
}

.aside__scroll {
  flex: 1;
  min-height: 0;
  padding-top: 8px;
  overflow-x: hidden;
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: transparent transparent;
}

/* 滚动条平时隐身，鼠标移入或键盘聚焦时再显示 */
.aside__scroll:hover,
.aside__scroll:focus-within {
  scrollbar-color: var(--line2) transparent;
}

.aside__collapse {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
  height: 44px;
  margin: 8px 12px 12px;
  padding: 0 14px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: none;
  color: var(--muted);
  font: inherit;
  font-size: var(--fs-xs);
  white-space: nowrap;
  overflow: hidden;
  cursor: pointer;
  transition: background-color 0.18s var(--ease-out), color 0.18s var(--ease-out);
}

.aside__collapse:hover {
  background: #f3ece1;
  color: var(--ink);
}

.layout--collapsed .aside__collapse {
  justify-content: center;
  margin-inline: 10px;
  padding: 0;
}

.layout--collapsed .aside__collapse-text {
  position: absolute;
}

/* 抽屉里的品牌区 */
.aside-drawer .aside__brand {
  margin: -20px -24px 8px;
  padding: 0 20px;
  border-bottom: 1px solid var(--line-soft);
}

:global(.aside-drawer .el-drawer__body) {
  padding: 20px 12px;
}

/* ---------------------------------------------------------------- 顶栏 */
.layout__main-col {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.topbar {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  gap: var(--space-2);
  height: var(--header-h);
  padding: 0 var(--space-6);
  background: color-mix(in srgb, var(--bg) 88%, transparent);
  border-bottom: 1px solid var(--line);
  backdrop-filter: saturate(140%) blur(10px);
  -webkit-backdrop-filter: saturate(140%) blur(10px);
}

@supports not ((backdrop-filter: blur(1px)) or (-webkit-backdrop-filter: blur(1px))) {
  .topbar {
    background: var(--bg);
  }
}

@media (prefers-reduced-transparency: reduce) {
  .topbar {
    background: var(--bg);
    backdrop-filter: none;
    -webkit-backdrop-filter: none;
  }
}

.topbar__toggle {
  min-width: 44px;
  min-height: 44px;
  margin-left: calc(-1 * var(--space-2));
}

.crumbs {
  min-width: 0;
}

.crumbs ol {
  display: flex;
  align-items: center;
  margin: 0;
  padding: 0;
  list-style: none;
  white-space: nowrap;
}

.crumbs li {
  color: var(--muted);
  font-size: var(--fs-sm);
}

.crumbs li + li::before {
  content: '/';
  margin: 0 10px;
  color: var(--line2);
}

.crumbs li[aria-current='page'] {
  overflow: hidden;
  color: var(--ink);
  font-weight: 600;
  text-overflow: ellipsis;
}

.topbar__spacer {
  flex: 1;
}

.user-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 40px;
  padding: 4px 10px 4px 4px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--paper);
  color: var(--ink);
  font: inherit;
  font-size: var(--fs-sm);
  cursor: pointer;
  transition: border-color 0.18s var(--ease-out), box-shadow 0.18s var(--ease-out);
}

.user-chip:hover {
  border-color: var(--line2);
  box-shadow: var(--sh1);
}

.user-chip__avatar {
  display: inline-grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: linear-gradient(135deg, #f3dfd5, #ead3b6);
  color: var(--accent-d);
  font-family: var(--serif);
  font-size: 14px;
  font-weight: 700;
}

.user-chip__name {
  max-width: 10em;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-chip__caret {
  color: var(--muted);
  font-size: 13px;
}

/* ---------------------------------------------------------------- 内容区 */
.layout__main {
  flex: 1;
  width: 100%;
  max-width: 1440px;
  box-sizing: border-box;
  padding: 28px 32px 48px;
}

@media (max-width: 1023px) {
  .topbar {
    padding: 0 var(--space-4);
  }

  .layout__main {
    padding: 24px 20px 40px;
  }
}

@media (max-width: 680px) {
  .crumbs li:not(:last-child),
  .crumbs li + li::before {
    display: none;
  }

  .user-chip__name {
    display: none;
  }

  .user-chip {
    padding-right: 6px;
  }

  .layout__main {
    padding: 16px 14px 32px;
  }
}
</style>
