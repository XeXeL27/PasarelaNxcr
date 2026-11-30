<script setup lang="ts">
// Simulador de cobros (solo admin, solo en ambiente SIMULATOR): ver los QR que "el banco" tiene
// registrados y hacer lo que haria un cliente o el banco: pagar, vencer, reenviar la notificacion.
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { BellRing, Bot, CalendarX2, KeyRound, QrCode, RefreshCw, Send } from 'lucide-vue-next'
import NxPageHeader from '@/components/ui/NxPageHeader.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxToolbar from '@/components/ui/NxToolbar.vue'
import NxTable from '@/components/ui/NxTable.vue'
import NxBadge from '@/components/ui/NxBadge.vue'
import NxField from '@/components/ui/NxField.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxFicha from '@/components/ui/NxFicha.vue'
import NxFichaField from '@/components/ui/NxFichaField.vue'
import { api } from '@/lib/api'
import type { Column } from '@/lib/columns'
import { filters as fieldFilters } from '@/lib/rules'
import { bankEnvironments, find, label, simStatus, webhookEvents } from '@/lib/labels'
import { fmtDate, fmtDateTime, fmtMoney } from '@/lib/format'
import { exportCsv, exportExcel, exportPdf } from '@/lib/exporter'
import type { SimMerchantHook, SimQr } from '@/lib/types'
import { useListing } from '@/composables/useListing'
import { dialog } from '@/composables/useDialog'
import { withLoading } from '@/composables/useLoading'
import { useSystem } from '@/stores/system'

const system = useSystem()
const router = useRouter()
const all = ref<SimQr[]>([])
const loading = ref(false)
const error = ref<string | null>(null)
const exporting = ref(false)
const status = ref('')

const rows = computed(() => all.value.filter((q) => !status.value || String(q.statusId) === status.value))

const columns: Column<SimQr>[] = [
  { key: 'id', label: 'QR', value: (r) => r.id, text: (r) => String(r.id), sort: 'number', minWidth: 110, width: 115 },
  { key: 'status', label: 'Estado', value: (r) => label(simStatus, r.statusId), sort: 'text', minWidth: 130, width: 140 },
  { key: 'amount', label: 'Monto', value: (r) => r.amount, text: (r) => fmtMoney(r.amount, r.currency), sort: 'number', align: 'right', minWidth: 115, width: 125 },
  { key: 'gloss', label: 'Glosa', value: (r) => r.gloss, sort: 'text', minWidth: 170 },
  { key: 'account', label: 'Cuenta (accountId)', value: (r) => r.accountId, sort: 'text', minWidth: 150 },
  { key: 'reference', label: 'Referencia', value: (r) => r.additionalData, sort: 'text', minWidth: 150 },
  { key: 'expires', label: 'Vence', value: (r) => r.expirationDate, text: (r) => fmtDate(r.expirationDate), sort: 'date', minWidth: 105, width: 110 },
  { key: 'paidAt', label: 'Pagado', value: (r) => r.paidAt, text: (r) => fmtDateTime(r.paidAt), sort: 'date', minWidth: 140, width: 140 },
  { key: 'voucher', label: 'Comprobante', value: (r) => r.voucherId, sort: 'text', minWidth: 130 },
]

const { search, sort, sortOptions, result } = useListing(rows, columns, { defaultSort: 'id:desc' })

// ---- avisos que recibe el "sistema" de las tiendas de prueba (TIENDA 2)
const hooks = ref<SimMerchantHook[]>([])
const selectedHook = ref<SimMerchantHook | null>(null)
const hookEventLabel = (e: string | null) => label(webhookEvents, e)
const hookEventTone = (e: string | null) => find(webhookEvents, e)?.tone
const hookColumns: Column<SimMerchantHook>[] = [
  { key: 'receivedAt', label: 'Recibido', value: (r) => r.receivedAt, text: (r) => fmtDateTime(r.receivedAt), sort: 'date', minWidth: 140, width: 145 },
  { key: 'store', label: 'Tienda', value: (r) => r.store, minWidth: 110 },
  { key: 'event', label: 'Evento', value: (r) => hookEventLabel(r.event), minWidth: 150 },
  { key: 'reference', label: 'Referencia', value: (r) => hookData(r)?.externalReference ?? '', minWidth: 160 },
  { key: 'signature', label: 'Firma', value: (r) => r.signature ?? 'SIN FIRMA', minWidth: 200 },
]

function hookData(h: SimMerchantHook): { externalReference?: string } | null {
  try {
    return JSON.parse(h.body ?? '{}').data ?? null
  } catch {
    return null
  }
}

function prettyBody(h: SimMerchantHook) {
  try {
    return JSON.stringify(JSON.parse(h.body ?? ''), null, 2)
  } catch {
    return h.body ?? ''
  }
}

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const [qrs, received] = await Promise.all([
      api.get<SimQr[]>('/sim/qr'),
      api.get<SimMerchantHook[]>('/sim/merchant-hooks').catch(() => hooks.value),
    ])
    all.value = qrs
    hooks.value = received
    error.value = null
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
}

let timer: ReturnType<typeof setInterval> | null = null
onMounted(() => {
  load()
  timer = setInterval(() => load(true), 5000)
})
onBeforeUnmount(() => timer && clearInterval(timer))

async function revokeTokens() {
  const ok = await dialog.confirm({
    title: 'Revocar tokens',
    message: 'El simulador olvidara los tokens emitidos. La pasarela tendra que volver a autenticarse (sirve para probar la renovacion del token).',
    confirmText: 'Revocar',
    tone: 'rojo',
  })
  if (!ok) return
  try {
    const r = await withLoading(() => api.post<{ revoked: number }>('/sim/tokens/revoke'))
    dialog.success('Tokens revocados', `Se revocaron ${r.revoked} tokens.`)
  } catch (e) {
    dialog.error('No se pudo revocar', (e as Error).message)
  }
}

// ---- ficha del QR
const selected = ref<SimQr | null>(null)
const originName = ref('CLIENTE DE PRUEBA')
const busy = ref<string | null>(null)

function open(q: SimQr) {
  selected.value = q
  originName.value = 'CLIENTE DE PRUEBA'
}

function webhookText(w: unknown) {
  const s = String(w ?? '')
  return s.startsWith('200') ? 'La pasarela recibio la notificacion y confirmo el pago.' : `Respuesta de la notificacion: ${s}`
}

async function act(kind: 'pay' | 'expire' | 'resend') {
  const q = selected.value
  if (!q) return
  if (kind === 'expire') {
    const ok = await dialog.confirm({ title: 'Vencer QR', message: `El QR ${q.id} quedara vencido y ya no se podra pagar.`, confirmText: 'Vencer', tone: 'naranja' })
    if (!ok) return
  }
  busy.value = kind
  try {
    if (kind === 'pay') {
      const r = await api.post<SimQr & { webhook: string }>(`/sim/qr/${q.id}/pay`, { originName: originName.value.trim() || 'CLIENTE DE PRUEBA' })
      selected.value = r
      dialog.success('QR pagado', `Comprobante ${r.voucherId}. ${webhookText(r.webhook)}`)
    } else if (kind === 'expire') {
      selected.value = await api.post<SimQr>(`/sim/qr/${q.id}/expire`)
      dialog.success('QR vencido', 'La pasarela lo vera vencido la proxima vez que consulte al banco.')
    } else {
      const r = await api.post<{ webhook: string }>(`/sim/qr/${q.id}/resend-webhook`)
      dialog.success('Notificacion reenviada', webhookText(r.webhook))
    }
    load(true)
  } catch (e) {
    dialog.error('El simulador rechazo la accion', (e as Error).message)
  } finally {
    busy.value = null
  }
}

function findPayment() {
  if (!selected.value) return
  selected.value = null
  router.push('/cobros')
}

async function doExport(kind: 'excel' | 'csv' | 'pdf') {
  exporting.value = true
  try {
    if (kind === 'excel') await exportExcel('QR del simulador', columns, result.value)
    else if (kind === 'csv') exportCsv('QR del simulador', columns, result.value)
    else await exportPdf('QR del simulador', columns, result.value, 'Simulador de cobros')
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="pantalla">
    <NxPageHeader title="Simulador de cobros" subtitle="Banco de prueba: pague, venza o reenvie la notificacion de los QR" :icon="Bot">
      <NxButton tone="morado" :icon="RefreshCw" :loading="loading" loading-text="Actualizando..." @click="load()">Actualizar</NxButton>
      <NxButton tone="rojo" :icon="KeyRound" @click="revokeTokens">Revocar tokens</NxButton>
    </NxPageHeader>

    <NxAlert v-if="system.info && !system.info.simulator" tone="aviso" title="La pasarela no esta usando el simulador">
      La pasarela apunta al banco real ({{ label(bankEnvironments, system.info.bankEnvironment) }}). Lo que haga aqui no afecta a sus cobros.
    </NxAlert>
    <NxAlert v-if="error" tone="error" title="El simulador no responde">
      {{ error }}. El simulador de cobros solo funciona con BANK_ENVIRONMENT=SIMULATOR; revise logs/pasarela.log.
    </NxAlert>

    <NxToolbar
      v-model:search="search"
      v-model:sort="sort"
      :sort-options="sortOptions"
      :active-filters="status ? 1 : 0"
      :exporting="exporting"
      placeholder="Buscar por QR, glosa, referencia..."
      @clear-filters="status = ''"
      @export="doExport"
    >
      <template #filters>
        <NxField v-model="status" label="Estado" type="select" :options="simStatus" placeholder="Todos" />
      </template>
    </NxToolbar>

    <NxTable :columns="columns" :rows="result" :row-key="(r) => r.id" :loading="loading" empty="El simulador no tiene QR. Genere un cobro y aparecera aqui." @row-click="open">
      <template #cell-status="{ row }">
        <NxBadge :tone="find(simStatus, row.statusId)?.tone" :text="label(simStatus, row.statusId)" />
      </template>
    </NxTable>

    <section class="avisos">
      <h2><BellRing :size="17" aria-hidden="true" /> Avisos recibidos por las tiendas de prueba</h2>
      <p class="explica">
        Aqui llegan los avisos automaticos que la pasarela le envia al "sistema" de TIENDA 2 (cobra en su propia cuenta del banco,
        con QR de 30 minutos). Pague o deje vencer un cobro de TIENDA 2 y el aviso aparece en unos segundos.
      </p>
      <NxTable :columns="hookColumns" :rows="hooks" :row-key="(r) => `${r.delivery}-${r.receivedAt}`"
        empty="Todavia no llego ningun aviso. Genere un cobro de TIENDA 2 y paguelo." @row-click="(r) => (selectedHook = r)">
        <template #cell-event="{ row }">
          <NxBadge :tone="hookEventTone(row.event)" :text="hookEventLabel(row.event)" />
        </template>
      </NxTable>
    </section>

    <NxWindow :open="!!selectedHook" title="Aviso recibido" :subtitle="selectedHook ? `${selectedHook.store} - ${hookEventLabel(selectedHook.event)}` : ''"
      :icon="BellRing" :width="640" @close="selectedHook = null">
      <template v-if="selectedHook">
        <NxFicha>
          <NxFichaField label="Recibido" :display="fmtDateTime(selectedHook.receivedAt)" />
          <NxFichaField label="Evento" :display="selectedHook.event ?? ''" />
          <NxFichaField label="Id del aviso" :display="selectedHook.delivery ?? ''" />
          <NxFichaField label="Timestamp" :display="selectedHook.timestamp ?? ''" />
          <NxFichaField label="Firma (X-Nexacreon-Signature)" :display="selectedHook.signature ?? ''" full />
        </NxFicha>
        <pre class="panel-hundido mono cuerpo">{{ prettyBody(selectedHook) }}</pre>
      </template>
    </NxWindow>

    <NxWindow :open="!!selected" :title="selected ? `QR ${selected.id}` : 'QR'" :subtitle="selected ? `${fmtMoney(selected.amount, selected.currency)} - ${selected.gloss}` : ''"
      :icon="QrCode" :width="600" @close="selected = null">
      <template v-if="selected" #actions>
        <NxButton v-if="selected.statusId === 2" tone="morado" size="chico" :icon="BellRing" :loading="busy === 'resend'" loading-text="Enviando..." @click="act('resend')">
          Reenviar notificacion
        </NxButton>
        <NxButton v-if="selected.statusId === 1" tone="naranja" size="chico" :icon="CalendarX2" :loading="busy === 'expire'" @click="act('expire')">Vencer</NxButton>
        <NxButton tone="oscuro" size="chico" :icon="QrCode" @click="findPayment">Ir a cobros</NxButton>
      </template>
      <template v-if="selected">
        <NxFicha>
          <NxFichaField label="Estado" :model-value="selected.statusId" :options="simStatus" badge />
          <NxFichaField label="Monto" :display="fmtMoney(selected.amount, selected.currency)" />
          <NxFichaField label="Vence" :display="fmtDate(selected.expirationDate)" />
          <NxFichaField label="Cuenta (accountId)" :model-value="selected.accountId" />
          <NxFichaField label="Cuenta destino" :model-value="selected.destinationAccountId" />
          <NxFichaField label="Referencia" :model-value="selected.additionalData" />
          <NxFichaField label="Glosa" :model-value="selected.gloss" full />
          <NxFichaField label="Comprobante" :model-value="selected.voucherId" />
          <NxFichaField label="Pagado" :display="fmtDateTime(selected.paidAt)" />
        </NxFicha>
        <div v-if="selected.statusId === 1" class="pagar panel-hundido">
          <NxField v-model="originName" label="Nombre de quien paga" :filter="fieldFilters.personName" :maxlength="60" />
          <NxButton tone="celeste" :icon="Send" :loading="busy === 'pay'" loading-text="Pagando..." @click="act('pay')">Pagar QR</NxButton>
        </div>
      </template>
    </NxWindow>
  </div>
</template>

<style scoped>
.pantalla {
  display: flex;
  flex-direction: column;
  gap: 18px;
  max-width: 1400px;
  margin: 0 auto;
}

.pagar {
  display: flex;
  align-items: flex-end;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 18px;
  padding: 14px 16px;
}

.pagar > :first-child {
  flex: 1 1 220px;
}

.avisos {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 6px;
}

.avisos h2 {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font: 700 16px/1.3 var(--fuente);
  color: var(--tinta);
}

.explica {
  color: var(--tenue);
  font-size: 13px;
  line-height: 1.5;
}

.cuerpo {
  margin: 14px 0 0;
  padding: 12px;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 340px;
  overflow: auto;
}
</style>
