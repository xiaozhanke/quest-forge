import '@fontsource/inter/400.css'
import '@fontsource/inter/500.css'
import '@fontsource/inter/600.css'
import '@fontsource/inter/700.css'

import '@/assets/css/main.css'
import '@/styles/index.scss'

import { createApp } from 'vue'
import { createPinia } from 'pinia'

import App from './App.vue'
import router from './router'
import { registerGlobalFormat } from './utils'
import { setupPermission } from './directives/permission'

import { useAuthStore } from './stores/auth'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)

const authStore = useAuthStore(pinia)
void authStore.loadUser().then(() => {
  app.use(router)
  registerGlobalFormat(app)
  setupPermission(app)

  app.mount('#app')
})
