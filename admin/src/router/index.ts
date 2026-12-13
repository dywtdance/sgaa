import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { pageRoutes } from './pages'
import { safeRedirect } from './redirect'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    /** 不需要登录的页面 */
    public?: boolean
    /** 受菜单权限控制的页面：name 须在当前账号的 routes 里 */
    menu?: boolean
  }
}

// BASE_URL 为 /admin/（见 vite.config.ts 的 base），Nginx 对 /admin/ 回落到 /admin/index.html。
const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/login', name: 'Login', component: () => import('@/views/LoginView.vue'), meta: { title: '登录', public: true } },
    { path: '/password', name: 'ChangePassword', component: () => import('@/views/ChangePasswordView.vue'), meta: { title: '修改密码' } },
    {
      path: '/',
      component: () => import('@/layouts/AdminLayout.vue'),
      children: [
        { path: '', name: 'Home', component: () => import('@/views/HomeView.vue'), meta: { title: '工作台' } },
        ...pageRoutes,
        { path: '403', name: 'Forbidden', component: () => import('@/views/ForbiddenView.vue'), meta: { title: '没有权限' } },
        { path: ':pathMatch(.*)*', name: 'NotFound', component: () => import('@/views/NotFoundView.vue'), meta: { title: '页面不存在' } },
      ],
    },
  ],
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  await auth.init()
  if (to.meta.public) {
    return to.name === 'Login' && auth.loggedIn ? safeRedirect(to.query.redirect) : true
  }
  if (!auth.loggedIn) {
    return { name: 'Login', query: to.fullPath === '/' ? {} : { redirect: to.fullPath } }
  }
  if (auth.me?.mustChangePassword && to.name !== 'ChangePassword') {
    return { name: 'ChangePassword' }
  }
  if (to.meta.menu && !auth.canRoute(String(to.name))) {
    return { name: 'Forbidden' }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · SGAA 管理后台` : 'SGAA 管理后台'
})

export default router
