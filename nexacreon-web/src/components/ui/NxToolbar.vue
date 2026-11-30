<script setup lang="ts">
// Barra de herramientas del listado: buscador, Filtros (panel hundido con "Limpiar filtros"),
// Ordenar y exportar Excel | CSV | PDF agrupados.
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ArrowDownUp, Check, FileSpreadsheet, FileText, Search, SlidersHorizontal, Sheet, X } from 'lucide-vue-next'
import NxButton from './NxButton.vue'
import type { SortOption } from '@/composables/useListing'

defineProps<{
  search: string
  sort: string
  sortOptions: SortOption[]
  /** Cantidad de filtros activos (se muestra en el boton). */
  activeFilters?: number
  exporting?: boolean
  placeholder?: string
}>()

const emit = defineEmits<{
  'update:search': [v: string]
  'update:sort': [v: string]
  clearFilters: []
  export: [kind: 'excel' | 'csv' | 'pdf']
}>()

const slots = defineSlots<{ filters?: () => unknown }>()
const showFilters = ref(false)
const showSort = ref(false)
const sortRoot = ref<HTMLElement | null>(null)

function pickSort(v: string) {
  emit('update:sort', v)
  showSort.value = false
}

function onDoc(e: MouseEvent) {
  if (showSort.value && sortRoot.value && !sortRoot.value.contains(e.target as Node)) showSort.value = false
}

onMounted(() => document.addEventListener('mousedown', onDoc))
onBeforeUnmount(() => document.removeEventListener('mousedown', onDoc))

</script>

<template>
  <div class="barra-herramientas">
    <div class="fila">
      <label class="buscador">
        <Search :size="17" class="lupa" aria-hidden="true" />
        <span class="visualmente-oculto">Buscar</span>
        <input
          :value="search"
          type="search"
          :placeholder="placeholder ?? 'Buscar...'"
          @input="emit('update:search', ($event.target as HTMLInputElement).value)"
        />
        <button v-if="search" type="button" class="limpiar" aria-label="Limpiar busqueda" @click="emit('update:search', '')">
          <X :size="15" />
        </button>
      </label>

      <div class="grupo">
        <NxButton v-if="slots.filters" :icon="SlidersHorizontal" :aria-expanded="showFilters" @click="showFilters = !showFilters">
          Filtros<span v-if="activeFilters" class="contador">{{ activeFilters }}</span>
        </NxButton>

        <div ref="sortRoot" class="menu-raiz">
          <NxButton :icon="ArrowDownUp" :aria-expanded="showSort" aria-haspopup="listbox" @click="showSort = !showSort">
            Ordenar
          </NxButton>
          <Transition name="menu">
            <ul v-if="showSort" class="menu" role="listbox" aria-label="Ordenar">
              <li v-for="o in sortOptions" :key="o.value">
                <button type="button" role="option" :aria-selected="o.value === sort" :class="{ activo: o.value === sort }" @click="pickSort(o.value)">
                  <Check v-if="o.value === sort" :size="15" /><span>{{ o.label }}</span>
                </button>
              </li>
            </ul>
          </Transition>
        </div>

        <div class="exportar" role="group" aria-label="Exportar">
          <NxButton tone="excel" :icon="FileSpreadsheet" :disabled="exporting" @click="emit('export', 'excel')">Excel</NxButton>
          <NxButton tone="neutro" :icon="Sheet" :disabled="exporting" @click="emit('export', 'csv')">CSV</NxButton>
          <NxButton tone="pdf" :icon="FileText" :disabled="exporting" @click="emit('export', 'pdf')">PDF</NxButton>
        </div>
      </div>
    </div>

    <Transition name="filtros">
      <div v-if="showFilters && slots.filters" class="panel-hundido panel-filtros">
        <div class="campos-filtro"><slot name="filters" /></div>
        <div class="acciones-filtro">
          <NxButton tone="rojo" size="chico" :icon="X" :disabled="!activeFilters" @click="emit('clearFilters')">Limpiar filtros</NxButton>
        </div>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.barra-herramientas {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.fila {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.buscador {
  position: relative;
  flex: 1 1 240px;
  display: flex;
  align-items: center;
  min-width: 0;
  height: 40px;
  background: var(--grad-hundido);
  border: 1px solid var(--linea);
  border-radius: var(--r-campo);
  box-shadow: var(--sombra-hundido);
  transition: border-color 0.15s, box-shadow 0.15s, background 0.15s;
}

.buscador:focus-within {
  background: #fff;
  border-color: var(--foco);
  box-shadow: inset 0 2px 4px var(--sombra-suave), var(--anillo-foco);
}

.lupa {
  margin-left: 12px;
  color: var(--tenue);
  flex: none;
}

.buscador input {
  flex: 1;
  min-width: 0;
  height: 100%;
  padding: 0 10px;
  border: 0;
  outline: none;
  background: transparent;
  font: var(--t-valor);
}

.buscador input::-webkit-search-cancel-button {
  display: none;
}

.limpiar {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  margin-right: 5px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--tenue);
  cursor: pointer;
}

.grupo {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.contador {
  display: inline-grid;
  place-items: center;
  min-width: 20px;
  height: 20px;
  margin-left: 6px;
  padding: 0 6px;
  border-radius: var(--r-pildora);
  background: var(--primario);
  color: #fff;
  font-size: 11.5px;
}

.menu-raiz {
  position: relative;
}

.menu {
  position: absolute;
  z-index: 20;
  top: calc(100% + 6px);
  right: 0;
  min-width: 260px;
  max-height: 320px;
  overflow-y: auto;
  margin: 0;
  padding: 6px;
  list-style: none;
  background: #fff;
  border: 1px solid var(--linea);
  border-radius: var(--r-menu);
  box-shadow: 0 12px 28px -8px rgba(58, 13, 22, 0.4);
}

.menu button {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 9px 10px 9px 30px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  text-align: left;
  font-size: 13.5px;
  cursor: pointer;
}

.menu button.activo {
  padding-left: 8px;
  font-weight: 700;
  color: var(--primario);
}

.menu button:hover {
  background: var(--primario-neblina);
}

.exportar {
  display: flex;
  gap: 6px;
}

.panel-filtros {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 14px;
  padding: 14px;
}

.campos-filtro {
  flex: 1 1 auto;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 12px 14px;
}

.menu-enter-active,
.menu-leave-active { transition: opacity 0.14s, transform 0.14s var(--ease-out-cubic); }
.menu-enter-from,
.menu-leave-to { opacity: 0; transform: translateY(-4px); }

.filtros-enter-active,
.filtros-leave-active { transition: opacity 0.18s, transform 0.18s var(--ease-out-cubic); }
.filtros-enter-from,
.filtros-leave-to { opacity: 0; transform: translateY(-6px); }

@media (max-width: 720px) {
  .exportar :deep(.texto) {
    display: none;
  }
}
</style>
