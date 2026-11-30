<script setup lang="ts">
// Insignia en pildora: degradado del color aclarado, punto y texto del color oscurecido.
import { computed } from 'vue'
import type { Tone } from '@/lib/labels'

const props = withDefaults(defineProps<{ tone?: Tone; text: string }>(), { tone: 'gris' })

const colors: Record<Tone, string> = {
  verde: 'var(--insignia-verde)',
  ambar: 'var(--insignia-ambar)',
  roja: 'var(--insignia-roja)',
  azul: 'var(--insignia-azul)',
  morada: 'var(--insignia-morada)',
  dorada: 'var(--insignia-dorada)',
  gris: 'var(--insignia-gris)',
}
const style = computed(() => ({ '--c': colors[props.tone] }))
</script>

<template>
  <span class="insignia" :style="style"><span class="punto" aria-hidden="true" />{{ text }}</span>
</template>

<style scoped>
.insignia {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 9px;
  border-radius: var(--r-pildora);
  background: linear-gradient(color-mix(in srgb, var(--c), #fff 92%), color-mix(in srgb, var(--c), #fff 84%));
  border: 1px solid color-mix(in srgb, var(--c), #fff 55%);
  box-shadow: 0 1px 2px color-mix(in srgb, var(--c) 22%, transparent);
  color: color-mix(in srgb, var(--c), #000 25%);
  font: 700 12px/1 var(--fuente);
  letter-spacing: 0.2px;
  white-space: nowrap;
  vertical-align: middle;
}

.punto {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--c);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--c) 20%, transparent);
}
</style>
