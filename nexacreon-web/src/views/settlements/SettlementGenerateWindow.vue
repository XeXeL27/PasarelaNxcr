<script setup lang="ts">
// Generar liquidacion: comercio + fecha de corte. Muestra lo pendiente antes de confirmar.
// El servidor arma una liquidacion por moneda y por destino del dinero (pago al comercio o
// cobro de comision), con todos los cobros pagados hasta la fecha de corte.
import { computed, reactive, ref, watch } from 'vue'
import { FilePlus2, HandCoins } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxField from '@/components/ui/NxField.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import { api, query } from '@/lib/api'
import { v, validate } from '@/lib/rules'
import { fmtMoney, todayIso } from '@/lib/format'
import type { CurrencySummary, Settlement } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'
import { useSystem } from '@/stores/system'

const props = defineProps<{ open: boolean; merchantId?: string | null }>()
const emit = defineEmits<{ close: []; created: [list: Settlement[]] }>()
const system = useSystem()
const { errors, serverError, reset, fromApi } = useFormErrors()

const form = reactive({ merchantId: '', cutoffDate: todayIso() })
const preview = ref<CurrencySummary[] | null>(null)
const loadingPreview = ref(false)
const saving = ref(false)

const merchantOptions = computed(() => system.merchants.map((m) => ({ value: m.id, label: m.tradeName })))
const merchant = computed(() => system.merchants.find((m) => m.id === form.merchantId))

watch(
  () => props.open,
  (o) => {
    if (o) {
      Object.assign(form, { merchantId: props.merchantId ?? '', cutoffDate: todayIso() })
      preview.value = null
      reset()
    }
  },
)

watch(
  () => form.merchantId,
  async (id) => {
    preview.value = null
    if (!id) return
    loadingPreview.value = true
    try {
      preview.value = await api.get<CurrencySummary[]>(`/api/panel/summary${query({ merchantId: id })}`)
    } catch {
      preview.value = null
    } finally {
      loadingPreview.value = false
    }
  },
)

const lines = computed(() =>
  (preview.value ?? []).flatMap((s) => {
    const out: { text: string; amount: string }[] = []
    if (s.unsettledPayoutCount) out.push({ text: `Pago al comercio (${s.unsettledPayoutCount} cobros recaudados por Nexacreon)`, amount: fmtMoney(s.unsettledPayout, s.currency) })
    if (s.unsettledCommissionCount) out.push({ text: `Comision a cobrar (${s.unsettledCommissionCount} cobros en la cuenta del comercio)`, amount: fmtMoney(s.unsettledCommission, s.currency) })
    return out
  }),
)

const nothing = computed(() => preview.value !== null && !lines.value.length)
const needsBank = computed(() => !!merchant.value && !merchant.value.bankAccount && (preview.value ?? []).some((s) => s.unsettledPayoutCount > 0))

async function submit() {
  reset()
  errors.value = validate(form, { merchantId: [v.required('Elija el comercio')], cutoffDate: [v.required('Elija la fecha de corte')] })
  if (Object.keys(errors.value).length) return
  const ok = await dialog.confirm({
    title: 'Generar liquidacion',
    message: `Se agruparan los cobros pagados de ${merchant.value?.tradeName} hasta el ${form.cutoffDate.split('-').reverse().join('/')}. Esos cobros ya no se podran incluir en otra liquidacion mientras esta no se anule.`,
    confirmText: 'Generar',
    tone: 'naranja',
  })
  if (!ok) return
  saving.value = true
  try {
    const list = await api.post<Settlement[]>('/api/admin/settlements', form)
    emit('created', list)
  } catch (e) {
    fromApi(e, 'No se pudo generar la liquidacion')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <NxWindow :open="open" title="Generar liquidacion" subtitle="Agrupe los cobros pagados de un comercio para transferirlos o cobrar la comision"
    :icon="HandCoins" :server-error="serverError" @close="emit('close')">
    <form class="formulario" novalidate @submit.prevent="submit">
      <NxField v-model="form.merchantId" label="Comercio" type="select" :options="merchantOptions" placeholder="Elija el comercio..." :error="errors.merchantId" />
      <NxField v-model="form.cutoffDate" label="Fecha de corte" type="date" :max="todayIso()" :error="errors.cutoffDate"
        help="Se incluyen los cobros pagados hasta este dia inclusive." />

      <div v-if="form.merchantId" class="panel-hundido previa">
        <p class="previa-titulo">Pendiente de liquidar a hoy</p>
        <p v-if="loadingPreview" class="tenue">Consultando...</p>
        <p v-else-if="nothing" class="tenue">Este comercio no tiene cobros pagados sin liquidar.</p>
        <ul v-else>
          <li v-for="l in lines" :key="l.text"><span>{{ l.text }}</span><strong class="cifra">{{ l.amount }}</strong></li>
        </ul>
      </div>
      <NxAlert v-if="needsBank" tone="aviso">Cargue primero la cuenta bancaria del comercio: hay cobros recaudados por Nexacreon que se le deben transferir.</NxAlert>
    </form>
    <template #footer>
      <NxButton @click="emit('close')">Cancelar</NxButton>
      <NxButton tone="verde" :icon="FilePlus2" :loading="saving" loading-text="Generando..." :disabled="nothing || needsBank" @click="submit">Generar</NxButton>
    </template>
  </NxWindow>
</template>

<style scoped>
.formulario {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.previa {
  padding: 14px 16px;
}

.previa-titulo {
  font-weight: 700;
  font-size: 13px;
  color: var(--tinta);
  margin-bottom: 8px;
}

.previa ul {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.previa li {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 13.5px;
}

.tenue {
  color: var(--tenue);
  font-size: 13.5px;
}
</style>
