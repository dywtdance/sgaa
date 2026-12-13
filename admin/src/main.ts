import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus, { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import './styles/tokens.css'
import './styles/base.css'
import App from './App.vue'
import router from './router'
import { onUnauthorized } from './api/http'
import { vPerm } from './directives/perm'
import { useAuthStore } from './stores/auth'

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })
app.directive('perm', vPerm)

// 会话失效（refresh token 过期、被作废、账号停用）：清掉登录态，回到登录页，登录后回到原页面
onUnauthorized(() => {
  useAuthStore().clear()
  const current = router.currentRoute.value
  if (current.name !== 'Login') {
    ElMessage.warning('登录已过期，请重新登录')
    void router.replace({ name: 'Login', query: { redirect: current.fullPath } })
  }
})

app.mount('#app')
