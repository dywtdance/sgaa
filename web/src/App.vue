<script setup lang="ts">
import { Tabbar, TabbarItem } from 'vant'
import { useRoute } from 'vue-router'
import { computed } from 'vue'

const route = useRoute()
// 底部标签栏只在五个一级页面显示（sgaa/design/mobile/README.md 2.1 节），由路由 meta.tabbar 标记
const showTabbar = computed(() => route.meta.tabbar === true)
</script>

<template>
  <main class="page" :class="{ 'page--with-tabbar': showTabbar }">
    <RouterView />
  </main>
  <Tabbar v-if="showTabbar" route safe-area-inset-bottom class="app-tabbar">
    <TabbarItem to="/" icon="home-o">首页</TabbarItem>
    <TabbarItem to="/photos" icon="photo-o">照片</TabbarItem>
    <TabbarItem to="/articles" icon="description-o">文章</TabbarItem>
    <TabbarItem to="/events" icon="calendar-o">活动</TabbarItem>
    <TabbarItem to="/me" icon="user-o">我的</TabbarItem>
  </Tabbar>
</template>
