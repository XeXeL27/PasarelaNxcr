<script setup lang="ts">
// Estructura del panel: menu lateral carmesi fijo de 260 px desde 1000 px de ancho (debajo es un
// cajon), con modo compacto de 76 px que se despliega encima al acercar el mouse. Barra superior
// fija; solo se desplaza el contenido. Tambien vigila la inactividad de la sesion.
import { computed, onBeforeUnmount, onMounted, ref, watch, type Component } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import {
  ChevronDown, CircleUserRound, FlaskConical, HandCoins, LogOut, Menu, PanelLeftClose,
  PanelLeftOpen, QrCode, RefreshCw, Store, Timer,
} from 'lucide-vue-next'
import logo from '@/assets/nexacreon-gato.webp'
import NxButton from '@/components/ui/NxButton.vue'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxBadge from '@/components/ui/NxBadge.vue'
import { useSession, IDLE_LIMIT_MS, IDLE_WARNING_MS } from '@/stores/session'
import { useSystem } from '@/stores/system'
import { dialog } from '@/composables/useDialog'
import { api } from '@/lib/api'
import { bankEnvironmentBadges, label } from '@/lib/labels'
import type { Settlement } from '@/lib/types'

const session = useSession()
const system = useSystem()
const route = useRoute()
const router = useRouter()

interface Item { to: string; label: string; icon: Component; count?: number }
interface Group { key: string; label: string; items: Item[] }

const pendingSettlements = ref(0)

const groups = computed<Group[]>(() => {
  const g: Group[] = [
    {
      key: 'operacion',
      label: 'Operacion',
      items: [
        { to: '/cobros', label: 'Cobros', icon: QrCode },
        { to: '/liquidaciones', label: 'Liquidaciones', icon: HandCoins, count: pendingSettlements.value || undefined },
      ],
    },
  ]
  if (session.isAdmin) {
    g.push({ key: 'admin', label: 'Administracion', items: [{ to: '/comercios', label: 'Comercios', icon: Store }] })
    if (system.info?.simulator) {
      g.push({ key: 'pruebas', label: 'Pruebas', items: [{ to: '/simulador', label: 'Simulador de cobros', icon: FlaskConical }] })
    }
  }
  g.push({ key: 'cuenta', label: 'Cuenta', items: [{ to: '/cuenta', label: session.isAdmin ? 'Mi cuenta' : 'Mi comercio', icon: CircleUserRound }] })
  return g
})

const openGroups = ref<Record<string, boolean>>({ operacion: true, admin: true, pruebas: true, cuenta: true })

// ---- menu: fijo, compacto o cajon
const wide = ref(window.innerWidth >= 1000)
const compact = ref(false)
const drawerOpen = ref(false)
const hoverExpand = ref(false)

function onResize() {
  wide.value = window.innerWidth >= 1000
  if (wide.value) drawerOpen.value = false
}

function toggleMenu() {
  if (wide.value) compact.value = !compact.value
  else drawerOpen.value = !drawerOpen.value
}

const showLabels = computed(() => !wide.value || !compact.value || hoverExpand.value)

watch(
  () => route.fullPath,
  () => (drawerOpen.value = false),
)

const title = computed(() => (route.meta.title as string) ?? 'Nexacreon')

// ---- sesion: cierre por inactividad con aviso
const warning = ref(false)
const remaining = ref(0)
let ticker: ReturnType<typeof setInterval> | null = null
let lastTouch = 0

function activity() {
  if (warning.value) return
  const now = Date.now()
  if (now - lastTouch > 5000) {
    lastTouch = now
    session.touch()
  }
}

async function tick() {
  if (!session.loggedIn) return
  const idle = Date.now() - session.lastActivity
  if (idle >= IDLE_LIMIT_MS) {
    warning.value = false
    session.logout('Su sesion se cerro despues de 2 horas sin actividad.')
    router.replace('/login')
    return
  }
  if (idle >= IDLE_LIMIT_MS - IDLE_WARNING_MS) {
    warning.value = true
    remaining.value = Math.max(0, Math.ceil((IDLE_LIMIT_MS - idle) / 1000))
    return
  }
  // Activo y el token vence pronto: renovarlo sin molestar
  if (idle < 5 * 60 * 1000 && session.tokenRemaining() < 30 * 60 * 1000) {
    try {
      await session.refresh()
    } catch {
      /* si falla, el siguiente 401 lleva al login */
    }
  }
}

const countdown = computed(() => {
  const m = Math.floor(remaining.value / 60)
  const s = remaining.value % 60
  return `${m}:${String(s).padStart(2, '0')}`
})

async function stayConnected() {
  try {
    await session.refresh()
    warning.value = false
  } catch {
    warning.value = false
    session.logout('La sesion ya habia vencido. Vuelva a ingresar.')
    router.replace('/login')
  }
}

async function logout() {
  warning.value = false
  if (!(await dialog.confirm({ title: 'Cerrar sesion', message: 'Va a salir del panel de Nexacreon.', confirmText: 'Cerrar sesion', tone: 'rojo' }))) return
  session.logout()
  system.reset()
  router.replace('/login')
}

async function loadCounters() {
  if (!session.isAdmin) return
  try {
    const list = await api.get<Settlement[]>('/api/panel/settlements')
    pendingSettlements.value = list.filter((s) => s.status === 'PENDING').length
  } catch {
    /* el contador es opcional */
  }
}

const events = ['mousemove', 'keydown', 'mousedown', 'scroll', 'touchstart'] as const

onMounted(() => {
  window.addEventListener('resize', onResize)
  events.forEach((e) => window.addEventListener(e, activity, { passive: true, capture: true }))
  ticker = setInterval(() => {
    if (warning.value) {
      remaining.value = Math.max(0, remaining.value - 1)
      if (remaining.value === 0) tick()
    } else {
      tick()
    }
  }, 1000)
  loadCounters()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  events.forEach((e) => window.removeEventListener(e, activity, { capture: true }))
  if (ticker) clearInterval(ticker)
})

watch(() => route.path, loadCounters)

const roleTone = computed(() => (session.isAdmin ? 'morada' : 'azul'))
</script>

<template>
  <div class="app" :class="{ wide, compact: wide && compact }">
    <!-- velo del cajon en pantallas angostas -->
    <Transition name="fundido">
      <div v-if="!wide && drawerOpen" class="velo-cajon" @click="drawerOpen = false" />
    </Transition>

    <aside
      class="menu"
      :class="{ abierto: drawerOpen, expandido: hoverExpand && compact && wide }"
      aria-label="Menu principal"
      @mouseenter="hoverExpand = true"
      @mouseleave="hoverExpand = false"
    >
      <div class="marca">
        <span class="logo"><img :src="logo" alt="Nexacreon" /></span>
        <Transition name="fundido">
          <div v-if="showLabels" class="marca-texto">
            <strong>NEXACREON</strong>
            <span>Pasarela de cobros QR</span>
          </div>
        </Transition>
      </div>

      <nav class="navegacion">
        <div v-for="g in groups" :key="g.key" class="grupo">
          <button
            v-if="showLabels"
            type="button"
            class="grupo-titulo"
            :aria-expanded="openGroups[g.key] !== false"
            @click="openGroups[g.key] = openGroups[g.key] === false"
          >
            <span>{{ g.label }}</span>
            <ChevronDown :size="15" class="flecha" :class="{ girada: openGroups[g.key] === false }" />
          </button>
          <Transition name="grupo">
            <ul v-show="openGroups[g.key] !== false || !showLabels" class="opciones">
              <li v-for="(it, i) in g.items" :key="it.to" :style="{ '--i': i }">
                <RouterLink :to="it.to" class="opcion" :title="showLabels ? undefined : it.label">
                  <component :is="it.icon" :size="19" :stroke-width="2.1" class="opcion-icono" />
                  <span v-if="showLabels" class="opcion-texto">{{ it.label }}</span>
                  <span v-if="it.count" class="contador" :class="{ flotante: !showLabels }">{{ it.count }}</span>
                </RouterLink>
              </li>
            </ul>
          </Transition>
        </div>
      </nav>

      <div class="usuario">
        <span class="avatar">{{ (session.user?.fullName ?? '?').slice(0, 1) }}</span>
        <div v-if="showLabels" class="usuario-texto">
          <strong>{{ session.user?.fullName }}</strong>
          <span>{{ session.isAdmin ? 'Administrador' : session.user?.merchantName }}</span>
        </div>
      </div>
    </aside>

    <div class="principal">
      <header class="barra">
        <button type="button" class="boton-menu" :aria-label="wide ? (compact ? 'Expandir menu' : 'Compactar menu') : 'Abrir menu'" @click="toggleMenu">
          <component :is="wide ? (compact ? PanelLeftOpen : PanelLeftClose) : Menu" :size="20" />
        </button>
        <h1 class="barra-titulo">{{ title }}</h1>
        <NxBadge v-if="system.info && system.info.bankEnvironment !== 'PROD'" class="ambiente" tone="ambar"
          :text="label(bankEnvironmentBadges, system.info.bankEnvironment)" />
        <NxBadge class="rol" :tone="roleTone" :text="session.isAdmin ? 'ADMIN' : 'COMERCIO'" />
        <NxButton :icon="LogOut" size="chico" tone="neutro" @click="logout">Salir</NxButton>
      </header>

      <main class="contenido">
        <RouterView v-slot="{ Component: View }">
          <Transition name="vista" mode="out-in">
            <component :is="View" :key="route.path" />
          </Transition>
        </RouterView>
      </main>
    </div>

    <NxWindow
      :open="warning"
      title="Su sesion esta por cerrarse"
      subtitle="Por seguridad, el panel se cierra tras 2 horas sin actividad"
      :icon="Timer"
      :width="420"
      persistent
      @close="stayConnected"
    >
      <div class="aviso-sesion">
        <p class="cuenta-regresiva cifra">{{ countdown }}</p>
        <p class="subtitulo">Si no hace nada, se cerrara la sesion automaticamente.</p>
      </div>
      <template #footer>
        <NxButton :icon="LogOut" @click="logout">Cerrar sesion</NxButton>
        <NxButton tone="verde" :icon="RefreshCw" @click="stayConnected">Seguir conectado</NxButton>
      </template>
    </NxWindow>
  </div>
</template>

<style scoped>
.app {
  display: flex;
  height: 100vh;
  height: 100dvh;
  overflow: hidden;
}

/* ---------------------------------------------------------------- menu lateral */
.menu {
  position: fixed;
  z-index: 60;
  inset: 0 auto 0 0;
  display: flex;
  flex-direction: column;
  width: var(--menu-ancho);
  background: var(--grad-menu);
  color: #fff;
  box-shadow: 6px 0 24px -10px rgba(20, 4, 8, 0.7);
  transform: translateX(-105%);
  transition: transform 0.28s var(--ease-out-cubic), width 0.24s var(--ease-out-cubic);
}

.menu.abierto {
  transform: none;
}

.wide .menu {
  position: relative;
  transform: none;
  flex: none;
}

.compact .menu {
  position: fixed;
  width: var(--menu-compacto);
}

/* compacto: al acercar el mouse se despliega ENCIMA del contenido (el contenido no se mueve) */
.compact .menu.expandido {
  width: var(--menu-ancho);
}

.compact .principal {
  margin-left: var(--menu-compacto);
}

.velo-cajon {
  position: fixed;
  inset: 0;
  z-index: 55;
  background: var(--velo);
}

.marca {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 18px 16px 16px;
  border-bottom: 1px solid rgba(197, 144, 40, 0.22);
  min-height: 82px;
}

.logo {
  flex: none;
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  border-radius: 50%;
  background: #120508;
  box-shadow: 0 0 0 2px var(--dorado), 0 6px 14px -4px rgba(0, 0, 0, 0.6);
}

.logo {
  overflow: hidden;
}

/* La imagen trae un borde difuminado: se agranda desde el centro para que el gato llene el
   circulo y quede centrado (con width mayor que el circulo, la grilla la pegaba a la izquierda). */
.logo img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transform: scale(1.26);
}

.marca-texto {
  display: flex;
  flex-direction: column;
  min-width: 0;
  white-space: nowrap;
}

.marca-texto strong {
  font: 800 18px/1.1 var(--fuente);
  letter-spacing: 1.5px;
}

.marca-texto span {
  font-size: 12px;
  opacity: 0.85;
}

.navegacion {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 10px 12px;
  scrollbar-color: rgba(255, 255, 255, 0.35) transparent;
}

.grupo + .grupo {
  margin-top: 6px;
}

.grupo-titulo {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 8px 8px 6px;
  border: 0;
  background: transparent;
  color: rgba(255, 255, 255, 0.72);
  font: 700 11.5px/1 var(--fuente);
  letter-spacing: 1px;
  text-transform: uppercase;
  cursor: pointer;
}

.flecha {
  transition: transform 0.22s var(--ease-out-cubic);
}

.flecha.girada {
  transform: rotate(-90deg);
}

.opciones {
  margin: 0;
  padding: 0;
  list-style: none;
}

.opciones li {
  animation: entra-opcion 0.3s var(--ease-out-cubic) both;
  animation-delay: calc(var(--i) * 45ms);
}

@keyframes entra-opcion {
  from {
    opacity: 0;
    transform: translateX(-8px);
  }
}

.opcion {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 2px 0;
  padding: 11px 12px;
  border: 2px solid transparent;
  border-radius: var(--r-pildora);
  color: #fff;
  font: 700 14.5px/1.2 var(--fuente);
  text-decoration: none;
  white-space: nowrap;
  transition: background 0.16s, color 0.16s, border-color 0.16s;
}

.compact .menu:not(.expandido) .opcion {
  justify-content: center;
  padding: 11px 0;
}

.opcion:hover {
  background: rgba(255, 255, 255, 0.08);
}

/* opcion activa: pildora blanca con borde dorado */
.opcion.router-link-active {
  background: linear-gradient(#8c1d2f, #641322);
  color: #fff;
  border-color: var(--dorado);
  box-shadow: 0 6px 14px -6px rgba(0, 0, 0, 0.45);
}

.opcion-icono {
  flex: none;
}

.opcion-texto {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}

.contador {
  display: inline-grid;
  place-items: center;
  min-width: 22px;
  height: 22px;
  padding: 0 7px;
  border-radius: var(--r-pildora);
  background: var(--dorado);
  color: var(--tinta);
  font: 800 12px/1 var(--fuente);
}

.contador.flotante {
  position: absolute;
  top: 2px;
  right: 6px;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  font-size: 10.5px;
}

.usuario {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 16px;
  border-top: 1px solid rgba(255, 255, 255, 0.16);
}

.avatar {
  flex: none;
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  border: 1px solid rgba(255, 255, 255, 0.4);
  font-weight: 800;
}

.usuario-texto {
  display: flex;
  flex-direction: column;
  min-width: 0;
  white-space: nowrap;
}

.usuario-texto strong {
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.usuario-texto span {
  font-size: 12px;
  opacity: 0.8;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* ---------------------------------------------------------------- barra y contenido */
.principal {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.barra {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
  height: var(--barra-alto);
  padding: 0 16px;
  background: var(--grad-barra);
  border-bottom: 1px solid var(--linea);
  box-shadow: var(--sombra-levantado);
  position: relative;
  z-index: 10;
}

.boton-menu {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border: 1px solid var(--linea);
  border-radius: 10px;
  background: var(--grad-levantado);
  box-shadow: var(--sombra-levantado);
  color: var(--primario);
  cursor: pointer;
}

.barra-titulo {
  flex: 1;
  min-width: 0;
  font: 700 18px/1.2 var(--fuente);
  color: var(--tinta);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.contenido {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 24px;
}

@media (max-width: 640px) {
  .contenido {
    padding: 16px;
  }

  .ambiente,
  .rol {
    display: none;
  }
}

.aviso-sesion {
  text-align: center;
  padding: 8px 0;
}

.cuenta-regresiva {
  font: 800 44px/1 var(--fuente);
  color: var(--tono-naranja);
  margin-bottom: 10px;
}

.fundido-enter-active,
.fundido-leave-active { transition: opacity 0.2s; }
.fundido-enter-from,
.fundido-leave-to { opacity: 0; }

.vista-enter-active { transition: opacity 0.2s ease, transform 0.24s var(--ease-out-cubic); }
.vista-leave-active { transition: opacity 0.12s ease; }
.vista-enter-from { opacity: 0; transform: translateY(8px); }
.vista-leave-to { opacity: 0; }

.grupo-enter-active,
.grupo-leave-active { transition: opacity 0.18s; }
.grupo-enter-from,
.grupo-leave-to { opacity: 0; }
</style>
