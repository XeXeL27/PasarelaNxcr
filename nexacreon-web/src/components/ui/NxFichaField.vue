<script setup lang="ts">
// Dato de la ficha editable. Vista: texto plano ("Sin dato" si esta vacio) o insignia para
// opciones. Edicion: hueco con sombra interior que crece (280 ms, easeOutCubic); las opciones
// pasan a un selector con flecha y la fecha abre el calendario con una X para vaciarla.
import { computed, inject, ref, useId } from 'vue'
import { CalendarDays, ChevronDown, X } from 'lucide-vue-next'
import NxBadge from './NxBadge.vue'
import { fichaKey } from './ficha'
import type { Filter } from '@/lib/rules'
import { find, type Option } from '@/lib/labels'
import { fmtDate } from '@/lib/format'

const props = withDefaults(
  defineProps<{
    label: string
    modelValue?: string | number | null
    /** Texto a mostrar en modo vista (si difiere del valor, por ejemplo un monto formateado). */
    display?: string | null
    type?: 'text' | 'select' | 'date' | 'password'
    placeholder?: string
    options?: Option[]
    /** En vista, mostrar la opcion como insignia. */
    badge?: boolean
    filter?: Filter
    error?: string | null
    help?: string
    maxlength?: number
    inputmode?: 'text' | 'numeric' | 'decimal' | 'email' | 'tel'
    /** Ocupa toda la fila. */
    full?: boolean
    /** Nunca se edita (aunque la ficha este en edicion). */
    readonly?: boolean
    suffix?: string
  }>(),
  { type: 'text' },
)

const emit = defineEmits<{ 'update:modelValue': [v: string] }>()

const ctx = inject(fichaKey, { editing: ref(false) })
const editing = computed(() => ctx.editing.value && !props.readonly)
const id = useId()
const raw = computed(() => (props.modelValue === null || props.modelValue === undefined ? '' : String(props.modelValue)))
const option = computed(() => (props.options ? find(props.options, raw.value) : undefined))
const shown = computed(() => {
  if (props.display !== undefined && props.display !== null) return props.display
  if (option.value) return option.value.label
  if (props.type === 'date') return fmtDate(raw.value)
  return raw.value
})

function onInput(e: Event) {
  const el = e.target as HTMLInputElement
  let v = el.value
  if (props.filter) {
    const f = props.filter(v)
    if (f !== v) {
      const caret = (el.selectionStart ?? f.length) - (v.length - f.length)
      v = f
      el.value = f
      try {
        el.setSelectionRange(Math.max(0, caret), Math.max(0, caret))
      } catch {
        /* sin seleccion */
      }
    }
  }
  emit('update:modelValue', v)
}

function openPicker(e: Event) {
  const el = (e.currentTarget as HTMLElement).parentElement?.querySelector('input') as HTMLInputElement | null
  try {
    el?.showPicker?.()
  } catch {
    el?.focus()
  }
}
</script>

<template>
  <div class="dato" :class="{ full, editando: editing, conError: editing && !!error }">
    <label :for="id" class="etiqueta">{{ label }}</label>

    <div class="hueco">
      <!-- VISTA -->
      <Transition name="cambio" mode="out-in">
        <div v-if="!editing" key="vista" class="valor-vista" :id="id">
          <NxBadge v-if="badge && option" :tone="option.tone" :text="option.label" />
          <span v-else-if="shown" class="texto">{{ shown }}<span v-if="suffix" class="sufijo"> {{ suffix }}</span></span>
          <span v-else class="sin-dato">Sin dato</span>
        </div>

        <!-- EDICION -->
        <div v-else key="edicion" class="control-envoltura">
          <template v-if="type === 'select'">
            <select
              :id="id"
              class="control"
              :value="raw"
              :aria-invalid="!!error || undefined"
              @change="emit('update:modelValue', ($event.target as HTMLSelectElement).value)"
            >
              <option value="" disabled>Seleccione...</option>
              <option v-for="o in options" :key="o.value" :value="o.value">{{ o.label }}</option>
            </select>
            <ChevronDown class="icono-der" :size="16" aria-hidden="true" />
          </template>

          <template v-else-if="type === 'date'">
            <input
              :id="id"
              class="control fecha"
              type="date"
              :value="raw"
              :aria-invalid="!!error || undefined"
              @input="emit('update:modelValue', ($event.target as HTMLInputElement).value)"
            />
            <button v-if="raw" type="button" class="boton-icono" aria-label="Dejar vacia" @click="emit('update:modelValue', '')">
              <X :size="15" />
            </button>
            <button type="button" class="boton-icono calendario" aria-label="Abrir calendario" @click="openPicker">
              <CalendarDays :size="16" />
            </button>
          </template>

          <template v-else>
            <input
              :id="id"
              class="control"
              :type="type === 'password' ? 'password' : 'text'"
              :value="raw"
              :maxlength="maxlength"
              :inputmode="inputmode"
              :placeholder="placeholder"
              :autocomplete="type === 'password' ? 'new-password' : 'off'"
              :aria-invalid="!!error || undefined"
              @input="onInput"
            />
            <span v-if="suffix" class="sufijo-edicion">{{ suffix }}</span>
          </template>
        </div>
      </Transition>
    </div>

    <p v-if="editing && error" class="mensaje error">{{ error }}</p>
    <p v-else-if="editing && help" class="mensaje">{{ help }}</p>
  </div>
</template>

<style scoped>
.dato {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.full {
  grid-column: 1 / -1;
}

.etiqueta {
  margin-bottom: 2px;
}

/* El hueco existe en los dos modos: en vista es transparente y sin borde. */
.hueco {
  position: relative;
  min-height: 44px;
  border-radius: 2px;
  border: 1px solid transparent;
  background: transparent;
  box-shadow: inset 0 0 0 transparent, 0 1px 0 transparent;
  transition:
    background 0.28s var(--ease-out-cubic),
    border-color 0.28s var(--ease-out-cubic),
    border-radius 0.28s var(--ease-out-cubic),
    box-shadow 0.28s var(--ease-out-cubic);
}

.editando .hueco {
  border-radius: var(--r-campo-ficha);
  border-color: var(--linea);
  background: linear-gradient(#f3ecea, #fdfcfb);
  box-shadow: inset 0 2px 5px rgba(58, 13, 22, 0.26), 0 1px 0 rgba(255, 255, 255, 0.95);
}

.editando .hueco:focus-within {
  background: #fff;
  border-color: var(--foco);
  box-shadow: inset 0 0 0 0.4px var(--foco), inset 0 2px 5px rgba(58, 13, 22, 0.13), 0 0 0 3px rgba(197, 144, 40, 0.22);
}

.conError .hueco,
.conError .hueco:focus-within {
  border-color: var(--error);
  box-shadow: inset 0 2px 5px rgba(58, 13, 22, 0.2), var(--anillo-error);
}

.valor-vista {
  display: flex;
  align-items: center;
  min-height: 42px;
  padding: 11px 0;
  font: var(--t-valor);
  color: var(--texto);
  overflow-wrap: anywhere;
}

.sin-dato {
  color: var(--tenue);
  font-weight: 400;
}

.sufijo {
  color: var(--tenue);
}

.control-envoltura {
  display: flex;
  align-items: center;
  min-height: 42px;
}

.control::placeholder {
  color: var(--tenue);
  font-weight: 400;
}

.control {
  flex: 1;
  min-width: 0;
  width: 100%;
  padding: 11px 12px;
  border: 0;
  outline: none;
  background: transparent;
  font: var(--t-valor);
  color: var(--texto);
  appearance: none;
}

select.control {
  padding-right: 36px;
  cursor: pointer;
}

.fecha::-webkit-calendar-picker-indicator {
  display: none;
}

.icono-der {
  position: absolute;
  right: 12px;
  color: var(--tono-azul);
  pointer-events: none;
}

.boton-icono {
  display: grid;
  place-items: center;
  flex: none;
  width: 30px;
  height: 30px;
  margin-right: 4px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--tenue);
  cursor: pointer;
}

.boton-icono.calendario {
  color: var(--tono-azul);
}

.boton-icono:hover {
  background: rgba(58, 13, 22, 0.06);
}

.sufijo-edicion {
  padding-right: 12px;
  color: var(--tenue);
  font-weight: 600;
}

.mensaje {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.35;
  color: var(--tenue);
}

.mensaje.error {
  color: var(--error);
  font-weight: 600;
}

.cambio-enter-active,
.cambio-leave-active { transition: opacity 0.14s ease; }
.cambio-enter-from,
.cambio-leave-to { opacity: 0; }
</style>
