<script setup lang="ts">
// 后台框架：顶栏 + 侧边栏 + 内容区。桌面（>= 1024px）侧边栏常驻；平板和手机收进抽屉，由顶栏按钮打开（AGENTS.md 3.4）。
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowDown, Menu as MenuIcon } from '@element-plus/icons-vue'
import NotificationBell from '@/components/NotificationBell.vue'
import SidebarMenu from '@/components/SidebarMenu.vue'
import { useMediaQuery } from '@/composables/useMediaQuery'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const compact = useMediaQuery('(max-width: 1023px)')
const drawerOpen = ref(false)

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
  <div class="layout">
    <header class="layout__header">
      <el-button v-if="compact" class="layout__toggle" text aria-label="打开菜单" @click="drawerOpen = true">
        <el-icon :size="20"><MenuIcon /></el-icon>
      </el-button>
      <RouterLink to="/" class="layout__brand">SGAA 管理后台</RouterLink>
      <div class="layout__spacer" />
      <NotificationBell />
      <el-dropdown trigger="click" @command="onCommand">
        <button type="button" class="layout__user">
          <span class="layout__user-name">{{ auth.me?.realName }}</span>
          <el-icon><ArrowDown /></el-icon>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item disabled>{{ auth.me?.username }}</el-dropdown-item>
            <el-dropdown-item command="password" divided>修改密码</el-dropdown-item>
            <el-dropdown-item command="logout">退出登录</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </header>

    <div class="layout__body">
      <aside v-if="!compact" class="layout__aside">
        <SidebarMenu :menus="auth.me?.menus ?? []" />
      </aside>
      <el-drawer v-else v-model="drawerOpen" direction="ltr" size="240px" :with-header="false">
        <SidebarMenu :menus="auth.me?.menus ?? []" @navigate="drawerOpen = false" />
      </el-drawer>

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
  flex-direction: column;
}

.layout__header {
  position: sticky;
  top: 0;
  z-index: 10;
  height: 56px;
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: 0 var(--space-4);
  background: var(--bg-surface);
  border-bottom: 1px solid var(--border-hairline);
}

.layout__toggle {
  min-width: 44px;
  min-height: 44px;
  margin-left: calc(-1 * var(--space-2));
}

.layout__brand {
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--text-strong);
  text-decoration: none;
  white-space: nowrap;
}

.layout__spacer {
  flex: 1;
}

.layout__user {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  min-height: 44px;
  padding: 0 var(--space-2);
  border: none;
  background: none;
  color: var(--text-secondary);
  font: inherit;
  cursor: pointer;
}

.layout__user:hover {
  color: var(--text-primary);
}

.layout__user-name {
  max-width: 12em;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.layout__body {
  flex: 1;
  display: flex;
  min-width: 0;
}

.layout__aside {
  flex: 0 0 220px;
  padding: var(--space-3) 0;
  background: var(--bg-surface);
  border-right: 1px solid var(--border-hairline);
}

.layout__main {
  flex: 1;
  min-width: 0;
  padding: var(--space-6);
}

@media (max-width: 680px) {
  .layout__header :deep(.el-dropdown),
  .layout__user {
    min-width: 0;
  }

  .layout__main {
    padding: var(--space-4);
  }
}
</style>
