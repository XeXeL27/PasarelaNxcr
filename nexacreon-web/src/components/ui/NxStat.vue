<script setup lang="ts">
// Tarjeta de cifra: etiqueta, valor grande y detalle.
import type { Component } from 'vue'

defineProps<{ label: string; value: string; detail?: string; icon?: Component; accent?: 'primario' | 'dorado' | 'naranja' | 'verde' }>()
</script>

<template>
  <div class="tarjeta stat" :class="accent ?? 'primario'">
    <span class="caja-icono chica"><component :is="icon" v-if="icon" :size="17" /></span>
    <div class="textos">
      <p class="etiqueta">{{ label }}</p>
      <p class="valor cifra">{{ value }}</p>
      <p v-if="detail" class="detalle">{{ detail }}</p>
    </div>
  </div>
</template>

<style scoped>
.stat {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  padding: 16px;
  min-width: 0;
  position: relative;
  overflow: hidden;
}

.stat::after {
  content: '';
  position: absolute;
  left: 0;
  top: 14px;
  bottom: 14px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--acento);
}

.primario { --acento: var(--primario); }
.dorado { --acento: var(--dorado); }
.naranja { --acento: var(--naranja-logo); }
.verde { --acento: var(--tono-verde); }

.caja-icono {
  color: var(--acento);
}

.textos {
  min-width: 0;
}

.valor {
  margin-top: 2px;
  font: 800 21px/1.2 var(--fuente);
  color: var(--tinta);
  overflow-wrap: anywhere;
}

.detalle {
  margin-top: 3px;
  font-size: 12.5px;
  color: var(--tenue);
}
</style>
