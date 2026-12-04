import { createRouter, createWebHistory } from 'vue-router'

const placeholder = () => import('@/views/PlaceholderView.vue')

// 使用 history 模式（真实路径），微信分享和 JS-SDK 签名需要不带 # 的地址。
// Nginx 需配置 try_files 回落到 index.html，见 deploy/nginx/sgaa.conf。
// 一级页面（meta.tabbar: true）与底部五个标签一一对应，见 sgaa/design/mobile/README.md 第 2 节。
const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/', name: 'home', component: () => import('@/views/HomeView.vue'), meta: { tabbar: true } },
    { path: '/photos', name: 'photos', component: placeholder, meta: { title: '照片', tabbar: true } },
    { path: '/articles', name: 'articles', component: placeholder, meta: { title: '文章', tabbar: true } },
    { path: '/events', name: 'events', component: placeholder, meta: { title: '活动', tabbar: true } },
    { path: '/me', name: 'me', component: placeholder, meta: { title: '我的', tabbar: true } },
    { path: '/:pathMatch(.*)*', name: 'not-found', component: placeholder, meta: { title: '页面不存在' } },
  ],
  scrollBehavior: (_to, _from, saved) => saved ?? { top: 0 },
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · SGAA 校友会` : 'SGAA 校友会'
})

export default router
