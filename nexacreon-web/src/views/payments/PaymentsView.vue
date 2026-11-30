<script setup lang="ts">
// Listado de cobros: cifras del mes arriba, barra de herramientas y tabla. Tocar una fila abre
// la ficha del cobro. El admin ve todos los comercios y puede filtrar por uno.
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { CalendarClock, Coins, HandCoins, Plus, QrCode, Wallet } from 'lucide-vue-next'
import NxPageHeader from '@/components/ui/NxPageHeader.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxToolbar from '@/components/ui/NxToolbar.vue'
import NxTable from '@/components/ui/NxTable.vue'
import NxBadge from '@/components/ui/NxBadge.vue'
import NxField from '@/components/ui/NxField.vue'
import NxStat from '@/components/ui/NxStat.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import PaymentCreateWindow from './PaymentCreateWindow.vue'
import PaymentDetailWindow from './PaymentDetailWindow.vue'
import { api, query } from '@/lib/api'
import type { Column } from '@/lib/columns'
import { find, fundsDestination, label, paymentStatus } from '@/lib/labels'
import { firstOfMonthIso, fmtDateTime, fmtMoney, fmtNumber, todayIso } from '@/lib/format'
import { exportCsv, exportExcel, exportPdf } from '@/lib/exporter'
import type { CurrencySummary, Payment } from '@/lib/types'
import { useListing } from '@/composables/useListing'
import { useSession } from '@/stores/session'
import { useSystem } from '@/stores/system'

const session = useSession()
const system = useSystem()

const rows = ref<Payment[]>([])
const summary = ref<CurrencySummary[]>([])
const loading = ref(false)
const error = ref<string | null>(null)
const exporting = ref(false)

const route = useRoute()
const filters = reactive({
  status: '',
  merchantId: session.isAdmin && typeof route.query.comercio === 'string' ? route.query.comercio : '',
  from: '',
  to: '',
})
const activeFilters = computed(() => Object.values(filters).filter(Boolean).length)

const columns = computed<Column<Payment>[]>(() => {
  const c: Column<Payment>[] = [
    { key: 'createdAt', label: 'Fecha', value: (r) => r.createdAt, text: (r) => fmtDateTime(r.createdAt), sort: 'date', minWidth: 140, width: 140 },
    { key: 'reference', label: 'Referencia', value: (r) => r.externalReference, sort: 'text', minWidth: 160 },
  ]
  if (session.isAdmin) {
    c.push({ key: 'merchant', label: 'Comercio', value: (r) => system.merchantName(r.merchantId), sort: 'text', minWidth: 150 })
  }
  c.push(
    { key: 'amount', label: 'Monto', value: (r) => r.amount, text: (r) => fmtMoney(r.amount, r.currency), sort: 'number', align: 'right', minWidth: 120, width: 130 },
    { key: 'status', label: 'Estado', value: (r) => label(paymentStatus, r.status), sort: 'text', minWidth: 130, width: 130 },
    { key: 'description', label: 'Descripcion', value: (r) => r.description, sort: 'text', minWidth: 170 },
    { key: 'commission', label: 'Comision', value: (r) => r.commission, text: (r) => fmtNumber(r.commission), sort: 'number', align: 'right', minWidth: 100, width: 105 },
    { key: 'net', label: 'Neto', value: (r) => r.netAmount, text: (r) => fmtNumber(r.netAmount), sort: 'number', align: 'right', minWidth: 110, width: 115 },
    { key: 'destination', label: 'Destino', value: (r) => label(fundsDestination, r.fundsDestination), sort: 'text', minWidth: 170, width: 180 },
    { key: 'paidAt', label: 'Pagado', value: (r) => r.paidAt, text: (r) => fmtDateTime(r.paidAt), sort: 'date', minWidth: 140, width: 140 },
    { key: 'voucher', label: 'Comprobante', value: (r) => r.voucherId, sort: 'text', minWidth: 130 },
  )
  return c
})

const { search, sort, sortOptions, result } = useListing(rows, columns, { defaultSort: 'createdAt:desc' })

const merchantOptions = computed(() => system.merchants.map((m) => ({ value: m.id, label: m.tradeName })))

async function load() {
  loading.value = true
  error.value = null
  try {
    const q = query({ status: filters.status, merchantId: filters.merchantId, from: filters.from, to: filters.to })
    const [list, sum] = await Promise.all([
      api.get<Payment[]>(`/api/panel/payments${q}`),
      api.get<CurrencySummary[]>(`/api/panel/summary${query({ merchantId: filters.merchantId, from: firstOfMonthIso(), to: todayIso() })}`),
    ])
    rows.value = list
    summary.value = sum
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
}

watch(filters, load)
onMounted(load)

function clearFilters() {
  Object.assign(filters, { status: '', merchantId: '', from: '', to: '' })
}

const bob = computed(() => summary.value.find((s) => s.currency === 'BOB'))
const usd = computed(() => summary.value.find((s) => s.currency === 'USD'))

const stats = computed(() => {
  const s = bob.value
  const n = (x?: number) => fmtMoney(x ?? 0, 'BOB')
  const owed = (s?.unsettledCommission ?? 0) > 0
  return [
    { label: 'Cobrado este mes', value: n(s?.paidAmount), detail: `${s?.paidCount ?? 0} cobros pagados`, icon: Coins, accent: 'primario' as const },
    session.isAdmin
      ? { label: 'Comision Nexacreon del mes', value: n(s?.commission), detail: 'Sobre lo cobrado', icon: Wallet, accent: 'dorado' as const }
      : { label: 'Neto para su comercio', value: n(s?.netAmount), detail: 'Despues de la comision', icon: Wallet, accent: 'dorado' as const },
    owed && !session.isAdmin
      ? { label: 'Comision por pagar', value: n(s?.unsettledCommission), detail: `${s?.unsettledCommissionCount ?? 0} cobros en su cuenta`, icon: HandCoins, accent: 'naranja' as const }
      : { label: session.isAdmin ? 'Por liquidar a comercios' : 'Por recibir de Nexacreon', value: n(s?.unsettledPayout), detail: `${s?.unsettledPayoutCount ?? 0} cobros sin liquidar`, icon: HandCoins, accent: 'naranja' as const },
    { label: 'Pendientes de pago', value: String(s?.pendingCount ?? 0), detail: n(s?.pendingAmount), icon: CalendarClock, accent: 'verde' as const },
  ]
})

// ---- ventanas
const creating = ref(false)
const detailId = ref<string | null>(null)

async function doExport(kind: 'excel' | 'csv' | 'pdf') {
  exporting.value = true
  try {
    const title = 'Cobros QR'
    if (kind === 'excel') await exportExcel(title, columns.value, result.value)
    else if (kind === 'csv') exportCsv(title, columns.value, result.value)
    else await exportPdf(title, columns.value, result.value, session.isAdmin ? (filters.merchantId ? system.merchantName(filters.merchantId) : 'Todos los comercios') : session.user?.merchantName ?? '')
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="pantalla">
    <NxPageHeader
      title="Cobros QR"
      :subtitle="session.isAdmin ? 'Cobros de todos los comercios' : session.user?.merchantName ?? ''"
      :icon="QrCode"
    >
      <NxButton tone="primario" :icon="Plus" @click="creating = true">Nuevo cobro QR</NxButton>
    </NxPageHeader>

    <section class="stats" aria-label="Resumen del mes">
      <NxStat v-for="s in stats" :key="s.label" v-bind="s" />
    </section>
    <p v-if="usd && usd.paidCount" class="nota-usd">
      En dolares este mes: {{ fmtMoney(usd.paidAmount, 'USD') }} cobrados en {{ usd.paidCount }} cobros.
    </p>

    <NxToolbar
      v-model:search="search"
      v-model:sort="sort"
      :sort-options="sortOptions"
      :active-filters="activeFilters"
      :exporting="exporting"
      placeholder="Buscar por referencia, descripcion, monto..."
      @clear-filters="clearFilters"
      @export="doExport"
    >
      <template #filters>
        <NxField v-model="filters.status" label="Estado" type="select" :options="paymentStatus" placeholder="Todos" />
        <NxField v-if="session.isAdmin" v-model="filters.merchantId" label="Comercio" type="select" :options="merchantOptions" placeholder="Todos" />
        <NxField v-model="filters.from" label="Desde" type="date" :max="filters.to || undefined" />
        <NxField v-model="filters.to" label="Hasta" type="date" :min="filters.from || undefined" />
      </template>
    </NxToolbar>

    <NxAlert v-if="error" tone="error" title="No se pudieron cargar los cobros">{{ error }}</NxAlert>

    <NxTable :columns="columns" :rows="result" :row-key="(r) => r.id" :loading="loading" empty="Todavia no hay cobros con estos filtros" @row-click="(r) => (detailId = r.id)">
      <template #cell-status="{ row }">
        <NxBadge :tone="find(paymentStatus, row.status)?.tone" :text="label(paymentStatus, row.status)" />
      </template>
      <template #cell-destination="{ row }">
        <NxBadge :tone="find(fundsDestination, row.fundsDestination)?.tone" :text="label(fundsDestination, row.fundsDestination)" />
      </template>
    </NxTable>

    <PaymentCreateWindow :open="creating" :merchant-id="filters.merchantId || null" @close="creating = false" @changed="load" />
    <PaymentDetailWindow :open="!!detailId" :payment-id="detailId" @close="detailId = null" @changed="load" />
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

.stats {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(230px, 1fr));
  gap: 14px;
}

.nota-usd {
  margin-top: -8px;
  color: var(--tenue);
  font-size: 13px;
}
</style>
