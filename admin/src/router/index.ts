import { createRouter, createWebHistory } from 'vue-router'

const placeholder = () => import('@/views/PlaceholderView.vue')

// BASE_URL 为 /admin/（见 vite.config.ts 的 base），Nginx 对 /admin/ 回落到 /admin/index.html。
const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/', redirect: '/members' },
    { path: '/members', component: placeholder, meta: { title: '会员审核' } },
    { path: '/events', component: placeholder, meta: { title: '活动管理' } },
    { path: '/photos', component: placeholder, meta: { title: '照片墙管理' } },
    { path: '/articles', component: placeholder, meta: { title: '文章与富文本' } },
    { path: '/comments', component: placeholder, meta: { title: '留言与评论管理' } },
    { path: '/notices', component: placeholder, meta: { title: '系统与审核通知' } },
    { path: '/settings', component: placeholder, meta: { title: '站点设置' } },
    { path: '/:pathMatch(.*)*', component: placeholder, meta: { title: '页面不存在' } },
  ],
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · SGAA 管理后台` : 'SGAA 管理后台'
})

export default router
