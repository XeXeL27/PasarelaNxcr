<script setup lang="ts">
// Integracion con el sistema del comercio: cuanto dura el QR, a donde se avisa cuando cambia un
// cobro, secreto de firma y avisos enviados. La usan la ficha del comercio (admin) y Mi cuenta
// (usuario de comercio); solo cambia basePath.
import { computed, reactive, ref, watch } from 'vue'
import { BellRing, KeyRound, Pencil, RotateCw, Save, Send, ShieldCheck, Timer, X } from 'lucide-vue-next'
import NxButton from '@/components/ui/NxButton.vue'
import NxFicha from '@/components/ui/NxFicha.vue'
import NxFichaField from '@/components/ui/NxFichaField.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import NxTable from '@/components/ui/NxTable.vue'
import NxBadge from '@/components/ui/NxBadge.vue'
import NxWindow from '@/components/ui/NxWindow.vue'
import WebhookSecretWindow from './WebhookSecretWindow.vue'
import { api } from '@/lib/api'
import { v, validate } from '@/lib/rules'
import { find, label, qrLifetimeLabel, qrLifetimes, webhookEvents as eventOptions, webhookStatus as deliveryStatus } from '@/lib/labels'
import { fmtDateTime } from '@/lib/format'
import type { Column } from '@/lib/columns'
import type { IntegrationResponse, Merchant, NewWebhookSecret, WebhookDelivery } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'
import { withLoading } from '@/composables/useLoading'
import { useSystem } from '@/stores/system'

const props = defineProps<{ merchant: Merchant; basePath: string; readonly?: boolean }>()
const emit = defineEmits<{ updated: [m: Merchant] }>()
const system = useSystem()
const { errors, serverError, reset, fromApi } = useFormErrors()

const m = computed(() => props.merchant)

// ---- configuracion
const editing = ref(false)
const saving = ref(false)
const form = reactive({ qrLifetimeMinutes: '1440', webhookUrl: '' })

function startEdit() {
  reset()
  form.qrLifetimeMinutes = String(m.value.qrLifetimeMinutes)
  form.webhookUrl = m.value.webhook.url ?? ''
  editing.value = true
}

function cancelEdit() {
  editing.value = false
  reset()
}

async function save() {
  reset()
  errors.value = validate(form, {
    qrLifetimeMinutes: [v.required('Elija la duracion del QR')],
    webhookUrl: [
      v.max(500),
      (x: string) => {
        const t = x.trim()
        if (!t) return null
        if (/\s/.test(t)) return 'Sin espacios'
        if (/^https:\/\//i.test(t) || (system.info?.simulator && /^http:\/\//i.test(t))) return null
        return 'Debe empezar con https://'
      },
    ],
  })
  if (Object.keys(errors.value).length) return
  saving.value = true
  try {
    const r = await api.put<IntegrationResponse>(`${props.basePath}/integration`, {
      qrLifetimeMinutes: Number(form.qrLifetimeMinutes),
      webhookUrl: form.webhookUrl.trim() || null,
    })
    editing.value = false
    emit('updated', r.merchant)
    if (r.webhookSecret) secret.value = r.webhookSecret
    else dialog.success('Integracion guardada', r.merchant.webhook.url ? 'Los avisos se enviaran a la nueva direccion.' : 'Sin direccion de aviso: el sistema del comercio tendra que consultar el estado de cada cobro.')
  } catch (e) {
    fromApi(e, 'No se pudo guardar la integracion')
  } finally {
    saving.value = false
  }
}

// ---- secreto
const secret = ref<NewWebhookSecret | null>(null)

async function regenerateSecret() {
  const ok = await dialog.confirm({
    title: m.value.webhook.secretConfigured ? 'Generar nuevo secreto' : 'Generar secreto',
    message: m.value.webhook.secretConfigured
      ? 'El secreto actual deja de valer de inmediato: los avisos siguientes se firman con el nuevo y el sistema del comercio tiene que actualizarlo.'
      : 'Con este secreto el sistema del comercio comprueba que los avisos vienen de Nexacreon.',
    confirmText: 'Generar',
    tone: 'naranja',
  })
  if (!ok) return
  try {
    secret.value = await withLoading(() => api.post<NewWebhookSecret>(`${props.basePath}/webhook-secret`))
    emit('updated', { ...m.value, webhook: { ...m.value.webhook, secretConfigured: true, secretCreatedAt: secret.value.createdAt } })
  } catch (e) {
    dialog.error('No se pudo generar el secreto', (e as Error).message)
  }
}

// ---- avisos enviados
const deliveries = ref<WebhookDelivery[]>([])
const loadingDeliveries = ref(false)
const selected = ref<WebhookDelivery | null>(null)
const busy = ref(false)

async function loadDeliveries() {
  loadingDeliveries.value = true
  try {
    deliveries.value = await api.get<WebhookDelivery[]>(`${props.basePath}/webhook-deliveries`)
  } catch {
    deliveries.value = []
  } finally {
    loadingDeliveries.value = false
  }
}

watch(() => props.basePath, loadDeliveries, { immediate: true })

function upsert(d: WebhookDelivery) {
  deliveries.value = [d, ...deliveries.value.filter((x) => x.id !== d.id)].sort((a, b) => b.createdAt.localeCompare(a.createdAt))
  if (selected.value?.id === d.id) selected.value = d
}

async function sendTest() {
  busy.value = true
  try {
    const d = await api.post<WebhookDelivery>(`${props.basePath}/webhook-test`)
    upsert(d)
    if (d.status === 'DELIVERED') dialog.success('Aviso de prueba entregado', `El sistema del comercio respondio ${d.lastStatusCode}.`)
    else dialog.error('El aviso de prueba no se entrego', `${d.lastError ?? 'Sin respuesta'}. Se reintentara solo; tambien puede reintentarlo desde la lista.`)
  } catch (e) {
    dialog.error('No se pudo enviar el aviso de prueba', (e as Error).message)
  } finally {
    busy.value = false
  }
}

async function retry(d: WebhookDelivery) {
  busy.value = true
  try {
    const r = await api.post<WebhookDelivery>(`${props.basePath}/webhook-deliveries/${d.id}/retry`)
    upsert(r)
    if (r.status === 'DELIVERED') dialog.success('Aviso entregado', `El sistema del comercio respondio ${r.lastStatusCode}.`)
    else dialog.error('Todavia no se pudo entregar', r.lastError ?? 'Sin respuesta')
  } catch (e) {
    dialog.error('No se pudo reintentar', (e as Error).message)
  } finally {
    busy.value = false
  }
}

// Etiquetas y tonos de las insignias (funciones del script: el template solo las llama)
const eventLabel = (e: string) => label(eventOptions, e)
const eventTone = (e: string) => find(eventOptions, e)?.tone
const statusLabel = (s: string) => label(deliveryStatus, s)
const statusTone = (s: string) => find(deliveryStatus, s)?.tone

const columns: Column<WebhookDelivery>[] = [
  { key: 'createdAt', label: 'Fecha', value: (r) => r.createdAt, text: (r) => fmtDateTime(r.createdAt), sort: 'date', minWidth: 140, width: 145 },
  { key: 'event', label: 'Evento', value: (r) => label(eventOptions, r.event), minWidth: 150 },
  { key: 'status', label: 'Estado', value: (r) => label(deliveryStatus, r.status), minWidth: 130 },
  { key: 'attempts', label: 'Intentos', value: (r) => r.attempts, sort: 'number', align: 'right', minWidth: 90, width: 90 },
  { key: 'result', label: 'Respuesta', value: (r) => (r.lastStatusCode ? `HTTP ${r.lastStatusCode}` : r.lastError ?? ''), minWidth: 160 },
]

const prettyPayload = computed(() => {
  if (!selected.value) return ''
  try {
    return JSON.stringify(JSON.parse(selected.value.payload), null, 2)
  } catch {
    return selected.value.payload
  }
})
</script>

<template>
  <div class="integracion">
    <!-- CONFIGURACION -->
    <div class="bloque">
      <header class="bloque-cabecera">
        <h3><Timer :size="16" aria-hidden="true" /> Duracion del QR y aviso automatico</h3>
        <div v-if="!readonly" class="acciones">
          <template v-if="editing">
            <NxButton size="chico" :icon="X" @click="cancelEdit">Cancelar</NxButton>
            <NxButton tone="verde" size="chico" :icon="Save" :loading="saving" @click="save">Guardar</NxButton>
          </template>
          <NxButton v-else tone="azul" size="chico" :icon="Pencil" @click="startEdit">Editar</NxButton>
        </div>
      </header>
      <NxAlert v-if="serverError" tone="error">{{ serverError }}</NxAlert>
      <NxFicha :editing="editing">
        <template v-if="editing">
          <NxFichaField v-model="form.qrLifetimeMinutes" label="Duracion del QR" type="select" :options="qrLifetimes" :error="errors.qrLifetimeMinutes" />
          <NxFichaField v-model="form.webhookUrl" label="Direccion de aviso" :maxlength="500" inputmode="url"
            placeholder="https://su-sistema.com/nexacreon/avisos" :error="errors.webhookUrl"
            help="Vacio = sin aviso automatico." />
        </template>
        <template v-else>
          <NxFichaField label="Duracion del QR" :display="qrLifetimeLabel(m.qrLifetimeMinutes)" />
          <NxFichaField label="Direccion de aviso" :display="m.webhook.url ?? 'SIN AVISO AUTOMATICO'" />
        </template>
      </NxFicha>
      <p class="explica">
        Si el cliente no paga a tiempo, el QR se anula solo en el banco y el cobro queda VENCIDO (maximo un dia).
        Con una direccion de aviso, Nexacreon le envia al sistema del comercio un POST firmado cada vez que un
        cobro se paga, vence, se anula o falla; si no responde, se reintenta durante unas 24 horas.
      </p>
    </div>

    <!-- SECRETO -->
    <div class="bloque">
      <header class="bloque-cabecera">
        <h3><KeyRound :size="16" aria-hidden="true" /> Secreto de firma</h3>
        <NxButton v-if="!readonly" tone="naranja" size="chico" :icon="ShieldCheck" @click="regenerateSecret">
          {{ m.webhook.secretConfigured ? 'Generar nuevo' : 'Generar secreto' }}
        </NxButton>
      </header>
      <NxFicha>
        <NxFichaField label="Estado" :display="m.webhook.secretConfigured ? 'CONFIGURADO' : 'SIN GENERAR'" />
        <NxFichaField label="Generado" :display="fmtDateTime(m.webhook.secretCreatedAt)" />
      </NxFicha>
      <p class="explica">
        Cada aviso lleva la cabecera X-Nexacreon-Signature. El sistema del comercio la recalcula con este secreto y
        descarta los avisos cuya firma no coincida. Por seguridad el secreto se muestra una sola vez.
      </p>
    </div>

    <!-- AVISOS -->
    <div class="bloque">
      <header class="bloque-cabecera">
        <h3><BellRing :size="16" aria-hidden="true" /> Avisos enviados</h3>
        <div class="acciones">
          <NxButton size="chico" :icon="RotateCw" :loading="loadingDeliveries" @click="loadDeliveries">Actualizar</NxButton>
          <NxButton v-if="!readonly && m.webhook.url" tone="celeste" size="chico" :icon="Send" :loading="busy" @click="sendTest">Enviar prueba</NxButton>
        </div>
      </header>
      <NxTable :columns="columns" :rows="deliveries" :row-key="(r) => r.id" :loading="loadingDeliveries"
        empty="Todavia no se envio ningun aviso" @row-click="(r) => (selected = r)">
        <template #cell-event="{ row }">
          <NxBadge :tone="eventTone(row.event)" :text="eventLabel(row.event)" />
        </template>
        <template #cell-status="{ row }">
          <NxBadge :tone="statusTone(row.status)" :text="statusLabel(row.status)" />
        </template>
      </NxTable>
    </div>

    <NxWindow :open="!!selected" title="Aviso al comercio" :subtitle="selected ? eventLabel(selected.event) : ''" :icon="BellRing" :width="640" @close="selected = null">
      <template v-if="selected && !readonly && selected.status !== 'DELIVERED'" #actions>
        <NxButton tone="naranja" size="chico" :icon="RotateCw" :loading="busy" @click="retry(selected)">Reintentar ahora</NxButton>
      </template>
      <template v-if="selected">
        <NxFicha>
          <NxFichaField label="Estado" :model-value="selected.status" :options="deliveryStatus" badge />
          <NxFichaField label="Intentos" :display="String(selected.attempts)" />
          <NxFichaField label="Creado" :display="fmtDateTime(selected.createdAt)" />
          <NxFichaField label="Ultimo intento" :display="fmtDateTime(selected.lastAttemptAt)" />
          <NxFichaField v-if="selected.status === 'PENDING'" label="Proximo intento" :display="fmtDateTime(selected.nextAttemptAt)" />
          <NxFichaField v-if="selected.deliveredAt" label="Entregado" :display="fmtDateTime(selected.deliveredAt)" />
          <NxFichaField label="Respuesta" :display="selected.lastStatusCode ? `HTTP ${selected.lastStatusCode}` : ''" />
          <NxFichaField label="Id del aviso" :display="selected.id" />
        </NxFicha>
        <NxAlert v-if="selected.lastError" tone="error" class="separado">{{ selected.lastError }}</NxAlert>
        <p class="etiqueta">Cuerpo enviado</p>
        <pre class="panel-hundido mono cuerpo">{{ prettyPayload }}</pre>
      </template>
    </NxWindow>

    <WebhookSecretWindow :open="!!secret" :secret="secret?.secret ?? null" :merchant-name="m.tradeName" @close="secret = null" />
  </div>
</template>

<style scoped>
.integracion {
  display: flex;
  flex-direction: column;
}

.bloque {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.bloque + .bloque {
  margin-top: 14px;
  padding-top: 16px;
  border-top: 1px solid var(--linea-suave);
}

.bloque-cabecera {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.bloque-cabecera h3 {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font: 700 14.5px/1.3 var(--fuente);
  color: var(--tinta);
}

.acciones {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.explica {
  color: var(--tenue);
  font-size: 13px;
  line-height: 1.5;
}

.separado {
  margin-top: 12px;
}

.etiqueta {
  margin-top: 14px;
  margin-bottom: 6px;
  font: 600 12.5px/1.2 var(--fuente);
  color: var(--tenue);
}

.cuerpo {
  margin: 0;
  padding: 12px;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 320px;
  overflow: auto;
}
</style>
