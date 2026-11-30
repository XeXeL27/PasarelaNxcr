<script setup lang="ts">
// Comercios asociados (solo admin). Tocar una fila abre el expediente del comercio.
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { Plus, Store } from 'lucide-vue-next'
import NxPageHeader from '@/components/ui/NxPageHeader.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxToolbar from '@/components/ui/NxToolbar.vue'
import NxTable from '@/components/ui/NxTable.vue'
import NxBadge from '@/components/ui/NxBadge.vue'
import NxField from '@/components/ui/NxField.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import MerchantCreateWindow from './MerchantCreateWindow.vue'
import MerchantDetailWindow from './MerchantDetailWindow.vue'
import type { Column } from '@/lib/columns'
import { find, label, merchantStatus, settlementMode } from '@/lib/labels'
import { fmtDateTime, fmtNumber } from '@/lib/format'
import { exportCsv, exportExcel, exportPdf } from '@/lib/exporter'
import type { Merchant } from '@/lib/types'
import { useListing } from '@/composables/useListing'
import { useSystem } from '@/stores/system'

const system = useSystem()
const route = useRoute()
const loading = ref(false)
const error = ref<string | null>(null)
const exporting = ref(false)

const filters = reactive({ status: '', mode: '' })
const activeFilters = computed(() => Object.values(filters).filter(Boolean).length)
const statusOptions = merchantStatus.filter((o) => o.value !== 'INACTIVE')

const filtered = computed(() =>
  system.merchants.filter((m) => (!filters.status || m.status === filters.status) && (!filters.mode || m.settlementMode === filters.mode)),
)

function setup(m: Merchant) {
  if (m.settlementMode === 'DIRECT' && !m.bankCredentials.configured) return 'Faltan credenciales del banco'
  if (m.settlementMode === 'COLLECTED' && !m.bankAccount) return 'Falta cuenta bancaria'
  if (!m.apiKey.configured) return 'Sin API key'
  return 'Completa'
}

const columns: Column<Merchant>[] = [
  { key: 'tradeName', label: 'Comercio', value: (r) => r.tradeName, sort: 'text', minWidth: 170 },
  { key: 'status', label: 'Estado', value: (r) => label(merchantStatus, r.status), sort: 'text', minWidth: 120, width: 125 },
  { key: 'mode', label: 'A donde va el dinero', value: (r) => label(settlementMode, r.settlementMode), sort: 'text', minWidth: 160, width: 170 },
  { key: 'commission', label: 'Comision', value: (r) => r.commissionPercent, text: (r) => `${fmtNumber(r.commissionPercent)} %`, sort: 'number', align: 'right', minWidth: 95, width: 100 },
  { key: 'setup', label: 'Configuracion', value: setup, sort: 'text', minWidth: 170, width: 180 },
  { key: 'taxId', label: 'NIT', value: (r) => r.taxId, sort: 'text', minWidth: 110 },
  { key: 'contact', label: 'Contacto', value: (r) => r.contactName, sort: 'text', minWidth: 150 },
  { key: 'phone', label: 'Telefono', value: (r) => r.phone, sort: 'text', minWidth: 110 },
  { key: 'email', label: 'Correo', value: (r) => r.email, sort: 'text', minWidth: 180 },
  { key: 'bank', label: 'Banco', value: (r) => r.bankAccount?.bankName ?? '', sort: 'text', minWidth: 170 },
  { key: 'createdAt', label: 'Registrado', value: (r) => r.createdAt, text: (r) => fmtDateTime(r.createdAt), sort: 'date', minWidth: 140, width: 140 },
]

const { search, sort, sortOptions, result } = useListing(filtered, columns, { defaultSort: 'tradeName:asc' })

async function load() {
  loading.value = true
  error.value = null
  try {
    await system.loadMerchants()
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  load()
  if (typeof route.query.ver === 'string') detailId.value = route.query.ver
})

function clearFilters() {
  Object.assign(filters, { status: '', mode: '' })
}

const creating = ref(false)
const detailId = ref<string | null>(null)

function onCreated(m: Merchant) {
  creating.value = false
  detailId.value = m.id
}

async function doExport(kind: 'excel' | 'csv' | 'pdf') {
  exporting.value = true
  try {
    if (kind === 'excel') await exportExcel('Comercios', columns, result.value)
    else if (kind === 'csv') exportCsv('Comercios', columns, result.value)
    else await exportPdf('Comercios', columns, result.value, `${result.value.length} comercios`)
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="pantalla">
    <NxPageHeader title="Comercios" subtitle="Comercios asociados, sus cuentas y sus accesos" :icon="Store">
      <NxButton tone="primario" :icon="Plus" @click="creating = true">Agregar comercio</NxButton>
    </NxPageHeader>

    <NxToolbar
      v-model:search="search"
      v-model:sort="sort"
      :sort-options="sortOptions"
      :active-filters="activeFilters"
      :exporting="exporting"
      placeholder="Buscar por nombre, NIT, contacto, correo..."
      @clear-filters="clearFilters"
      @export="doExport"
    >
      <template #filters>
        <NxField v-model="filters.status" label="Estado" type="select" :options="statusOptions" placeholder="Todos" />
        <NxField v-model="filters.mode" label="A donde va el dinero" type="select" :options="settlementMode" placeholder="Todos" />
      </template>
    </NxToolbar>

    <NxAlert v-if="error" tone="error" title="No se pudieron cargar los comercios">{{ error }}</NxAlert>

    <NxTable :columns="columns" :rows="result" :row-key="(r) => r.id" :loading="loading" empty="Todavia no hay comercios con estos filtros" @row-click="(r) => (detailId = r.id)">
      <template #cell-status="{ row }">
        <NxBadge :tone="find(merchantStatus, row.status)?.tone" :text="label(merchantStatus, row.status)" />
      </template>
      <template #cell-mode="{ row }">
        <NxBadge :tone="find(settlementMode, row.settlementMode)?.tone" :text="label(settlementMode, row.settlementMode)" />
      </template>
      <template #cell-setup="{ row }">
        <NxBadge :tone="setup(row) === 'Completa' ? 'verde' : 'ambar'" :text="setup(row).toUpperCase()" />
      </template>
    </NxTable>

    <MerchantCreateWindow :open="creating" @close="creating = false" @created="onCreated" />
    <MerchantDetailWindow :open="!!detailId" :merchant-id="detailId" @close="detailId = null" @changed="load" />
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
</style>
