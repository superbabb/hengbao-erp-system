import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { useAuthStore } from './stores/auth'
import { registerUnauthorizedHandler } from './utils/request'
import './styles/main.css'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)

registerUnauthorizedHandler(() => {
  const authStore = useAuthStore(pinia)
  authStore.clearSession()
  const current = router.currentRoute.value
  if (current.path !== '/login') {
    void router.replace({
      path: '/login',
      query:
        current.fullPath && current.fullPath !== '/dashboard'
          ? { redirect: current.fullPath }
          : undefined,
    })
  }
})

app.mount('#app')
