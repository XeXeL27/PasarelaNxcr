<script lang="ts">
import { dialogState } from '@/composables/useDialog'
import { holdBackdrop } from '@/composables/backdrop'

// Pila de ventanas abiertas: Escape cierra solo la de mas arriba, aunque el foco no este dentro
// (por ejemplo despues de que el boton que tenia el foco desaparece). Si hay un modal de
// confirmacion abierto, Escape es de el.
const stack: (() => void)[] = []
if (typeof document !== 'undefined') {
  document.addEventListener('keydown', (e) => {
    if (e.key !== 'Escape' || !stack.length || dialogState.open) return
    e.preventDefault()
    stack[stack.length - 1]!()
  })
}
</script>

<script setup lang="ts">
// Ventana (modal): velo con desenfoque, entra subiendo con un pequeno rebote y sale sin rebote.
// Cabecera con cuadrito de icono, titulo, subtitulo y X; las acciones del registro van debajo
// del titulo y bajan de linea si no entran. Cuerpo blanco con scroll vertical y pie con botones.
import { nextTick, onBeforeUnmount, ref, watch, type Component } from 'vue'
import { X } from 'lucide-vue-next'
import NxAlert from './NxAlert.vue'

const props = withDefaults(
  defineProps<{
    open: boolean
    title: string
    subtitle?: string
    icon?: Component
    width?: number
    /** No se cierra con Escape ni tocando afuera. */
    persistent?: boolean
    /** Antes de cerrar (por ejemplo, para preguntar si se descartan cambios). */
    beforeClose?: () => boolean | Promise<boolean>
    /** Error del servidor: va arriba del cuerpo en una alerta roja. */
    serverError?: string | null
  }>(),
  { width: 560 },
)

const emit = defineEmits<{ close: [] }>()
const slots = defineSlots<{ default?: () => unknown; actions?: () => unknown; footer?: () => unknown }>()

const panel = ref<HTMLElement | null>(null)
const body = ref<HTMLElement | null>(null)
let locked = false

function onEscape() {
  if (!props.persistent) requestClose()
}

function lock(on: boolean) {
  if (on === locked) return
  locked = on
  if (on) stack.push(onEscape)
  else stack.splice(stack.indexOf(onEscape), 1)
  holdBackdrop(on)
}

async function requestClose() {
  if (props.beforeClose && !(await props.beforeClose())) return
  emit('close')
}

function onVeil() {
  if (!props.persistent) requestClose()
}

watch(
  () => props.open,
  async (open) => {
    lock(open)
    if (open) {
      await nextTick()
      panel.value?.focus()
    }
  },
  { immediate: true },
)

watch(
  () => props.serverError,
  (e) => {
    if (e) body.value?.scrollTo({ top: 0, behavior: 'smooth' })
  },
)

onBeforeUnmount(() => lock(false))
</script>

<template>
  <Teleport to="body">
    <Transition name="nx-modal" :duration="{ enter: 380, leave: 240 }">
      <div v-if="open" class="nx-velo" @mousedown.self="onVeil">
        <section
            ref="panel"
            class="ventana"
            role="dialog"
            aria-modal="true"
            :aria-label="title"
            tabindex="-1"
            :style="{ '--ancho': `${width}px` }"
          >
            <header class="cabecera">
              <div class="fila-titulo">
                <span v-if="icon" class="caja-icono chica"><component :is="icon" :size="17" :stroke-width="2.2" /></span>
                <div class="textos">
                  <h2 class="titulo">{{ title }}</h2>
                  <p v-if="subtitle" class="subtitulo">{{ subtitle }}</p>
                </div>
                <button type="button" class="cerrar" aria-label="Cerrar" @click="requestClose"><X :size="18" /></button>
              </div>
              <div v-if="slots.actions" class="acciones"><slot name="actions" /></div>
            </header>

            <div ref="body" class="cuerpo">
              <NxAlert v-if="serverError" tone="error" class="error-servidor">{{ serverError }}</NxAlert>
              <slot />
            </div>

            <footer v-if="slots.footer" class="pie"><slot name="footer" /></footer>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.nx-velo {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: grid;
  place-items: center;
  padding: 24px 16px;
  background: var(--velo);
  backdrop-filter: blur(4px);
  -webkit-backdrop-filter: blur(4px);
}

.ventana {
  display: flex;
  flex-direction: column;
  width: min(var(--ancho), 100%);
  max-height: 90vh;
  max-height: 90dvh;
  overflow: hidden;
  background: linear-gradient(#faf8f7, #f8f5f3);
  border: 1px solid var(--linea);
  border-radius: var(--r-ventana);
  box-shadow: var(--sombra-ventana);
  outline: none;
}

.cabecera {
  flex: none;
  padding: 14px 16px 12px 18px;
  background: var(--grad-cabecera-ventana);
  border-bottom: 1px solid var(--linea);
  box-shadow: 0 2px 6px -3px var(--sombra);
  position: relative;
  z-index: 1;
}

.fila-titulo {
  display: flex;
  align-items: center;
  gap: 12px;
}

.textos {
  flex: 1;
  min-width: 0;
}

.titulo {
  font: var(--t-titulo-ventana);
  color: var(--tinta);
  overflow-wrap: anywhere;
}

.cerrar {
  flex: none;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: var(--tenue);
  cursor: pointer;
  transition: background 0.12s, color 0.12s;
}

.cerrar:hover {
  background: rgba(58, 13, 22, 0.06);
  color: var(--texto);
}

.acciones {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.cuerpo {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 20px;
  background: #fff;
}

.error-servidor {
  margin-bottom: 16px;
}

.pie {
  flex: none;
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 10px;
  padding: 14px 18px;
  background: var(--grad-pie-ventana);
  border-top: 1px solid var(--linea);
}

@media (max-width: 599px) {
  .nx-velo {
    padding: 0;
  }

  .ventana {
    width: 100%;
    height: 100%;
    max-height: none;
    border-radius: 0;
  }
}

/* ---- animaciones: entra subiendo y creciendo con rebote; sale bajando sin rebote */
.nx-modal-enter-active { transition: opacity 0.22s ease; }
.nx-modal-leave-active { transition: opacity 0.2s ease 0.04s; }
.nx-modal-enter-from,
.nx-modal-leave-to { opacity: 0; }

.nx-modal-enter-active .ventana { transition: transform 0.36s var(--ease-out-back), opacity 0.24s ease; }
.nx-modal-leave-active .ventana { transition: transform 0.2s ease-in, opacity 0.2s ease-in; }
.nx-modal-enter-from .ventana { transform: translateY(28px) scale(0.9); opacity: 0; }
.nx-modal-leave-to .ventana { transform: translateY(24px); opacity: 0; }
</style>
