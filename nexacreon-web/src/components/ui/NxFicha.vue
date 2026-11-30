<script setup lang="ts">
// Ficha: grilla de datos que en modo VISTA se lee como texto limpio y en modo EDICION cada
// dato se transforma en un hueco. 3 columnas desde 640 px, 2 desde 400 y 1 por debajo.
import { provide, toRef } from 'vue'
import { fichaKey } from './ficha'

const props = withDefaults(defineProps<{ editing?: boolean }>(), { editing: false })
provide(fichaKey, { editing: toRef(props, 'editing') })
</script>

<template>
  <div class="ficha">
    <div class="grilla"><slot /></div>
  </div>
</template>

<style scoped>
.ficha {
  container-type: inline-size;
}

.grilla {
  display: grid;
  grid-template-columns: 1fr;
  gap: 14px 16px;
}

@container (min-width: 400px) {
  .grilla { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@container (min-width: 640px) {
  .grilla { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}
</style>
