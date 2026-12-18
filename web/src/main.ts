import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { showToast } from 'vant'
import 'vant/lib/index.css'
import './styles/tokens.css'
import './styles/base.css'
import './styles/glass.css'
import App from './App.vue'
import router from './router'
import { onUnauthorized } from './api/http'
import { useAuthStore } from './stores/auth'

const app = createApp(App)
app.use(createPinia())
app.use(router)

// 会话失效（refresh token 过期、被作废）：清掉登录态，按游客继续浏览；需要登录的页面回到登录页
onUnauthorized(() => {
  const auth = useAuthStore()
  if (!auth.loggedIn) return
  auth.clear()
  showToast('登录已过期，请重新登录')
  const current = router.currentRoute.value
  if (current.meta.auth) void router.replace({ name: 'login', query: { redirect: current.fullPath } })
})

app.mount('#app')
