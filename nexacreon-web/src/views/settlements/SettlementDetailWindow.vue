<script setup lang="ts">
// Ficha de la liquidacion. Pago al comercio: Nexacreon transfiere el neto a la cuenta del comercio.
// Cobro de comision: el comercio paga a Nexacreon la comision de los cobros que recibio directo.
// Acciones (admin, solo pendientes): Registrar transferencia (verde) y Anular (rojo). Siempre: PDF.
import { computed, reactive, ref, watch } from 'vue'
import { Ban, CircleCheck, FileDown, HandCoins, Save } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxField from '@/components/ui/NxField.vue'
import NxFicha from '@/components/ui/NxFicha.vue'
import NxFichaField from '@/components/ui/NxFichaField.vue'
import NxTable from '@/components/ui/NxTable.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import { api } from '@/lib/api'
import { filters, v, validate } from '@/lib/rules'
import { bankAccountType, label, settlementStatus, settlementType } from '@/lib/labels'
import { fmtDate, fmtDateTime, fmtMoney, fmtNumber } from '@/lib/format'
import { pdfDocument, pdfFooter } from '@/lib/exporter'
import type { Column } from '@/lib/columns'
import type { Payment, Settlement } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'
import { withLoading } from '@/composables/useLoading'
import { useSession } from '@/stores/session'
import { useSystem } from '@/stores/system'

const props = defineProps<{ open: boolean; settlementId: string | null }>()
const emit = defineEmits<{ close: []; changed: [] }>()

const session = useSession()
const system = useSystem()
const s = ref<Settlement | null>(null)
const error = ref<string | null>(null)
const pdfBusy = ref(false)

async function load() {
  if (!props.settlementId) return
  error.value = null
  try {
    s.value = await api.get<Settlement>(`/api/panel/settlements/${props.settlementId}`)
  } catch (e) {
    error.value = (e as Error).message
  }
}

watch(
  () => [props.open, props.settlementId] as const,
  ([open]) => {
    if (open) {
      s.value = null
      withLoading(load)
    }
  },
)

const payout = computed(() => s.value?.type === 'PAYOUT')
const pending = computed(() => s.value?.status === 'PENDING')
const merchantName = computed(() => (s.value ? (session.isAdmin ? system.merchantName(s.value.merchantId) : session.user?.merchantName ?? '') : ''))
const money = (n: number | null | undefined) => fmtMoney(n, s.value?.currency)

const explain = computed(() => {
  if (!s.value) return ''
  if (payout.value) {
    return pending.value
      ? `Nexacreon debe transferir ${money(s.value.amountDue)} a la cuenta del comercio.`
      : s.value.status === 'COMPLETED' ? `Nexacreon transfirio ${money(s.value.amountDue)} al comercio.` : 'Liquidacion anulada: sus cobros vuelven a quedar por liquidar.'
  }
  return pending.value
    ? `El comercio debe pagar ${money(s.value.amountDue)} de comision a Nexacreon (los cobros entraron directo a su cuenta).`
    : s.value.status === 'COMPLETED' ? `El comercio pago ${money(s.value.amountDue)} de comision.` : 'Liquidacion anulada: sus cobros vuelven a quedar por liquidar.'
})

// ---- registrar transferencia
const completing = ref(false)
const form = reactive({ transferReference: '', notes: '' })
const { errors, serverError, reset, fromApi } = useFormErrors()
const saving = ref(false)

function openComplete() {
  Object.assign(form, { transferReference: '', notes: '' })
  reset()
  completing.value = true
}

async function complete() {
  if (!s.value) return
  reset()
  errors.value = validate(form, {
    transferReference: [v.required('Ingrese el numero de la transferencia'), v.max(100)],
    notes: [v.max(200)],
  })
  if (Object.keys(errors.value).length) return
  const ok = await dialog.confirm({
    title: payout.value ? 'Registrar transferencia' : 'Registrar pago de comision',
    message: `Se marcara la liquidacion ${s.value.code} por ${money(s.value.amountDue)} como ${payout.value ? 'transferida' : 'pagada'}. Despues ya no se puede anular.`,
    confirmText: 'Registrar',
    tone: 'naranja',
  })
  if (!ok) return
  saving.value = true
  try {
    await api.post(`/api/admin/settlements/${s.value.id}/complete`, { transferReference: form.transferReference.trim(), notes: form.notes.trim() || null })
    completing.value = false
    await load()
    emit('changed')
    dialog.success(payout.value ? 'Transferencia registrada' : 'Pago registrado', `Liquidacion ${s.value?.code} cerrada.`)
  } catch (e) {
    fromApi(e, 'No se pudo registrar')
  } finally {
    saving.value = false
  }
}

async function cancel() {
  if (!s.value) return
  const ok = await dialog.confirm({
    title: 'Anular liquidacion',
    message: `La liquidacion ${s.value.code} se anulara y sus ${s.value.paymentsCount} cobros volveran a quedar por liquidar.`,
    confirmText: 'Anular',
    tone: 'rojo',
  })
  if (!ok) return
  try {
    await withLoading(() => api.post(`/api/admin/settlements/${s.value!.id}/cancel`, {}))
    await load()
    emit('changed')
    dialog.error('Liquidacion anulada', 'Sus cobros se pueden incluir en una nueva liquidacion.')
  } catch (e) {
    dialog.error('No se pudo anular', (e as Error).message)
  }
}

// ---- cobros incluidos
const paymentColumns: Column<Payment>[] = [
  { key: 'paidAt', label: 'Pagado', value: (r) => r.paidAt, text: (r) => fmtDateTime(r.paidAt), minWidth: 135, width: 140 },
  { key: 'reference', label: 'Referencia', value: (r) => r.externalReference, minWidth: 140 },
  { key: 'amount', label: 'Monto', value: (r) => r.amount, text: (r) => fmtNumber(r.amount), sort: 'number', align: 'right', minWidth: 95, width: 105 },
  { key: 'commission', label: 'Comision', value: (r) => r.commission, text: (r) => fmtNumber(r.commission), sort: 'number', align: 'right', minWidth: 90, width: 95 },
  { key: 'net', label: 'Neto', value: (r) => r.netAmount, text: (r) => fmtNumber(r.netAmount), sort: 'number', align: 'right', minWidth: 95, width: 100 },
  { key: 'voucher', label: 'Comprobante', value: (r) => r.voucherId, minWidth: 120 },
]

// ---- comprobante PDF
async function downloadPdf() {
  if (!s.value) return
  pdfBusy.value = true
  try {
    const x = s.value
    const { doc, startY } = await pdfDocument(`Liquidacion ${x.code}`, `${label(settlementType, x.type)} - ${merchantName.value}`)
    const { autoTable } = await import('jspdf-autotable')
    const pairs: [string, string][] = [
      ['Comercio', merchantName.value],
      ['Tipo', label(settlementType, x.type)],
      ['Estado', label(settlementStatus, x.status)],
      ['Fecha de corte', fmtDate(x.cutoffDate)],
      ['Cobros incluidos', String(x.paymentsCount)],
      ['Periodo', `${fmtDateTime(x.firstPaidAt)} al ${fmtDateTime(x.lastPaidAt)}`],
      ['Total cobrado', money(x.grossAmount)],
      ['Comision Nexacreon', money(x.commission)],
      ['Neto del comercio', money(x.netAmount)],
      [payout.value ? 'A transferir al comercio' : 'Comision a pagar a Nexacreon', money(x.amountDue)],
    ]
    if (payout.value) {
      pairs.push(
        ['Banco', x.bankName ?? ''],
        ['Cuenta', `${label(bankAccountType, x.bankAccountType)} ${x.bankAccountNumber ?? ''}`],
        ['Titular', `${x.bankAccountHolder ?? ''} (${x.bankHolderDocument ?? ''})`],
      )
    }
    if (x.transferReference) pairs.push(['N° de transferencia', x.transferReference], ['Registrada', `${fmtDateTime(x.completedAt)} por ${x.completedBy ?? ''}`])
    if (x.notes) pairs.push(['Notas', x.notes])
    pairs.push(['Generada', `${fmtDateTime(x.createdAt)} por ${x.createdBy ?? ''}`])

    const styles = { font: 'helvetica', fontSize: 9, cellPadding: 4, textColor: [36, 23, 27] as [number, number, number], lineColor: [216, 205, 200] as [number, number, number] }
    autoTable(doc, {
      startY,
      body: pairs,
      theme: 'plain',
      styles,
      columnStyles: { 0: { fontStyle: 'bold', cellWidth: 170, textColor: [119, 105, 108] } },
      margin: { left: 32, right: 32 },
    })
    autoTable(doc, {
      startY: (doc as unknown as { lastAutoTable: { finalY: number } }).lastAutoTable.finalY + 18,
      head: [['N°', ...paymentColumns.map((c) => c.label)]],
      body: (x.payments ?? []).map((p, i) => [String(i + 1), fmtDateTime(p.paidAt), p.externalReference, fmtNumber(p.amount), fmtNumber(p.commission), fmtNumber(p.netAmount), p.voucherId ?? '']),
      styles: { ...styles, fontSize: 8 },
      headStyles: { fillColor: [59, 16, 26], textColor: 255, fontStyle: 'bold' },
      alternateRowStyles: { fillColor: [248, 245, 243] },
      columnStyles: { 3: { halign: 'right' }, 4: { halign: 'right' }, 5: { halign: 'right' } },
      margin: { left: 32, right: 32 },
      didDrawPage: () => pdfFooter(doc),
    })
    doc.save(`liquidacion-${x.code}.pdf`)
  } catch (e) {
    dialog.error('No se pudo generar el PDF', (e as Error).message)
  } finally {
    pdfBusy.value = false
  }
}

const title = computed(() => (s.value ? `Liquidacion ${s.value.code}` : 'Liquidacion'))
const subtitle = computed(() => (s.value ? `${label(settlementType, s.value.type)} - ${merchantName.value}` : 'Cargando...'))
</script>

<template>
  <NxWindow :open="open" :title="title" :subtitle="subtitle" :icon="HandCoins" :width="780" :server-error="error" @close="emit('close')">
    <template v-if="s" #actions>
      <NxButton tone="pdf" size="chico" :icon="FileDown" :loading="pdfBusy" loading-text="Generando..." @click="downloadPdf">Comprobante PDF</NxButton>
      <template v-if="session.isAdmin && pending">
        <NxButton tone="verde" size="chico" :icon="CircleCheck" @click="openComplete">{{ payout ? 'Registrar transferencia' : 'Registrar pago' }}</NxButton>
        <NxButton tone="rojo" size="chico" :icon="Ban" @click="cancel">Anular</NxButton>
      </template>
    </template>

    <template v-if="s">
      <NxAlert :tone="s.status === 'CANCELLED' ? 'aviso' : s.status === 'COMPLETED' ? 'exito' : 'info'" class="explica">{{ explain }}</NxAlert>

      <div class="monto-grande panel-hundido">
        <span>{{ payout ? 'Importe para el comercio' : 'Comision para Nexacreon' }}</span>
        <strong class="cifra">{{ money(s.amountDue) }}</strong>
      </div>

      <NxFicha>
        <NxFichaField label="Estado" :model-value="s.status" :options="settlementStatus" badge />
        <NxFichaField label="Tipo" :model-value="s.type" :options="settlementType" badge />
        <NxFichaField label="Comercio" :display="merchantName" />
        <NxFichaField label="Fecha de corte" :display="fmtDate(s.cutoffDate)" />
        <NxFichaField label="Cobros incluidos" :display="String(s.paymentsCount)" />
        <NxFichaField label="Moneda" :model-value="s.currency" />
        <NxFichaField label="Total cobrado" :display="money(s.grossAmount)" />
        <NxFichaField label="Comision Nexacreon" :display="money(s.commission)" />
        <NxFichaField label="Neto del comercio" :display="money(s.netAmount)" />
        <template v-if="payout">
          <NxFichaField label="Banco" :model-value="s.bankName" />
          <NxFichaField label="Cuenta" :display="s.bankAccountNumber ? `${label(bankAccountType, s.bankAccountType)} ${s.bankAccountNumber}` : ''" />
          <NxFichaField label="Titular" :display="s.bankAccountHolder ? `${s.bankAccountHolder} (${s.bankHolderDocument ?? ''})` : ''" />
        </template>
        <NxFichaField label="N° de transferencia" :model-value="s.transferReference" />
        <NxFichaField label="Registrada" :display="s.completedAt ? `${fmtDateTime(s.completedAt)} - ${s.completedBy ?? ''}` : ''" />
        <NxFichaField v-if="s.cancelledAt" label="Anulada" :display="fmtDateTime(s.cancelledAt)" />
        <NxFichaField label="Generada" :display="`${fmtDateTime(s.createdAt)} - ${s.createdBy ?? ''}`" />
        <NxFichaField label="Notas" :model-value="s.notes" full />
      </NxFicha>

      <h3 class="seccion">Cobros incluidos</h3>
      <NxTable :columns="paymentColumns" :rows="s.payments ?? []" :row-key="(r) => r.id" :clickable="false" empty="Sin cobros" />
    </template>

    <NxWindow :open="completing" :title="payout ? 'Registrar transferencia' : 'Registrar pago de comision'"
      :subtitle="s ? `${s.code} - ${money(s.amountDue)}` : ''" :icon="CircleCheck" :width="460" :server-error="serverError" @close="completing = false">
      <form class="formulario" novalidate @submit.prevent="complete">
        <NxField v-model="form.transferReference" :label="payout ? 'N° de la transferencia bancaria' : 'N° del deposito o transferencia recibida'"
          :filter="filters.reference" :maxlength="100" :error="errors.transferReference" />
        <NxField v-model="form.notes" label="Notas (opcional)" :filter="filters.text" :maxlength="200" :error="errors.notes" />
      </form>
      <template #footer>
        <NxButton @click="completing = false">Cancelar</NxButton>
        <NxButton tone="verde" :icon="Save" :loading="saving" @click="complete">Registrar</NxButton>
      </template>
    </NxWindow>
  </NxWindow>
</template>

<style scoped>
.explica {
  margin-bottom: 14px;
}

.monto-grande {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
  padding: 14px 18px;
  margin-bottom: 18px;
}

.monto-grande span {
  color: var(--tenue);
  font-weight: 600;
}

.monto-grande strong {
  font: 800 26px/1.1 var(--fuente);
  color: var(--tinta);
}

.seccion {
  margin: 22px 0 10px;
  font: 700 14px/1.3 var(--fuente);
  color: var(--tinta);
}

.formulario {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
</style>
