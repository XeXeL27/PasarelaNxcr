<script setup lang="ts">
// Nuevo cobro QR: formulario -> QR generado. Mientras el QR esta pendiente se consulta el
// estado cada 3 s (y al banco cada 15 s, por si el webhook no llega). Al pagarse: modal verde.
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { CircleDollarSign, QrCode, Save, Send } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxField from '@/components/ui/NxField.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxBadge from '@/components/ui/NxBadge.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import { api } from '@/lib/api'
import { filters, v, validate } from '@/lib/rules'
import { currencies, find, paymentStatus, qrLifetimeLabel, qrLifetimes } from '@/lib/labels'
import { fmtDate, fmtDateTime, fmtMoney } from '@/lib/format'
import type { Payment } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'
import { useSession } from '@/stores/session'
import { useSystem } from '@/stores/system'

const props = defineProps<{ open: boolean; merchantId?: string | null }>()
const emit = defineEmits<{ close: []; changed: [] }>()

const session = useSession()
const system = useSystem()
const { errors, serverError, reset, fromApi } = useFormErrors()

const merchantOptions = computed(() =>
  system.merchants.filter((m) => m.status === 'ACTIVE').map((m) => ({ value: m.id, label: m.tradeName })),
)

function newReference() {
  const d = new Date()
  const p = (n: number) => String(n).padStart(2, '0')
  return `NX-${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}-${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`
}

const empty = () => ({
  merchantId: props.merchantId ?? '',
  externalReference: newReference(),
  amount: '',
  currency: 'BOB',
  description: '',
  /** Vacio = la duracion configurada para el comercio. */
  expiresInMinutes: '',
})
const form = reactive(empty())

/** "Segun el comercio (30 minutos)" si se conoce la duracion del comercio elegido. */
const lifetimePlaceholder = computed(() => {
  const id = session.isAdmin ? form.merchantId : session.user?.merchantId
  const m = system.merchants.find((x) => x.id === id)
  return m ? `SEGUN EL COMERCIO (${qrLifetimeLabel(m.qrLifetimeMinutes)})` : 'SEGUN EL COMERCIO'
})
const saving = ref(false)
const payment = ref<Payment | null>(null)
const simulating = ref(false)

let poll: ReturnType<typeof setInterval> | null = null
let polls = 0

watch(
  () => props.open,
  (open) => {
    if (open) {
      Object.assign(form, empty())
      payment.value = null
      reset()
    } else stopPolling()
  },
)

const dirty = computed(() => !payment.value && (!!form.amount || !!form.description))

async function beforeClose() {
  if (!dirty.value) return true
  return dialog.confirm({ title: 'Descartar cobro', message: 'Los datos ingresados se perderan.', confirmText: 'Descartar', tone: 'rojo' })
}

async function submit() {
  reset()
  const rules: Record<string, ((x: string) => string | null)[]> = {
    externalReference: [v.required('Ingrese la referencia'), v.max(100)],
    amount: [v.required('Ingrese el monto'), v.range(0.1, 100000, 'Entre 0.10 y 100000.00')],
    currency: [v.required('Elija la moneda')],
    description: [v.required('Ingrese la descripcion'), v.max(60)],
  }
  if (session.isAdmin) rules.merchantId = [v.required('Elija el comercio')]
  errors.value = validate(form, rules)
  if (Object.keys(errors.value).length) return

  saving.value = true
  try {
    payment.value = await api.post<Payment>('/api/panel/payments/qr', {
      merchantId: session.isAdmin ? form.merchantId : null,
      externalReference: form.externalReference,
      amount: Number(form.amount),
      currency: form.currency,
      description: form.description.trim(),
      expiresInMinutes: form.expiresInMinutes ? Number(form.expiresInMinutes) : null,
    })
    emit('changed')
    if (payment.value.status === 'PENDING') startPolling()
  } catch (e) {
    fromApi(e, 'No se pudo generar el QR')
  } finally {
    saving.value = false
  }
}

function startPolling() {
  stopPolling()
  polls = 0
  poll = setInterval(async () => {
    if (!payment.value) return
    polls++
    try {
      const refresh = polls % 5 === 0
      const p = await api.get<Payment>(`/api/panel/payments/${payment.value.id}?includeQr=true&refresh=${refresh}`)
      payment.value = p
      if (p.status !== 'PENDING') {
        stopPolling()
        emit('changed')
        if (p.status === 'PAID') {
          emit('close')
          dialog.success('Pago recibido', `${fmtMoney(p.amount, p.currency)} de la referencia ${p.externalReference}.`)
        }
      }
    } catch {
      /* se reintenta en la proxima vuelta */
    }
  }, 3000)
}

function stopPolling() {
  if (poll) clearInterval(poll)
  poll = null
}

async function simulatePay() {
  if (!payment.value?.providerQrId) return
  simulating.value = true
  try {
    await api.post(`/sim/qr/${payment.value.providerQrId}/pay`, { originName: 'CLIENTE DE PRUEBA' })
  } catch (e) {
    dialog.error('No se pudo simular el pago', (e as Error).message)
  } finally {
    simulating.value = false
  }
}

onBeforeUnmount(stopPolling)

const statusOption = computed(() => (payment.value ? find(paymentStatus, payment.value.status) : undefined))
</script>

<template>
  <NxWindow
    :open="open"
    :title="payment ? 'QR generado' : 'Nuevo cobro QR'"
    :subtitle="payment ? 'Muestre este codigo al cliente para que pague desde su banco' : 'Genere un QR para cobrar con cualquier banco'"
    :icon="QrCode"
    :server-error="serverError"
    :before-close="beforeClose"
    @close="emit('close')"
  >
    <!-- FORMULARIO -->
    <form v-if="!payment" class="formulario" novalidate @submit.prevent="submit">
      <NxField
        v-if="session.isAdmin"
        v-model="form.merchantId"
        label="Comercio"
        type="select"
        :options="merchantOptions"
        :error="errors.merchantId"
        placeholder="Elija el comercio..."
      />
      <NxField
        v-model="form.externalReference"
        label="Referencia de la orden"
        :filter="filters.reference"
        :maxlength="100"
        :error="errors.externalReference"
        help="Si repite una referencia, se devuelve el mismo cobro (no se genera otro QR)."
      />
      <div class="dos">
        <NxField
          v-model="form.amount"
          label="Monto"
          :filter="filters.decimal"
          inputmode="decimal"
          :maxlength="9"
          :prefix="form.currency === 'USD' ? '$us' : 'Bs'"
          :error="errors.amount"
          placeholder="0.00"
        />
        <NxField v-model="form.currency" label="Moneda" type="select" :options="currencies" :error="errors.currency" />
      </div>
      <NxField
        v-model="form.description"
        label="Descripcion (la ve el cliente en su banco)"
        :filter="filters.text"
        :maxlength="60"
        :error="errors.description"
        :help="`${form.description.length} de 60 caracteres`"
      />
      <NxField
        v-model="form.expiresInMinutes"
        label="Duracion del QR"
        type="select"
        :options="qrLifetimes"
        :placeholder="lifetimePlaceholder"
        :error="errors.expiresInMinutes"
        help="Si no se paga en ese tiempo, el QR se anula solo. Maximo un dia."
      />
    </form>

    <!-- QR GENERADO -->
    <div v-else class="qr-vista">
      <div class="panel-hundido marco-qr">
        <img v-if="payment.qrImageBase64" :src="`data:image/png;base64,${payment.qrImageBase64}`" alt="Codigo QR de cobro" />
        <span v-if="payment.status === 'PENDING'" class="pulso" aria-hidden="true" />
      </div>
      <div class="datos">
        <p class="monto cifra">{{ fmtMoney(payment.amount, payment.currency) }}</p>
        <p class="descripcion">{{ payment.description }}</p>
        <NxBadge v-if="statusOption" :tone="statusOption.tone" :text="statusOption.label" />
        <dl>
          <dt>Referencia</dt><dd>{{ payment.externalReference }}</dd>
          <dt>Comision</dt><dd class="cifra">{{ fmtMoney(payment.commission, payment.currency) }}</dd>
          <dt>Neto</dt><dd class="cifra">{{ fmtMoney(payment.netAmount, payment.currency) }}</dd>
          <dt>Vence</dt><dd>{{ payment.expiresAt ? fmtDateTime(payment.expiresAt) : fmtDate(payment.expiresOn) }}</dd>
        </dl>
        <NxAlert v-if="payment.status === 'PENDING'" tone="info">Esperando el pago. Esta ventana se actualiza sola.</NxAlert>
      </div>
    </div>

    <template #footer>
      <template v-if="!payment">
        <NxButton @click="emit('close')">Cancelar</NxButton>
        <NxButton tone="verde" :icon="Save" :loading="saving" loading-text="Generando..." @click="submit">Generar QR</NxButton>
      </template>
      <template v-else>
        <NxButton
          v-if="system.info?.simulator && payment.status === 'PENDING'"
          tone="celeste"
          :icon="Send"
          :loading="simulating"
          loading-text="Pagando..."
          @click="simulatePay"
        >
          Simular pago
        </NxButton>
        <NxButton tone="primario" :icon="CircleDollarSign" @click="emit('close')">Listo</NxButton>
      </template>
    </template>
  </NxWindow>
</template>

<style scoped>
.formulario {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.dos {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}

@media (max-width: 420px) {
  .dos {
    grid-template-columns: 1fr;
  }
}

.qr-vista {
  display: flex;
  flex-wrap: wrap;
  gap: 20px;
  align-items: flex-start;
}

.marco-qr {
  position: relative;
  flex: 0 0 auto;
  padding: 14px;
  margin: 0 auto;
}

.marco-qr img {
  display: block;
  width: 220px;
  height: 220px;
  border-radius: 8px;
  background: #fff;
  image-rendering: pixelated;
}

.pulso {
  position: absolute;
  inset: 6px;
  border-radius: 12px;
  border: 2px solid var(--dorado);
  animation: pulso 1.6s ease-out infinite;
  pointer-events: none;
}

@keyframes pulso {
  0% { opacity: 0.9; transform: scale(0.98); }
  100% { opacity: 0; transform: scale(1.04); }
}

.datos {
  flex: 1 1 200px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
}

.monto {
  font: 800 28px/1.1 var(--fuente);
  color: var(--tinta);
}

.descripcion {
  color: var(--tenue);
}

dl {
  display: grid;
  grid-template-columns: auto 1fr;
  gap: 4px 12px;
  margin: 6px 0;
  font-size: 13.5px;
}

dt {
  color: var(--tenue);
  font-weight: 600;
}

dd {
  margin: 0;
  overflow-wrap: anywhere;
}
</style>
