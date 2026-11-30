<script setup lang="ts">
// Muestra la API key recien generada. Es la unica vez que se ve completa.
import { ref, watch } from 'vue'
import { Check, Copy, KeyRound } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxAlert from '@/components/ui/NxAlert.vue'

const props = defineProps<{ open: boolean; apiKey: string | null; merchantName?: string }>()
const emit = defineEmits<{ close: [] }>()
const copied = ref(false)

watch(
  () => props.open,
  () => (copied.value = false),
)

async function copy() {
  if (!props.apiKey) return
  try {
    await navigator.clipboard.writeText(props.apiKey)
    copied.value = true
  } catch {
    const el = document.getElementById('nx-api-key') as HTMLInputElement | null
    el?.select()
  }
}

const curl = (key: string) => `curl -X POST ${location.origin.replace(/:\d+$/, ':8080')}/api/v1/payments/qr \\
  -H 'X-Api-Key: ${key}' -H 'Content-Type: application/json' \\
  -d '{"externalReference":"ORDEN-1","amount":50.00,"description":"Pedido 1"}'`
</script>

<template>
  <NxWindow :open="open" title="API key generada" :subtitle="merchantName" :icon="KeyRound" :width="600" persistent @close="emit('close')">
    <div class="contenido">
      <NxAlert tone="aviso" title="Copiela ahora">
        Por seguridad no se guarda completa: despues de cerrar esta ventana ya no se puede volver a ver. Si se pierde, genere otra.
      </NxAlert>
      <label class="etiqueta" for="nx-api-key">API key de la tienda</label>
      <div class="clave panel-hundido">
        <input id="nx-api-key" class="mono" readonly :value="apiKey ?? ''" @focus="($event.target as HTMLInputElement).select()" />
        <NxButton :tone="copied ? 'verde' : 'celeste'" size="chico" :icon="copied ? Check : Copy" @click="copy">
          {{ copied ? 'Copiada' : 'Copiar' }}
        </NxButton>
      </div>
      <p class="etiqueta">Ejemplo de uso desde la tienda</p>
      <pre class="panel-hundido mono ejemplo">{{ apiKey ? curl(apiKey) : '' }}</pre>
    </div>
    <template #footer>
      <NxButton tone="primario" @click="emit('close')">Ya la guarde</NxButton>
    </template>
  </NxWindow>
</template>

<style scoped>
.contenido {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.clave {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 8px 8px 12px;
  margin-bottom: 6px;
}

.clave input {
  flex: 1;
  min-width: 0;
  border: 0;
  background: transparent;
  outline: none;
  color: var(--tinta);
  font-weight: 600;
}

.ejemplo {
  margin: 0;
  padding: 12px;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
  line-height: 1.5;
}
</style>
