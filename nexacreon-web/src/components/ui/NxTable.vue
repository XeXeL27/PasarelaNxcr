<script setup lang="ts" generic="T">
// Tabla del panel: encabezado carmesi, filas alternadas que se levantan con el mouse y entran
// una tras otra al cargar. Primera columna N°. Se ven todas las columnas: si no entran en el
// ancho, la tabla se desplaza de costado dentro de su tarjeta con el N° y la primera columna
// fijos a la izquierda. Las insignias nunca se cortan; los textos largos terminan en "..." con
// el texto completo en un tooltip. Sin columna de acciones (se toca la fila).
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Inbox } from 'lucide-vue-next'
import { cellText, type Column } from '@/lib/columns'
import { vTooltip } from '@/composables/tooltip'

const props = withDefaults(
  defineProps<{
    columns: Column<T>[]
    rows: T[]
    rowKey: (row: T) => string | number
    loading?: boolean
    empty?: string
    /** Fila seleccionable con click/Enter. */
    clickable?: boolean
  }>(),
  { empty: 'No hay registros para mostrar', clickable: true },
)

const emit = defineEmits<{ 'row-click': [row: T] }>()
defineSlots<Record<`cell-${string}`, (p: { row: T }) => unknown>>()

/** Ancho minimo de cada columna: la tabla no la achica por debajo de esto. */
function colMin(c: Column<T>) {
  return `${c.width ?? c.minWidth ?? 120}px`
}

// Sombras de los bordes cuando hay mas tabla a la izquierda o a la derecha.
const scroller = ref<HTMLElement | null>(null)
const moreLeft = ref(false)
const moreRight = ref(false)
let observer: ResizeObserver | null = null

function updateEdges() {
  const el = scroller.value
  if (!el) return
  moreLeft.value = el.scrollLeft > 1
  moreRight.value = el.scrollLeft + el.clientWidth < el.scrollWidth - 1
}

/** Cambia cuando llegan filas nuevas: reinicia la animacion de entrada. */
const generation = ref(0)
watch(
  () => props.rows,
  () => {
    generation.value++
    requestAnimationFrame(updateEdges)
  },
)

onMounted(() => {
  if (!scroller.value) return
  observer = new ResizeObserver(updateEdges)
  observer.observe(scroller.value)
  if (scroller.value.firstElementChild) observer.observe(scroller.value.firstElementChild)
  updateEdges()
})

onBeforeUnmount(() => observer?.disconnect())

function onKey(e: KeyboardEvent, row: T) {
  if (e.key === 'Enter' || e.key === ' ') {
    e.preventDefault()
    emit('row-click', row)
  }
}
</script>

<template>
  <div class="tabla-envoltura tarjeta" :class="{ 'mas-izq': moreLeft, 'mas-der': moreRight }">
    <div ref="scroller" class="desplazable" @scroll.passive="updateEdges">
      <table class="tabla">
        <thead>
          <tr>
            <th class="num fija" scope="col">N°</th>
            <th
              v-for="(c, ci) in columns"
              :key="c.key"
              scope="col"
              :class="[`al-${c.align ?? 'left'}`, { fija: ci === 0, 'fija-ultima': ci === 0 }]"
              :style="{ minWidth: colMin(c), width: c.width ? `${c.width}px` : undefined }"
            >
              {{ c.label }}
            </th>
          </tr>
        </thead>

        <!-- Claves propias en cada rama: si "generation" (0, 1, 2...) chocara con las claves automaticas
             del v-if, Vue confundiria un tbody con otro y romperia la tabla al refrescar. -->
        <tbody v-if="loading && !rows.length" key="esqueleto">
          <tr v-for="i in 5" :key="`s${i}`" class="esqueleto">
            <td :colspan="columns.length + 1"><span class="barra" /></td>
          </tr>
        </tbody>

        <tbody v-else-if="!rows.length" key="vacio">
          <tr class="vacio">
            <td :colspan="columns.length + 1">
              <div class="vacio-contenido">
                <Inbox :size="30" :stroke-width="1.6" aria-hidden="true" />
                <p>{{ empty }}</p>
              </div>
            </td>
          </tr>
        </tbody>

        <tbody v-else :key="`filas-${generation}`">
          <tr
            v-for="(row, i) in rows"
            :key="rowKey(row)"
            :class="{ clickable }"
            :style="{ '--i': Math.min(i, 18) }"
            :tabindex="clickable ? 0 : undefined"
            @click="clickable && emit('row-click', row)"
            @keydown="clickable && onKey($event, row)"
          >
            <td class="num cifra fija">{{ i + 1 }}</td>
            <td
              v-for="(c, ci) in columns"
              :key="c.key"
              :class="[`al-${c.align ?? 'left'}`, { cifra: c.sort === 'number', fija: ci === 0, 'fija-ultima': ci === 0 }]"
            >
              <slot :name="`cell-${c.key}`" :row="row">
                <span v-tooltip.overflow="cellText(c, row)" class="corta">{{ cellText(c, row) }}</span>
              </slot>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<style scoped>
.tabla-envoltura {
  position: relative;
  overflow: hidden;
  padding: 0;
}

.desplazable {
  container-type: inline-size;
  overflow-x: auto;
  overflow-y: hidden;
  overscroll-behavior-x: contain;
  scrollbar-width: thin;
  scrollbar-color: rgba(58, 13, 22, 0.3) transparent;
}

.tabla {
  width: 100%;
  border-collapse: separate;
  border-spacing: 0;
}

thead th {
  position: relative;
  padding: 12px 14px;
  background: var(--grad-tabla);
  color: #fff;
  font: 700 12.5px/1.2 var(--fuente);
  letter-spacing: 0.3px;
  text-align: left;
  white-space: nowrap;
  text-shadow: 0 1px 0 rgba(0, 0, 0, 0.18);
}

thead th + th::before {
  content: '';
  position: absolute;
  left: 0;
  top: 10px;
  bottom: 10px;
  width: 1px;
  background: rgba(255, 255, 255, 0.2);
}

tbody td {
  padding: 11px 14px;
  border-bottom: 1px solid var(--linea-suave);
  font-size: 14px;
  white-space: nowrap;
  vertical-align: middle;
}

tbody tr {
  background: #fff;
  transition: background 0.15s, box-shadow 0.15s, transform 0.15s var(--ease-out-cubic);
  animation: fila-entra 0.34s var(--ease-out-cubic) both;
  animation-delay: calc(var(--i, 0) * 28ms);
}

tbody tr:nth-child(even) {
  background: var(--superficie);
}

tbody tr:last-child td {
  border-bottom: 0;
}

tbody tr.clickable {
  cursor: pointer;
}

tbody tr.clickable:hover,
tbody tr.clickable:focus-visible {
  position: relative;
  z-index: 1;
  background: var(--grad-fila-hover);
  box-shadow: 0 4px 14px -6px var(--sombra), 0 1px 0 var(--linea);
  transform: translateY(-1px);
  outline: none;
}

tbody tr.clickable:focus-visible {
  box-shadow: inset 3px 0 0 var(--dorado), 0 4px 14px -6px var(--sombra);
}

@keyframes fila-entra {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
}

/* ---- N° y primera columna quedan fijos al desplazar de costado */
.num {
  width: 56px;
  min-width: 56px;
  max-width: 56px;
  text-align: center;
  color: var(--tenue);
  font-weight: 600;
}

thead .num {
  color: #fff;
}

.fija {
  position: sticky;
  left: 0;
  z-index: 1;
}

.fija:not(.num) {
  left: 56px;
}

thead .fija {
  z-index: 2;
}

tbody .fija {
  background: inherit;
}

.fija-ultima {
  transition: box-shadow 0.15s;
}

.mas-izq .fija-ultima {
  box-shadow: inset -1px 0 0 var(--linea), 6px 0 10px -4px rgba(58, 13, 22, 0.22);
}

/* Degradado a la derecha: avisa que hay mas columnas para ver */
.tabla-envoltura::after {
  content: '';
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: 28px;
  pointer-events: none;
  background: linear-gradient(to right, transparent, rgba(58, 13, 22, 0.12));
  opacity: 0;
  transition: opacity 0.15s;
}

.mas-der::after {
  opacity: 1;
}

.al-right {
  text-align: right;
}

.al-center {
  text-align: center;
}

/* Textos largos: se cortan con "..." (el tooltip muestra todo). Las insignias no se cortan. */
.corta {
  display: block;
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.vacio td {
  padding: 0;
  background: #fff;
}

/* Centrado en lo que se ve, aunque las columnas sean mas anchas que la pantalla */
.vacio-contenido {
  position: sticky;
  left: 0;
  width: 100cqi;
  padding: 40px 16px;
  text-align: center;
  color: var(--tenue);
  white-space: normal;
}

.vacio p {
  margin-top: 8px;
}

.esqueleto td {
  padding: 14px;
  background: #fff;
}

.barra {
  display: block;
  height: 14px;
  border-radius: 7px;
  background: linear-gradient(90deg, #f1ece9 25%, #e7e0dc 50%, #f1ece9 75%);
  background-size: 200% 100%;
  animation: brillo 1.2s linear infinite;
}

@keyframes brillo {
  to { background-position: -200% 0; }
}
</style>
