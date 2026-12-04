<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()

// 与原型后台 7 个标签页一一对应（一期计划“管理后台”）
const menus = [
  { path: '/members', title: '会员审核' },
  { path: '/events', title: '活动管理' },
  { path: '/photos', title: '照片墙管理' },
  { path: '/articles', title: '文章与富文本' },
  { path: '/comments', title: '留言与评论管理' },
  { path: '/notices', title: '系统与审核通知' },
  { path: '/settings', title: '站点设置' },
]
</script>

<template>
  <el-container class="layout">
    <el-aside width="200px" class="layout__aside">
      <div class="layout__brand">SGAA 管理后台</div>
      <el-menu :default-active="route.path" router>
        <el-menu-item v-for="m in menus" :key="m.path" :index="m.path">{{ m.title }}</el-menu-item>
      </el-menu>
    </el-aside>
    <el-main>
      <RouterView />
    </el-main>
  </el-container>
</template>

<style scoped>
.layout {
  min-height: 100vh;
}
.layout__aside {
  background: var(--bg-surface);
  border-right: 1px solid var(--border-hairline);
}
.layout__brand {
  padding: var(--space-4);
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--text-strong);
}
</style>
