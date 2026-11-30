<script setup lang="ts">
// Liquidaciones: lo que Nexacreon transfiere a los comercios que recauda y la comision que cobra a
// los que reciben directo. El admin las genera y registra; el comercio las consulta.
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { CircleCheck, HandCoins, Landmark, Plus, Wallet } from 'lucide-vue-next'
import NxPageHeader from '@/components/ui/NxPageHeader.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxToolbar from '@/components/ui/NxToolbar.vue'
import NxTable from '@/components/ui/NxTable.vue'
import NxBadge from '@/components/ui/NxBadge.vue'
import NxField from '@/components/ui/NxField.vue'
import NxStat from '@/components/ui/NxStat.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import SettlementGenerateWindow from './SettlementGenerateWindow.vue'
import SettlementDetailWindow from './SettlementDetailWindow.vue'
import { api, query } from '@/lib/api'
import type { Column } from '@/lib/columns'
import { find, label, settlementStatus, settlementType } from '@/lib/labels'
import { fmtDate, fmtDateTime, fmtMoney, fmtNumber } from '@/lib/format'
import { exportCsv, exportExcel, exportPdf } from '@/lib/exporter'
import type { Settlement } from '@/lib/types'
import { useListing } from '@/composables/useListing'
import { dialog } from '@/composables/useDialog'
import { useSession } from '@/stores/session'
import { useSystem } from '@/stores/system'

const session = useSession()
const system = useSystem()
const route = useRoute()
const router = useRouter()

const all = ref<Settlement[]>([])
const loading = ref(false)
const error = ref<string | null>(null)
const exporting = ref(false)

const filters = reactive({ merchantId: '', type: '', status: '' })
const activeFilters = computed(() => Object.values(filters).filter(Boolean).length)
const rows = computed(() => all.value.filter((s) => (!filters.type || s.type === filters.type) && (!filters.status || s.status === filters.status)))
const merchantOptions = computed(() => system.merchants.map((m) => ({ value: m.id, label: m.tradeName })))

const columns = computed<Column<Settlement>[]>(() => {
  const c: Column<Settlement>[] = [
    { key: 'code', label: 'Codigo', value: (r) => r.code, sort: 'text', minWidth: 120, width: 125 },
    { key: 'createdAt', label: 'Generada', value: (r) => r.createdAt, text: (r) => fmtDateTime(r.createdAt), sort: 'date', minWidth: 140, width: 140 },
  ]
  if (session.isAdmin) c.push({ key: 'merchant', label: 'Comercio', value: (r) => system.merchantName(r.merchantId), sort: 'text', minWidth: 150 })
  c.push(
    { key: 'type', label: 'Tipo', value: (r) => label(settlementType, r.type), sort: 'text', minWidth: 190, width: 195 },
    { key: 'status', label: 'Estado', value: (r) => label(settlementStatus, r.status), sort: 'text', minWidth: 140, width: 145 },
    { key: 'amountDue', label: 'Importe', value: (r) => r.amountDue, text: (r) => fmtMoney(r.amountDue, r.currency), sort: 'number', align: 'right', minWidth: 120, width: 130 },
    { key: 'count', label: 'Cobros', value: (r) => r.paymentsCount, sort: 'number', align: 'right', minWidth: 80, width: 85 },
    { key: 'gross', label: 'Total cobrado', value: (r) => r.grossAmount, text: (r) => fmtNumber(r.grossAmount), sort: 'number', align: 'right', minWidth: 115, width: 120 },
    { key: 'commission', label: 'Comision', value: (r) => r.commission, text: (r) => fmtNumber(r.commission), sort: 'number', align: 'right', minWidth: 100, width: 105 },
    { key: 'cutoff', label: 'Corte', value: (r) => r.cutoffDate, text: (r) => fmtDate(r.cutoffDate), sort: 'date', minWidth: 105, width: 110 },
    { key: 'transfer', label: 'N° transferencia', value: (r) => r.transferReference, sort: 'text', minWidth: 140 },
    { key: 'completedAt', label: 'Registrada', value: (r) => r.completedAt, text: (r) => fmtDateTime(r.completedAt), sort: 'date', minWidth: 140, width: 140 },
  )
  return c
})

const { search, sort, sortOptions, result } = useListing(rows, columns, { defaultSort: 'createdAt:desc' })

async function load() {
  loading.value = true
  error.value = null
  try {
    all.value = await api.get<Settlement[]>(`/api/panel/settlements${query({ merchantId: filters.merchantId })}`)
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
}

watch(() => filters.merchantId, load)

const detailId = ref<string | null>(null)
const generating = ref(false)

onMounted(() => {
  load()
  if (typeof route.query.ver === 'string') detailId.value = route.query.ver
})

function closeDetail() {
  detailId.value = null
  if (route.query.ver) router.replace({ query: {} })
}

function clearFilters() {
  Object.assign(filters, { merchantId: '', type: '', status: '' })
}

function sumBob(type: string, status: string) {
  const list = all.value.filter((s) => s.type === type && s.status === status && s.currency === 'BOB')
  return { total: list.reduce((a, s) => a + s.amountDue, 0), count: list.length }
}

const stats = computed(() => {
  const payout = sumBob('PAYOUT', 'PENDING')
  const charge = sumBob('COMMISSION_CHARGE', 'PENDING')
  const month = new Date().toISOString().slice(0, 7)
  const done = all.value.filter((s) => s.status === 'COMPLETED' && s.currency === 'BOB' && (s.completedAt ?? '').startsWith(month))
  return [
    { label: session.isAdmin ? 'Por transferir a comercios' : 'Por recibir de Nexacreon', value: fmtMoney(payout.total, 'BOB'), detail: `${payout.count} liquidaciones pendientes`, icon: Landmark, accent: 'primario' as const },
    { label: session.isAdmin ? 'Comision por cobrar' : 'Comision por pagar', value: fmtMoney(charge.total, 'BOB'), detail: `${charge.count} liquidaciones pendientes`, icon: Wallet, accent: 'dorado' as const },
    { label: 'Cerradas este mes', value: String(done.length), detail: fmtMoney(done.reduce((a, s) => a + s.amountDue, 0), 'BOB'), icon: CircleCheck, accent: 'verde' as const },
  ]
})

async function onGenerated(list: Settlement[]) {
  generating.value = false
  await load()
  const text = list.map((s) => `${s.code}: ${label(settlementType, s.type).toLowerCase()} de ${fmtMoney(s.amountDue, s.currency)}`).join('. ')
  await dialog.success(list.length === 1 ? 'Liquidacion generada' : `${list.length} liquidaciones generadas`, text)
  if (list.length === 1) detailId.value = list[0]!.id
}

async function doExport(kind: 'excel' | 'csv' | 'pdf') {
  exporting.value = true
  try {
    const title = 'Liquidaciones'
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
    <NxPageHeader title="Liquidaciones" :subtitle="session.isAdmin ? 'Transferencias a comercios y cobro de comisiones' : 'Lo que Nexacreon le transfirio y las comisiones de su cuenta'" :icon="HandCoins">
      <NxButton v-if="session.isAdmin" tone="primario" :icon="Plus" @click="generating = true">Generar liquidacion</NxButton>
    </NxPageHeader>

    <section class="stats" aria-label="Resumen de liquidaciones">
      <NxStat v-for="x in stats" :key="x.label" v-bind="x" />
    </section>

    <NxToolbar
      v-model:search="search"
      v-model:sort="sort"
      :sort-options="sortOptions"
      :active-filters="activeFilters"
      :exporting="exporting"
      placeholder="Buscar por codigo, comercio, transferencia..."
      @clear-filters="clearFilters"
      @export="doExport"
    >
      <template #filters>
        <NxField v-if="session.isAdmin" v-model="filters.merchantId" label="Comercio" type="select" :options="merchantOptions" placeholder="Todos" />
        <NxField v-model="filters.type" label="Tipo" type="select" :options="settlementType" placeholder="Todos" />
        <NxField v-model="filters.status" label="Estado" type="select" :options="settlementStatus" placeholder="Todos" />
      </template>
    </NxToolbar>

    <NxAlert v-if="error" tone="error" title="No se pudieron cargar las liquidaciones">{{ error }}</NxAlert>

    <NxTable :columns="columns" :rows="result" :row-key="(r) => r.id" :loading="loading" empty="Todavia no hay liquidaciones" @row-click="(r) => (detailId = r.id)">
      <template #cell-type="{ row }">
        <NxBadge :tone="find(settlementType, row.type)?.tone" :text="label(settlementType, row.type)" />
      </template>
      <template #cell-status="{ row }">
        <NxBadge :tone="find(settlementStatus, row.status)?.tone" :text="label(settlementStatus, row.status)" />
      </template>
    </NxTable>

    <SettlementGenerateWindow v-if="session.isAdmin" :open="generating" :merchant-id="filters.merchantId || null" @close="generating = false" @created="onGenerated" />
    <SettlementDetailWindow :open="!!detailId" :settlement-id="detailId" @close="closeDetail" @changed="load" />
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
</style>
