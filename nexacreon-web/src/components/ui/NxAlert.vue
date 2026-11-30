<script setup lang="ts">
// Alerta dentro de un formulario: borde izquierdo del color, icono y texto oscurecido.
import { computed } from 'vue'
import { AlertTriangle, CheckCircle2, Info, XCircle } from 'lucide-vue-next'

const props = withDefaults(defineProps<{ tone?: 'error' | 'aviso' | 'info' | 'exito'; title?: string }>(), {
  tone: 'info',
})

const map = {
  error: { c: 'var(--error)', icon: XCircle },
  aviso: { c: 'var(--tono-naranja)', icon: AlertTriangle },
  info: { c: 'var(--tono-azul)', icon: Info },
  exito: { c: 'var(--tono-verde)', icon: CheckCircle2 },
}
const cfg = computed(() => map[props.tone])
</script>

<template>
  <div class="alerta" :style="{ '--c': cfg.c }" :role="tone === 'error' ? 'alert' : 'status'">
    <component :is="cfg.icon" :size="18" class="icono" aria-hidden="true" />
    <div class="cuerpo">
      <p v-if="title" class="titulo">{{ title }}</p>
      <div class="texto"><slot /></div>
    </div>
  </div>
</template>

<style scoped>
.alerta {
  display: flex;
  gap: 10px;
  padding: 11px 14px;
  border-radius: 12px;
  background: linear-gradient(color-mix(in srgb, var(--c), #fff 94%), color-mix(in srgb, var(--c), #fff 88%));
  border: 1px solid color-mix(in srgb, var(--c), #fff 65%);
  border-left: 4px solid var(--c);
  color: color-mix(in srgb, var(--c), #000 35%);
}

.icono {
  flex: none;
  margin-top: 1px;
  color: var(--c);
}

.titulo {
  font-weight: 700;
  margin-bottom: 2px;
}

.texto {
  font-size: 13.5px;
  line-height: 1.45;
}
</style>
