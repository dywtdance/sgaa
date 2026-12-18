import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    /** 一级页面：显示底部标签栏 */
    tabbar?: boolean
    /** 需要登录 */
    auth?: boolean
  }
}

const placeholder = () => import('@/views/PlaceholderView.vue')

// 使用 history 模式（真实路径），微信分享和 JS-SDK 签名需要不带 # 的地址。
// Nginx 需配置 try_files 回落到 index.html，见 deploy/nginx/sgaa.conf。
// 一级页面（meta.tabbar: true）与底部五个标签一一对应，见 docs/spec/design/mobile/README.md 第 2 节。
const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    ...(import.meta.env.DEV ? [{
      path: '/dev/components',
      component: () => import('@/views/ComponentSamples.vue'),
      meta: { title: '组件样例' },
    }] : []),
    { path: '/', name: 'home', component: () => import('@/views/HomeView.vue'), meta: { tabbar: true } },
    { path: '/photos', name: 'photos', component: placeholder, meta: { title: '照片', tabbar: true } },
    { path: '/articles', name: 'articles', component: () => import('@/views/articles/ArticleListView.vue'), meta: { title: '文章', tabbar: true } },
    { path: '/articles/:id(\\d+)', name: 'article-detail', component: () => import('@/views/articles/ArticleDetailView.vue'), meta: { title: '文章' } },
    { path: '/events', name: 'events', component: () => import('@/views/events/EventListView.vue'), meta: { title: '活动', tabbar: true } },
    { path: '/event/:id(\\d+)', name: 'event-detail', component: () => import('@/views/events/EventDetailView.vue'), meta: { title: '活动详情' } },
    { path: '/guestbook', name: 'guestbook', component: () => import('@/views/GuestbookView.vue'), meta: { title: '留言板' } },
    { path: '/me', name: 'me', component: () => import('@/views/MeView.vue'), meta: { title: '我的', tabbar: true } },
    { path: '/me/password', name: 'change-password', component: () => import('@/views/ChangePasswordView.vue'), meta: { title: '修改密码', auth: true } },
    { path: '/me/notifications', name: 'notifications', component: () => import('@/views/NotificationsView.vue'), meta: { title: '我的通知', auth: true } },
    { path: '/login', name: 'login', component: () => import('@/views/LoginView.vue'), meta: { title: '登录' } },
    { path: '/forgot-password', name: 'forgot-password', component: () => import('@/views/ForgotPasswordView.vue'), meta: { title: '找回密码' } },
    { path: '/apply', name: 'apply', component: () => import('@/views/ApplyView.vue'), meta: { title: '校友认证' } },
    { path: '/privacy', name: 'privacy', component: placeholder, meta: { title: '隐私政策' } },
    { path: '/:pathMatch(.*)*', name: 'not-found', component: placeholder, meta: { title: '页面不存在' } },
  ],
  scrollBehavior: (_to, _from, saved) => saved ?? { top: 0 },
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  await auth.init()
  if ((to.name === 'login' || to.name === 'forgot-password') && auth.loggedIn) return { name: 'me' }
  if (to.meta.auth && !auth.loggedIn) return { name: 'login', query: { redirect: to.fullPath } }
  // 临时密码：后端在改密前只放行少数接口，前端也只放行改密页和通知页（微信内免密登录的会员要从站内信里看临时密码）
  if (auth.me?.mustChangePassword && to.name !== 'change-password' && to.name !== 'notifications') {
    return { name: 'change-password' }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · SGAA 校友会` : 'SGAA 校友会'
})

export default router
