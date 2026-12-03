import { createApp, watch } from 'vue'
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
import { useSystem } from './stores/system'

const app = createApp(App)
app.use(createPinia())

const session = useSession()
configureApi({
  token: () => session.token,
  onUnauthorized: () => {
    if (session.loggedIn) session.logout('Su sesion vencio. Vuelva a ingresar.')
  },
})

// Si la sesion se cierra (vencio, inactividad, el servidor la rechazo o se cerro en otra pestana),
// se sale de la pantalla actual al login. Si otra pestana ingreso con otro usuario, se recarga.
watch(
  () => session.user?.username ?? null,
  (now, before) => {
    if (now && before && now !== before) {
      window.location.reload()
      return
    }
    if (now) return
    useSystem().reset()
    const here = router.currentRoute.value
    if (here.matched.length === 0 || here.meta.public) return
    router.replace({ path: '/login', query: here.fullPath !== '/cobros' ? { volver: here.fullPath } : undefined })
  },
)

app.use(router)
app.mount('#app')
