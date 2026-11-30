<script setup lang="ts">
// Cabecera de pantalla: cuadrito de icono levantado, titulo y a la derecha la accion principal.
import type { Component } from 'vue'

defineProps<{ title: string; subtitle?: string; icon?: Component }>()
</script>

<template>
  <header class="cabecera-pantalla">
    <span class="caja-icono"><component :is="icon" v-if="icon" :size="18" :stroke-width="2.2" /></span>
    <div class="textos">
      <h1 class="titulo-pantalla">{{ title }}</h1>
      <p v-if="subtitle" class="subtitulo">{{ subtitle }}</p>
    </div>
    <div class="acciones"><slot /></div>
  </header>
</template>

<style scoped>
.cabecera-pantalla {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 14px;
}

.textos {
  flex: 1 1 200px;
  min-width: 0;
}

.acciones {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
</style>
