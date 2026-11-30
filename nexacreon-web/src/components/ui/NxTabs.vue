<script setup lang="ts">
// Pestanas del expediente. Cada pestana conserva su estado al cambiar (se usa v-show).
import type { Component } from 'vue'

defineProps<{ tabs: { key: string; label: string; icon?: Component; dot?: boolean }[]; modelValue: string }>()
const emit = defineEmits<{ 'update:modelValue': [key: string] }>()
</script>

<template>
  <div class="pestanas" role="tablist">
    <button
      v-for="t in tabs"
      :key="t.key"
      type="button"
      role="tab"
      :aria-selected="t.key === modelValue"
      class="pestana"
      :class="{ activa: t.key === modelValue }"
      @click="emit('update:modelValue', t.key)"
    >
      <component :is="t.icon" v-if="t.icon" :size="15" aria-hidden="true" />
      {{ t.label }}
      <span v-if="t.dot" class="aviso" aria-label="requiere atencion" />
    </button>
  </div>
</template>

<style scoped>
.pestanas {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 4px;
  margin-bottom: 18px;
  border-radius: 12px;
  background: var(--panel-hundido);
  box-shadow: inset 0 2px 4px var(--sombra-suave);
}

.pestana {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 7px;
  flex: 1 1 auto;
  justify-content: center;
  height: 36px;
  padding: 0 14px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: transparent;
  color: var(--tenue);
  font-weight: 600;
  font-size: 13.5px;
  cursor: pointer;
  transition: background 0.18s, color 0.18s, box-shadow 0.18s;
}

.pestana:hover {
  color: var(--texto);
}

.pestana.activa {
  background: var(--grad-levantado);
  border-color: var(--linea);
  color: var(--primario);
  box-shadow: var(--sombra-levantado);
}

.aviso {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--tono-naranja);
}
</style>
