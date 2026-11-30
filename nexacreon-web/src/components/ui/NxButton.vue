<script setup lang="ts">
// Boton tecla: degradado del color, brillo arriba, labio inferior que se aplasta al presionar.
import { computed, type Component } from 'vue'
import { vTooltip } from '@/composables/tooltip'

export type ButtonTone =
  | 'neutro' | 'primario' | 'azul' | 'verde' | 'rojo' | 'naranja' | 'celeste'
  | 'morado' | 'turquesa' | 'oscuro' | 'excel' | 'pdf' | 'dorado'

const props = withDefaults(
  defineProps<{
    tone?: ButtonTone
    size?: 'chico' | 'normal' | 'grande'
    icon?: Component
    /** Solo icono: el texto va al tooltip y a aria-label. */
    iconOnly?: boolean
    loading?: boolean
    loadingText?: string
    disabled?: boolean
    type?: 'button' | 'submit'
    tooltip?: string
    /** Texto para tooltip y lectores de pantalla en botones de solo icono. */
    label?: string
  }>(),
  { tone: 'neutro', size: 'normal', type: 'button', loadingText: 'Guardando...' },
)

defineSlots<{ default?: () => unknown }>()

const colors: Record<ButtonTone, string> = {
  neutro: '',
  primario: 'var(--tono-primario)',
  azul: 'var(--tono-azul)',
  verde: 'var(--tono-verde)',
  rojo: 'var(--tono-rojo)',
  naranja: 'var(--tono-naranja)',
  celeste: 'var(--tono-celeste)',
  morado: 'var(--tono-morado)',
  turquesa: 'var(--tono-turquesa)',
  oscuro: 'var(--tono-oscuro)',
  excel: 'var(--tono-excel)',
  pdf: 'var(--tono-pdf)',
  dorado: 'var(--dorado)',
}

const style = computed(() => (props.tone === 'neutro' ? {} : { '--c': colors[props.tone] }))
</script>

<template>
  <button
    v-tooltip="tooltip ?? (iconOnly ? label : undefined)"
    class="btn"
    :class="[`t-${size}`, tone === 'neutro' ? 'neutro' : 'color', { solo: iconOnly, cargando: loading }]"
    :style="style"
    :type="type"
    :disabled="disabled || loading"
    :aria-busy="loading || undefined"
    :aria-label="iconOnly ? label : undefined"
  >
    <span class="contenido">
      <component :is="icon" v-if="icon" class="icono" :size="size === 'chico' ? 14 : 16" :stroke-width="2.2" aria-hidden="true" />
      <span v-if="!iconOnly" class="texto">
        <template v-if="loading">{{ loadingText }}</template>
        <slot v-else />
      </span>
    </span>
  </button>
</template>

<style scoped>
.btn {
  --c: #2e7d4f;
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  height: 40px;
  padding: 0 18px;
  border-radius: var(--r-boton);
  font-weight: 700;
  font-size: 14px;
  letter-spacing: 0.1px;
  white-space: nowrap;
  cursor: pointer;
  user-select: none;
  transition: transform 0.14s var(--ease-out-cubic), box-shadow 0.14s var(--ease-out-cubic), filter 0.12s, background 0.12s;
}

.t-chico { height: 34px; padding: 0 12px; font-size: 13px; border-radius: var(--r-boton-chico); }
.t-grande { height: 46px; padding: 0 24px; font-size: 15px; }
.solo { padding: 0; width: 40px; }
.solo.t-chico { width: 34px; }
.solo.t-grande { width: 46px; }

.contenido {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  transition: transform 0.14s var(--ease-out-cubic);
}

/* ---- tecla de color */
.color {
  color: #fff;
  border: 1px solid color-mix(in srgb, var(--c), #000 30%);
  border-bottom: 3px solid color-mix(in srgb, var(--c), #000 32%);
  background:
    linear-gradient(rgba(255, 255, 255, 0.25), rgba(255, 255, 255, 0) 50%),
    linear-gradient(color-mix(in srgb, var(--c), #fff 22%), var(--c) 55%, color-mix(in srgb, var(--c), #000 10%));
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.45),
    0 2px 3px -1px color-mix(in srgb, var(--c) 36%, transparent),
    0 7px 14px -5px color-mix(in srgb, var(--c) 45%, transparent);
  text-shadow: 0 1px 0 rgba(0, 0, 0, 0.18);
}

.color:hover:not(:disabled) {
  transform: translateY(-2px);
  filter: brightness(1.06);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.45),
    0 3px 4px -1px color-mix(in srgb, var(--c) 36%, transparent),
    0 12px 22px -6px color-mix(in srgb, var(--c) 45%, transparent);
}

.color:active:not(:disabled) {
  transform: translateY(1px);
  border-bottom-width: 1px;
  background: linear-gradient(color-mix(in srgb, var(--c), #000 20%), color-mix(in srgb, var(--c), #000 6%));
  box-shadow: inset 0 3px 6px rgba(0, 0, 0, 0.4), 0 1px 2px color-mix(in srgb, var(--c) 31%, transparent);
}

/* ---- tecla neutra */
.neutro {
  color: var(--texto);
  border: 1px solid #c9bfba;
  border-bottom: 3px solid #cdc3be;
  background:
    linear-gradient(rgba(255, 255, 255, 0.6), rgba(255, 255, 255, 0) 50%),
    linear-gradient(#ffffff, #f4f0ed 55%, #e6dfdb);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.9),
    0 2px 3px -1px rgba(58, 13, 22, 0.18),
    0 7px 14px -5px rgba(58, 13, 22, 0.18);
}

.neutro:hover:not(:disabled) {
  transform: translateY(-2px);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.9), 0 3px 4px -1px rgba(58, 13, 22, 0.18),
    0 12px 22px -6px rgba(58, 13, 22, 0.2);
}

.neutro:active:not(:disabled) {
  transform: translateY(1px);
  border-bottom-width: 1px;
  background: var(--grad-presionado);
  box-shadow: inset 0 3px 6px rgba(58, 13, 22, 0.22);
}

.btn:active:not(:disabled) .contenido {
  transform: translateY(1px);
}

.btn:focus-visible {
  outline: none;
  box-shadow: var(--anillo-foco);
}

.btn:disabled {
  opacity: 0.5;
  box-shadow: none;
  transform: none;
  cursor: not-allowed;
}

/* Guardando: el boton pulsa suave y no se puede presionar (sin ruedita) */
.cargando {
  opacity: 0.85 !important;
  cursor: progress !important;
  animation: pulso 1.1s ease-in-out infinite;
}

@keyframes pulso {
  50% { filter: brightness(1.12); }
}

.icono {
  flex: none;
}
</style>
