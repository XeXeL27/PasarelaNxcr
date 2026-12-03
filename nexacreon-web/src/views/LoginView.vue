<script setup lang="ts">
// Ingreso al panel. Presentacion: el gato se genera al centro, se desplaza (izquierda en
// escritorio, arriba en celular) y aparece el formulario; el gato queda a la vista. La animacion
// completa se ve una vez por pestana; despues (por ejemplo al cerrar sesion) es corta. Tocar la
// pantalla o una tecla la salta. Con "reducir movimiento" se muestra todo quieto.
// Tambien muestra por que se cerro la sesion anterior (inactividad o vencimiento).
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { LogIn } from 'lucide-vue-next'
import CatGenesis from '@/components/brand/CatGenesis.vue'
import PixelField from '@/components/brand/PixelField.vue'
import NxField from '@/components/ui/NxField.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import { useSession } from '@/stores/session'
import { useSystem } from '@/stores/system'
import { ApiError } from '@/lib/api'
import { filters, v, validate } from '@/lib/rules'

const session = useSession()
const system = useSystem()
const router = useRouter()
const route = useRoute()

const form = reactive({ username: '', password: '' })
const errors = ref<Record<string, string>>({})
const serverError = ref<string | null>(null)
const busy = ref(false)
const notice = ref(session.closedReason)

/** Solo se vuelve a rutas del propio panel ("/cobros"), nunca a "//otro-sitio" ni "/\otro-sitio". */
function isLocalPath(path: string) {
  return path.startsWith('/') && !path.startsWith('//') && !path.startsWith('/\\')
}

async function submit() {
  serverError.value = null
  notice.value = null
  errors.value = validate(form, {
    username: [v.required('Ingrese su usuario')],
    password: [v.required('Ingrese su contrasena')],
  })
  if (Object.keys(errors.value).length) return
  busy.value = true
  try {
    await session.login(form.username, form.password)
    system.reset()
    const back = typeof route.query.volver === 'string' && isLocalPath(route.query.volver) ? route.query.volver : '/cobros'
    router.replace(back)
  } catch (e) {
    serverError.value = e instanceof ApiError ? e.message : 'No se pudo ingresar'
    form.password = ''
  } finally {
    busy.value = false
  }
}

// ---- presentacion
type Phase = 'medir' | 'genera' | 'mueve' | 'listo'
const INTRO_KEY = 'nexacreon.intro'
const phase = ref<Phase>('medir')
const scene = ref<HTMLElement | null>(null)
const genesis = ref<InstanceType<typeof CatGenesis> | null>(null)
const offset = ref({ x: 0, y: 0 })
const quick = ref(false)
const still = ref(false)
const userField = ref<HTMLElement | null>(null)
let timers: ReturnType<typeof setTimeout>[] = []

function seenIntro() {
  try {
    return sessionStorage.getItem(INTRO_KEY) === '1'
  } catch {
    return false
  }
}

function markIntro() {
  try {
    sessionStorage.setItem(INTRO_KEY, '1')
  } catch {
    /* sin almacenamiento: se vuelve a ver la presentacion, no pasa nada */
  }
}

onMounted(async () => {
  still.value = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  quick.value = seenIntro()
  if (still.value || quick.value) {
    phase.value = 'listo'
    return
  }
  // Se mide donde termina el gato y se lo lleva al centro de la pantalla para empezar ahi.
  await nextTick()
  const r = scene.value?.getBoundingClientRect()
  if (r) offset.value = { x: window.innerWidth / 2 - (r.left + r.width / 2), y: window.innerHeight / 2 - (r.top + r.height / 2) }
  phase.value = 'genera'
  window.addEventListener('pointerdown', skip, { once: true })
  window.addEventListener('keydown', skip, { once: true })
})

function onGenerated() {
  if (phase.value !== 'genera') return
  timers.push(setTimeout(move, 650)) // deja ver el aro dorado terminar de dibujarse
}

function move() {
  if (phase.value !== 'genera') return
  phase.value = 'mueve'
  markIntro()
  timers.push(setTimeout(ready, 1700)) // hasta que termina de entrar el formulario (en celular entra mas tarde)
}

function ready() {
  phase.value = 'listo'
  removeSkip()
  // En escritorio el cursor queda en el usuario; en celular no, para no abrir el teclado.
  if (window.matchMedia('(min-width: 900px)').matches) userField.value?.querySelector('input')?.focus()
}

function skip() {
  if (phase.value !== 'genera') return
  genesis.value?.finish()
  move()
}

function removeSkip() {
  window.removeEventListener('pointerdown', skip)
  window.removeEventListener('keydown', skip)
}

onBeforeUnmount(() => {
  timers.forEach(clearTimeout)
  removeSkip()
})
</script>

<template>
  <div class="pantalla" :class="[`fase-${phase}`, { rapida: quick, quieta: still }]">
    <div class="fondo" aria-hidden="true" />
    <PixelField />

    <section
      ref="scene"
      class="escena"
      :style="{ '--dx': `${offset.x}px`, '--dy': `${offset.y}px` }"
      aria-label="Nexacreon, pasarela de cobros QR"
    >
      <div class="emblema">
        <div class="flota">
          <svg class="aro" viewBox="0 0 100 100" aria-hidden="true">
            <circle class="aro-oro" cx="50" cy="50" r="48.6" pathLength="100" />
            <circle class="aro-rojo" cx="50" cy="50" r="46.4" pathLength="100" />
          </svg>
          <div class="gato">
            <CatGenesis ref="genesis" :instant="still" :duration="quick ? 700 : 1500" @done="onGenerated" />
          </div>
        </div>
      </div>
      <div class="marca">
        <h1>NEXACREON</h1>
        <p>Pasarela de cobros QR</p>
      </div>
    </section>

    <section class="acceso" :inert="phase === 'medir' || phase === 'genera'">
      <main class="tarjeta caja">
        <header class="caja-cabecera">
          <h2>Ingresar al panel</h2>
          <p>Administradores y comercios asociados</p>
        </header>
        <form class="formulario" novalidate @submit.prevent="submit">
          <NxAlert v-if="notice" tone="aviso">{{ notice }}</NxAlert>
          <NxAlert v-if="serverError" tone="error">{{ serverError }}</NxAlert>
          <div ref="userField">
            <NxField
              v-model="form.username"
              label="Usuario"
              :filter="filters.username"
              :error="errors.username"
              :maxlength="50"
              autocomplete="username"
            />
          </div>
          <NxField v-model="form.password" label="Contrasena" type="password" :error="errors.password" :maxlength="72" autocomplete="current-password" />
          <NxButton type="submit" tone="primario" size="grande" :icon="LogIn" :loading="busy" loading-text="Ingresando..." class="entrar">
            Ingresar
          </NxButton>
        </form>
      </main>
      <p class="pie">Nexacreon &middot; pagos QR para comercios de Bolivia</p>
    </section>
  </div>
</template>

<style scoped>
/* ---------- estructura: dos columnas desde 900 px, una columna debajo */
.pantalla {
  --fondo-login: #120508;
  --crema: #f3e6d8;
  --gato: min(40vw, 62vh, 460px);
  position: relative;
  min-height: 100%;
  min-height: 100dvh;
  display: grid;
  grid-template-columns: 1fr 1fr;
  align-items: center;
  justify-items: center;
  gap: 24px;
  padding: 32px clamp(16px, 4vw, 56px);
  overflow: hidden;
  background: var(--fondo-login);
  color: var(--crema);
}

.fondo {
  position: absolute;
  inset: 0;
  background:
    radial-gradient(60% 70% at 28% 50%, rgba(92, 20, 32, 0.55), transparent 70%),
    radial-gradient(40% 50% at 78% 50%, rgba(61, 13, 22, 0.45), transparent 70%),
    var(--fondo-login);
}

.escena,
.acceso {
  position: relative;
  z-index: 1;
}

/* ---------- gato */
.escena {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 18px;
}

.emblema {
  width: var(--gato);
  aspect-ratio: 1;
}

.flota {
  position: relative;
  width: 100%;
  height: 100%;
}

.gato {
  position: absolute;
  inset: 4.5%;
  border-radius: 50%;
}

.aro {
  position: absolute;
  inset: 0;
  overflow: visible;
  transform: rotate(-90deg);
}

.aro circle {
  fill: none;
}

.aro-oro {
  stroke: #c59028;
  stroke-width: 0.9;
  filter: drop-shadow(0 0 1.6px rgba(197, 144, 40, 0.55));
}

.aro-rojo {
  stroke: #a72b40;
  stroke-width: 0.35;
  opacity: 0.85;
}

.marca {
  text-align: center;
}

h1 {
  font: 800 clamp(24px, 3.2vw, 38px)/1.05 var(--fuente);
  letter-spacing: 0.32em;
  margin-right: -0.32em; /* compensa el espaciado de la ultima letra para que quede centrado */
  color: var(--crema);
  text-shadow: 0 2px 14px rgba(0, 0, 0, 0.6);
}

.marca p {
  margin-top: 8px;
  font: 500 clamp(12.5px, 1.2vw, 14.5px)/1.3 var(--fuente);
  letter-spacing: 0.18em;
  text-transform: uppercase;
  color: #d9b56a;
}

/* ---------- formulario */
.acceso {
  width: min(420px, 100%);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
}

.caja {
  width: 100%;
  padding: 28px 26px 26px;
  border-radius: var(--r-ventana);
  border-color: rgba(197, 144, 40, 0.35);
  box-shadow: 0 0 0 1px rgba(0, 0, 0, 0.4), 0 30px 70px -20px rgba(0, 0, 0, 0.85), 0 0 60px -30px rgba(167, 43, 64, 0.6);
  color: var(--texto);
}

.caja-cabecera {
  margin-bottom: 20px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--linea-suave);
}

.caja-cabecera h2 {
  font: 800 21px/1.2 var(--fuente);
  color: var(--tinta);
}

.caja-cabecera p {
  margin-top: 4px;
  color: var(--tenue);
  font-size: 13.5px;
}

.formulario {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.entrar {
  margin-top: 6px;
  width: 100%;
}

.pie {
  color: rgba(243, 230, 216, 0.62);
  font-size: 12.5px;
  text-align: center;
}

/* ---------- animacion */
/* 1. genera: el gato al centro y un poco mas grande; el aro se dibuja; el formulario oculto */
.fase-medir .escena,
.fase-medir .acceso {
  visibility: hidden;
}

.fase-genera .escena {
  transform: translate(var(--dx), var(--dy)) scale(1.12);
}

.fase-genera .aro circle {
  /* El trazo solo existe mientras se dibuja: despues el aro queda entero, sin costura arriba. */
  stroke-dasharray: 100 0.001;
  animation: dibujar-aro 1.25s var(--ease-dibujo) 0.45s both;
}

.fase-genera .aro-rojo {
  animation-delay: 0.65s;
}

.fase-genera .marca {
  animation: subir 0.6s var(--ease-out-cubic) 1.15s both;
}

.fase-genera .acceso {
  opacity: 0;
  transform: translateX(40px);
}

/* 2. mueve: el gato vuelve a su lugar y entra el formulario */
.fase-mueve .escena {
  transition: transform 1s cubic-bezier(0.65, 0, 0.35, 1);
}

.fase-mueve .acceso {
  animation: entrar-derecha 0.75s var(--ease-out-cubic) 0.35s both;
}

/* 3. listo: el gato respira y el aro brilla despacio */
.fase-listo .flota {
  animation: flotar 6s ease-in-out infinite;
}

.fase-listo .aro-oro {
  animation: brillo 4.5s ease-in-out infinite;
}

/* Entrada corta (segunda vez en la pestana) */
.rapida.fase-listo .acceso {
  animation: aparecer 0.45s var(--ease-out-cubic) both;
}

.rapida.fase-listo .marca {
  animation: aparecer 0.45s var(--ease-out-cubic) both;
}

.quieta *,
.quieta *::before,
.quieta *::after {
  animation: none !important;
  transition: none !important;
}

@keyframes dibujar-aro {
  from { stroke-dasharray: 0 100; }
  to { stroke-dasharray: 100 0.001; }
}

@keyframes subir {
  from { opacity: 0; transform: translateY(10px); }
}

@keyframes entrar-derecha {
  from { opacity: 0; transform: translateX(40px); }
}

@keyframes aparecer {
  from { opacity: 0; transform: translateY(8px); }
}

@keyframes flotar {
  0%, 100% { transform: translateY(0); }
  50% { transform: translateY(-6px); }
}

@keyframes brillo {
  0%, 100% { filter: drop-shadow(0 0 1.2px rgba(197, 144, 40, 0.4)); }
  50% { filter: drop-shadow(0 0 3.5px rgba(233, 196, 111, 0.85)); }
}

/* ---------- una columna: tablet vertical y celular */
@media (max-width: 899px) {
  .pantalla {
    --gato: min(52vw, 30vh, 250px);
    grid-template-columns: 1fr;
    align-content: center;
    gap: 22px;
    padding: 28px 16px;
    overflow-y: auto;
  }

  .escena {
    gap: 12px;
  }

  .fase-genera .escena {
    transform: translate(var(--dx), var(--dy)) scale(1.35);
  }

  .fase-genera .acceso {
    transform: translateY(40px);
  }

  /* En una columna el formulario ocupa el lugar por donde pasa el gato: entra recien cuando
     el gato ya subio, para que nunca se crucen el texto y la tarjeta. */
  .fase-mueve .acceso {
    animation-name: entrar-abajo;
    animation-delay: 0.8s;
  }

  .caja {
    padding: 22px 18px 20px;
  }

  .caja-cabecera {
    margin-bottom: 16px;
  }
}

/* Celulares bajos: el gato mas chico para que el formulario entre en la pantalla */
@media (max-width: 899px) and (max-height: 720px) and (orientation: portrait) {
  .pantalla {
    --gato: min(46vw, 24vh, 200px);
    gap: 16px;
    padding-top: 20px;
  }
}

@keyframes entrar-abajo {
  from { opacity: 0; transform: translateY(40px); }
}

/* Celular acostado o pantallas muy bajas: gato chico al costado */
@media (max-width: 899px) and (max-height: 520px) and (orientation: landscape) {
  .pantalla {
    --gato: min(34vh, 150px);
    grid-template-columns: auto 1fr;
    align-content: start;
  }

  .marca p {
    display: none;
  }
}
</style>
