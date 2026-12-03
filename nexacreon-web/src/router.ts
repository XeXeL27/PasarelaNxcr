import { createRouter, createWebHistory } from 'vue-router'
import { useSession } from './stores/session'
import { useSystem } from './stores/system'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    public?: boolean
    admin?: boolean
  }
}

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: () => import('./views/LoginView.vue'), meta: { public: true, title: 'Ingresar' } },
    {
      path: '/',
      component: () => import('./components/layout/AppShell.vue'),
      children: [
        { path: '', redirect: '/cobros' },
        { path: 'cobros', component: () => import('./views/payments/PaymentsView.vue'), meta: { title: 'Cobros QR' } },
        { path: 'liquidaciones', component: () => import('./views/settlements/SettlementsView.vue'), meta: { title: 'Liquidaciones' } },
        { path: 'comercios', component: () => import('./views/merchants/MerchantsView.vue'), meta: { title: 'Comercios', admin: true } },
        { path: 'simulador', component: () => import('./views/SimulatorView.vue'), meta: { title: 'Simulador de cobros', admin: true } },
        { path: 'cuenta', component: () => import('./views/account/AccountView.vue'), meta: { title: 'Mi cuenta' } },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/cobros' },
  ],
})

// Toda pantalla que no sea publica exige sesion: escribir la URL no alcanza. Se revisa en cada cambio
// de pantalla (vencimiento e inactividad) y, la primera vez en la pestana, se confirma con el servidor.
router.beforeEach(async (to) => {
  const session = useSession()
  session.checkAlive()
  if (to.meta.public) {
    return session.loggedIn && to.path === '/login' ? '/cobros' : true
  }
  const toLogin = { path: '/login', query: to.fullPath !== '/cobros' ? { volver: to.fullPath } : undefined }
  if (!session.loggedIn) return toLogin
  if (!session.verified) {
    await session.verify()
    if (!session.loggedIn) return toLogin
  }
  const system = useSystem()
  if (!system.info) {
    try {
      await system.loadInfo()
      if (session.isAdmin) await system.loadMerchants()
    } catch {
      /* si la pasarela no responde, cada pantalla muestra su error */
    }
    if (!session.loggedIn) return toLogin
  }
  if (to.meta.admin && !session.isAdmin) return '/cobros'
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} | Nexacreon` : 'Nexacreon'
})
