<script setup lang="ts">
// Modales de confirmacion y resultado. El icono de 90 px se dibuja solo: primero el circulo
// (400 ms) y despues el simbolo (400 ms). Verde = se hizo; naranja = confirmar; rojo = se
// elimino o fallo. El naranja no se cierra tocando afuera.
import { computed, nextTick, ref, watch } from 'vue'
import NxButton, { type ButtonTone } from './NxButton.vue'
import { closeDialog, dialogState } from '@/composables/useDialog'
import { holdBackdrop } from '@/composables/backdrop'

const color = computed(() =>
  dialogState.kind === 'success' ? '#198754' : dialogState.kind === 'confirm' ? '#FD7E14' : '#DC3545',
)
const confirmTone = computed<ButtonTone>(() =>
  dialogState.kind === 'success' ? 'verde' : dialogState.kind === 'error' ? 'rojo' : (dialogState.tone as ButtonTone),
)
const card = ref<HTMLElement | null>(null)

watch(
  () => dialogState.open,
  async (open, was) => {
    if (open !== !!was) holdBackdrop(open)
    if (open) {
      await nextTick()
      card.value?.querySelector<HTMLButtonElement>('.principal button, button.principal')?.focus()
    }
  },
)

function onKey(e: KeyboardEvent) {
  if (e.key === 'Escape') {
    // Que no llegue al document: ahi la ventana de abajo tambien escucha Escape.
    e.stopPropagation()
    closeDialog(false)
  }
}

function onVeil() {
  if (dialogState.kind !== 'confirm') closeDialog(false)
}
</script>

<template>
  <Teleport to="body">
    <Transition name="nx-dialogo" :duration="{ enter: 420, leave: 220 }">
      <div v-if="dialogState.open" class="velo" @mousedown.self="onVeil">
        <div
          ref="card"
          class="tarjeta-dialogo"
          role="alertdialog"
          aria-modal="true"
          :aria-label="dialogState.title"
          :style="{ '--c': color }"
          @keydown="onKey"
        >
          <svg class="icono" viewBox="0 0 90 90" aria-hidden="true">
            <circle class="circulo" cx="45" cy="45" r="40" />
            <path v-if="dialogState.kind === 'success'" class="trazo" d="M27 46 L40 59 L64 33" />
            <template v-else-if="dialogState.kind === 'error'">
              <path class="trazo" d="M31 31 L59 59" />
              <path class="trazo segundo" d="M59 31 L31 59" />
            </template>
            <template v-else>
              <path class="trazo" d="M34 34 C34 24 56 24 56 35 C56 44 45 44 45 53" />
              <circle class="punto" cx="45" cy="64" r="3.6" />
            </template>
          </svg>

          <h2 class="titulo">{{ dialogState.title }}</h2>
          <p v-if="dialogState.message" class="mensaje">{{ dialogState.message }}</p>

          <div class="botones">
            <NxButton v-if="dialogState.kind === 'confirm'" size="grande" @click="closeDialog(false)">
              {{ dialogState.cancelText }}
            </NxButton>
            <span class="principal">
              <NxButton :tone="confirmTone" size="grande" @click="closeDialog(true)">{{ dialogState.confirmText }}</NxButton>
            </span>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.velo {
  position: fixed;
  inset: 0;
  z-index: 200;
  display: grid;
  place-items: center;
  padding: 16px;
  background: var(--velo);
  backdrop-filter: blur(4px);
  -webkit-backdrop-filter: blur(4px);
}

.tarjeta-dialogo {
  width: min(340px, 100%);
  padding: 36px 24px 28px;
  border-radius: var(--r-ventana);
  background: linear-gradient(#ffffff, #f8f5f3);
  border: 1px solid var(--linea);
  box-shadow: var(--sombra-ventana);
  text-align: center;
  outline: none;
}

.icono {
  width: 90px;
  height: 90px;
  margin: 0 auto 18px;
  display: block;
  overflow: visible;
}

.circulo,
.trazo {
  fill: none;
  stroke: var(--c);
  stroke-width: 5;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.circulo {
  stroke-dasharray: 252;
  stroke-dashoffset: 252;
  animation: dibujar 0.4s var(--ease-dibujo) forwards;
  transform: rotate(-90deg);
  transform-origin: 45px 45px;
}

.trazo {
  stroke-dasharray: 80;
  stroke-dashoffset: 80;
  animation: dibujar 0.4s var(--ease-dibujo) 0.4s forwards;
}

.trazo.segundo {
  animation-delay: 0.55s;
}

.punto {
  fill: var(--c);
  opacity: 0;
  animation: aparecer 0.2s ease 0.7s forwards;
}

@keyframes dibujar {
  to { stroke-dashoffset: 0; }
}

@keyframes aparecer {
  to { opacity: 1; }
}

.titulo {
  font: 600 22px/1.25 var(--fuente);
  color: var(--c);
}

.mensaje {
  margin-top: 8px;
  font-size: 14.5px;
  line-height: 1.5;
  color: var(--tenue);
  overflow-wrap: anywhere;
}

.botones {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
  margin-top: 24px;
}

.nx-dialogo-enter-active { transition: opacity 0.2s ease; }
.nx-dialogo-leave-active { transition: opacity 0.18s ease; }
.nx-dialogo-enter-from,
.nx-dialogo-leave-to { opacity: 0; }
.nx-dialogo-enter-active .tarjeta-dialogo { transition: transform 0.4s var(--ease-out-back); }
.nx-dialogo-enter-from .tarjeta-dialogo { transform: translateY(24px) scale(0.9); }
.nx-dialogo-leave-active .tarjeta-dialogo { transition: transform 0.18s ease-in; }
.nx-dialogo-leave-to .tarjeta-dialogo { transform: translateY(16px); }
</style>
