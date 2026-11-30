<script setup lang="ts">
// Carga global: el logo con un anillo que gira, sobre la pantalla oscurecida.
import logo from '@/assets/nexacreon-gato.webp'
import { loadingVisible } from '@/composables/useLoading'
</script>

<template>
  <Transition name="fundido">
    <div v-if="loadingVisible" class="carga" role="status" aria-live="polite">
      <div class="aro">
        <img :src="logo" alt="" />
      </div>
      <span class="visualmente-oculto">Cargando</span>
    </div>
  </Transition>
</template>

<style scoped>
.carga {
  position: fixed;
  inset: 0;
  z-index: 300;
  display: grid;
  place-items: center;
  background: rgba(36, 23, 27, 0.42);
  cursor: progress;
}

.aro {
  position: relative;
  display: grid;
  place-items: center;
  width: 108px;
  height: 108px;
  border-radius: 50%;
  overflow: visible;
  background: #120508;
  box-shadow: 0 0 0 2px var(--dorado), var(--sombra-ventana);
}

.aro::before {
  content: '';
  position: absolute;
  inset: -6px;
  border-radius: 50%;
  border: 4px solid rgba(255, 255, 255, 0.35);
  border-top-color: var(--primario-claro);
  border-right-color: var(--dorado);
  animation: girar 0.9s linear infinite;
}

img {
  width: 128px;
  height: 128px;
  max-width: none;
  object-fit: contain;
  clip-path: circle(42% at 50% 50%);
}

@keyframes girar {
  to { transform: rotate(360deg); }
}

.fundido-enter-active,
.fundido-leave-active { transition: opacity 0.18s ease; }
.fundido-enter-from,
.fundido-leave-to { opacity: 0; }
</style>
