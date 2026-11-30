import { createApp } from 'vue'
import { createPinia } from 'pinia'
import '@fontsource/plus-jakarta-sans/400.css'
import '@fontsource/plus-jakarta-sans/500.css'
import '@fontsource/plus-jakarta-sans/600.css'
import '@fontsource/plus-jakarta-sans/700.css'
import '@fontsource/plus-jakarta-sans/800.css'
import './styles/tokens.css'
import './styles/base.css'
import App from './App.vue'
import { router } from './router'
import { configureApi } from './lib/api'
import { useSession } from './stores/session'

const app = createApp(App)
app.use(createPinia())

const session = useSession()
configureApi({
  token: () => session.token,
  onUnauthorized: () => {
    if (!session.loggedIn) return
    session.logout('Su sesion vencio. Vuelva a ingresar.')
    router.replace({ path: '/login', query: { volver: router.currentRoute.value.fullPath } })
  },
})

app.use(router)
app.mount('#app')
