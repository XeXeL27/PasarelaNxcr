<script setup lang="ts">
// Campo de formulario hundido. Filtra al escribir (lo que no corresponde no entra, tampoco al
// pegar), muestra la ayuda o el error debajo y se ilumina en dorado al tener el foco.
import { computed, ref, useId } from 'vue'
import { ChevronDown, Eye, EyeOff } from 'lucide-vue-next'
import type { Filter } from '@/lib/rules'
import type { Option } from '@/lib/labels'

const props = withDefaults(
  defineProps<{
    label: string
    modelValue: string | number | null | undefined
    type?: 'text' | 'password' | 'email' | 'select' | 'date' | 'textarea'
    options?: Option[]
    filter?: Filter
    error?: string | null
    help?: string
    maxlength?: number
    placeholder?: string
    disabled?: boolean
    autocomplete?: string
    inputmode?: 'text' | 'numeric' | 'decimal' | 'email' | 'tel'
    /** Texto fijo a la izquierda del valor, por ejemplo "Bs". */
    prefix?: string
    /** Texto fijo a la derecha, por ejemplo "%". */
    suffix?: string
    min?: string
    max?: string
  }>(),
  { type: 'text', autocomplete: 'off' },
)

const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const id = useId()
const showPassword = ref(false)
const inputType = computed(() =>
  props.type === 'password' ? (showPassword.value ? 'text' : 'password') : props.type === 'textarea' ? undefined : props.type,
)
const text = computed(() => (props.modelValue === null || props.modelValue === undefined ? '' : String(props.modelValue)))

function onInput(e: Event) {
  const el = e.target as HTMLInputElement | HTMLTextAreaElement
  let value = el.value
  if (props.filter) {
    const filtered = props.filter(value)
    if (filtered !== value) {
      const caret = (el.selectionStart ?? filtered.length) - (value.length - filtered.length)
      value = filtered
      el.value = filtered
      try {
        el.setSelectionRange(Math.max(0, caret), Math.max(0, caret))
      } catch {
        /* inputs sin seleccion (date) */
      }
    }
  }
  if (props.maxlength && value.length > props.maxlength) {
    value = value.slice(0, props.maxlength)
    el.value = value
  }
  emit('update:modelValue', value)
}

function onSelect(e: Event) {
  emit('update:modelValue', (e.target as HTMLSelectElement).value)
}
</script>

<template>
  <div class="campo-envoltura" :class="{ conError: !!error, deshabilitado: disabled }">
    <label :for="id" class="etiqueta">{{ label }}</label>

    <div class="caja" :class="{ conPrefijo: !!prefix, conSufijo: !!suffix || type === 'password', esSelect: type === 'select' }">
      <span v-if="prefix" class="prefijo" aria-hidden="true">{{ prefix }}</span>

      <select
        v-if="type === 'select'"
        :id="id"
        class="control"
        :value="text"
        :disabled="disabled"
        :aria-invalid="!!error || undefined"
        :aria-describedby="error || help ? `${id}-ayuda` : undefined"
        @change="onSelect"
      >
        <option value="" disabled>{{ placeholder ?? 'Seleccione...' }}</option>
        <option v-for="o in options" :key="o.value" :value="o.value">{{ o.label }}</option>
      </select>

      <textarea
        v-else-if="type === 'textarea'"
        :id="id"
        class="control area"
        :value="text"
        :maxlength="maxlength"
        :placeholder="placeholder"
        :disabled="disabled"
        rows="3"
        :aria-invalid="!!error || undefined"
        :aria-describedby="error || help ? `${id}-ayuda` : undefined"
        @input="onInput"
      />

      <input
        v-else
        :id="id"
        class="control"
        :type="inputType"
        :value="text"
        :maxlength="maxlength"
        :placeholder="placeholder"
        :disabled="disabled"
        :autocomplete="autocomplete"
        :inputmode="inputmode"
        :min="min"
        :max="max"
        :aria-invalid="!!error || undefined"
        :aria-describedby="error || help ? `${id}-ayuda` : undefined"
        @input="onInput"
      />

      <span v-if="suffix" class="sufijo" aria-hidden="true">{{ suffix }}</span>
      <ChevronDown v-if="type === 'select'" class="flecha" :size="16" aria-hidden="true" />
      <button
        v-if="type === 'password'"
        type="button"
        class="ojo"
        :aria-label="showPassword ? 'Ocultar contrasena' : 'Mostrar contrasena'"
        @click="showPassword = !showPassword"
      >
        <component :is="showPassword ? EyeOff : Eye" :size="17" />
      </button>
    </div>

    <p v-if="error" :id="`${id}-ayuda`" class="mensaje error">{{ error }}</p>
    <p v-else-if="help" :id="`${id}-ayuda`" class="mensaje">{{ help }}</p>
  </div>
</template>

<style scoped>
.campo-envoltura {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.etiqueta {
  margin-bottom: 5px;
}

.caja {
  position: relative;
  display: flex;
  align-items: center;
  background: var(--grad-hundido);
  border: 1px solid var(--linea);
  border-radius: var(--r-campo);
  box-shadow: var(--sombra-hundido);
  transition: background 0.15s, border-color 0.15s, box-shadow 0.15s;
}

.caja:focus-within {
  background: #fff;
  border-color: var(--foco);
  box-shadow: inset 0 0 0 0.6px var(--foco), inset 0 2px 4px var(--sombra-suave), var(--anillo-foco);
}

.conError .caja {
  border-color: var(--error);
  box-shadow: inset 0 2px 4px var(--sombra), var(--anillo-error);
}

.control {
  flex: 1;
  min-width: 0;
  width: 100%;
  padding: 15px 14px;
  border: 0;
  background: transparent;
  outline: none;
  font: var(--t-valor);
  color: var(--texto);
  appearance: none;
}

.control::placeholder {
  color: var(--tenue);
  opacity: 0.85;
}

.area {
  resize: vertical;
  min-height: 84px;
}

.esSelect .control {
  padding-right: 38px;
  cursor: pointer;
}

.conPrefijo .control {
  padding-left: 6px;
}

.conSufijo .control {
  padding-right: 6px;
}

.prefijo,
.sufijo {
  padding: 0 0 0 14px;
  color: var(--tenue);
  font-weight: 600;
}

.sufijo {
  padding: 0 14px 0 0;
}

.flecha {
  position: absolute;
  right: 12px;
  pointer-events: none;
  color: var(--primario);
}

.ojo {
  display: grid;
  place-items: center;
  margin-right: 6px;
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--tenue);
  cursor: pointer;
}

.ojo:hover {
  color: var(--texto);
  background: rgba(58, 13, 22, 0.05);
}

.mensaje {
  margin-top: 5px;
  font-size: 12px;
  line-height: 1.35;
  color: var(--tenue);
}

.mensaje.error {
  color: var(--error);
  font-weight: 600;
}

.deshabilitado .caja {
  opacity: 0.65;
}
</style>
