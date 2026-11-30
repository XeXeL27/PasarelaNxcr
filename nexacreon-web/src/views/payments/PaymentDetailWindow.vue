<script setup lang="ts">
// Ficha del cobro (solo vista: un cobro no se edita). Acciones arriba: consultar al banco,
// ver el QR, simular el pago (solo simulador) y anular (naranja -> rojo).
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Ban, Eye, EyeOff, HandCoins, Landmark, Receipt, Send } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxFicha from '@/components/ui/NxFicha.vue'
import NxFichaField from '@/components/ui/NxFichaField.vue'
import { api } from '@/lib/api'
import { fundsDestination, paymentStatus } from '@/lib/labels'
import { fmtDate, fmtDateTime, fmtMoney } from '@/lib/format'
import type { Payment } from '@/lib/types'
import { dialog } from '@/composables/useDialog'
import { withLoading } from '@/composables/useLoading'
import { useSession } from '@/stores/session'
import { useSystem } from '@/stores/system'

const props = defineProps<{ open: boolean; paymentId: string | null }>()
const emit = defineEmits<{ close: []; changed: [] }>()

const session = useSession()
const system = useSystem()
const router = useRouter()
const payment = ref<Payment | null>(null)
const showQr = ref(false)
const error = ref<string | null>(null)
const busy = ref<string | null>(null)

async function load(refresh = false) {
  if (!props.paymentId) return
  error.value = null
  try {
    payment.value = await api.get<Payment>(`/api/panel/payments/${props.paymentId}?includeQr=true&refresh=${refresh}`)
  } catch (e) {
    error.value = (e as Error).message
  }
}

watch(
  () => [props.open, props.paymentId] as const,
  ([open]) => {
    if (open) {
      payment.value = null
      showQr.value = false
      withLoading(() => load())
    }
  },
)

const pending = computed(() => payment.value?.status === 'PENDING')

async function queryBank() {
  busy.value = 'banco'
  const before = payment.value?.status
  await load(true)
  busy.value = null
  if (!error.value && payment.value) {
    if (payment.value.status !== before) emit('changed')
    if (payment.value.status === 'PAID' && before !== 'PAID') dialog.success('Pago confirmado', 'El banco confirmo el pago.')
  }
}

async function simulate() {
  if (!payment.value?.providerQrId) return
  busy.value = 'simular'
  try {
    await api.post(`/sim/qr/${payment.value.providerQrId}/pay`, { originName: 'CLIENTE DE PRUEBA' })
    await load()
    emit('changed')
    if (payment.value?.status === 'PAID') dialog.success('Pago recibido', 'El simulador pago el QR y el banco lo confirmo.')
  } catch (e) {
    dialog.error('No se pudo simular el pago', (e as Error).message)
  } finally {
    busy.value = null
  }
}

async function cancel() {
  if (!payment.value) return
  const ok = await dialog.confirm({
    title: 'Anular cobro',
    message: `El QR de ${fmtMoney(payment.value.amount, payment.value.currency)} ya no se podra pagar.`,
    confirmText: 'Anular',
    tone: 'rojo',
  })
  if (!ok) return
  try {
    const p = await withLoading(() => api.post<Payment>(`/api/panel/payments/${payment.value!.id}/cancel`))
    emit('changed')
    if (p.status === 'CANCELLED') {
      await dialog.error('Cobro anulado', 'El QR ya no se puede pagar.')
      emit('close')
    } else {
      payment.value = { ...p, qrImageBase64: payment.value.qrImageBase64 }
      dialog.success('No se anulo', `El banco informo que el cobro ya esta ${p.status === 'PAID' ? 'pagado' : 'cerrado'}.`)
    }
  } catch (e) {
    dialog.error('No se pudo anular', (e as Error).message)
  }
}

function openSettlement() {
  if (!payment.value?.settlementId) return
  emit('close')
  router.push({ path: '/liquidaciones', query: { ver: payment.value.settlementId } })
}

const title = computed(() => (payment.value ? `Cobro ${payment.value.externalReference}` : 'Cobro'))
const subtitle = computed(() =>
  payment.value ? `${fmtMoney(payment.value.amount, payment.value.currency)} - ${payment.value.description}` : 'Cargando...',
)
</script>

<template>
  <NxWindow :open="open" :title="title" :subtitle="subtitle" :icon="Receipt" :width="640" :server-error="error" @close="emit('close')">
    <template v-if="payment" #actions>
      <NxButton v-if="pending" tone="morado" size="chico" :icon="Landmark" :loading="busy === 'banco'" loading-text="Consultando..." @click="queryBank">
        Consultar al banco
      </NxButton>
      <NxButton v-if="payment.qrImageBase64" tone="turquesa" size="chico" :icon="showQr ? EyeOff : Eye" @click="showQr = !showQr">
        {{ showQr ? 'Ocultar QR' : 'Ver QR' }}
      </NxButton>
      <NxButton v-if="pending && system.info?.simulator" tone="celeste" size="chico" :icon="Send" :loading="busy === 'simular'" loading-text="Pagando..." @click="simulate">
        Simular pago
      </NxButton>
      <NxButton v-if="payment.settlementId" tone="oscuro" size="chico" :icon="HandCoins" @click="openSettlement">Ver liquidacion</NxButton>
      <NxButton v-if="pending" tone="rojo" size="chico" :icon="Ban" @click="cancel">Anular</NxButton>
    </template>

    <template v-if="payment">
      <Transition name="qr">
        <div v-if="showQr && payment.qrImageBase64" class="panel-hundido qr">
          <img :src="`data:image/png;base64,${payment.qrImageBase64}`" alt="Codigo QR del cobro" />
        </div>
      </Transition>

      <NxFicha>
        <NxFichaField label="Estado" :model-value="payment.status" :options="paymentStatus" badge />
        <NxFichaField label="Monto" :display="fmtMoney(payment.amount, payment.currency)" />
        <NxFichaField label="Comision Nexacreon" :display="fmtMoney(payment.commission, payment.currency)" />
        <NxFichaField label="Neto del comercio" :display="fmtMoney(payment.netAmount, payment.currency)" />
        <NxFichaField label="Destino del dinero" :model-value="payment.fundsDestination" :options="fundsDestination" badge />
        <NxFichaField v-if="session.isAdmin" label="Comercio" :display="system.merchantName(payment.merchantId)" />
        <NxFichaField label="Referencia" :model-value="payment.externalReference" />
        <NxFichaField label="Descripcion" :model-value="payment.description" full />
        <NxFichaField label="QR en el banco" :model-value="payment.providerQrId" />
        <NxFichaField label="Comprobante" :model-value="payment.voucherId" />
        <NxFichaField label="Vence" :display="payment.expiresAt ? fmtDateTime(payment.expiresAt) : fmtDate(payment.expiresOn)" />
        <NxFichaField label="Creado" :display="fmtDateTime(payment.createdAt)" />
        <NxFichaField label="Pagado" :display="fmtDateTime(payment.paidAt)" />
        <NxFichaField label="Liquidacion" :display="payment.settlementId ? 'Incluido en una liquidacion' : payment.status === 'PAID' ? 'Por liquidar' : ''" />
      </NxFicha>
    </template>
  </NxWindow>
</template>

<style scoped>
.qr {
  display: grid;
  place-items: center;
  padding: 16px;
  margin-bottom: 18px;
}

.qr img {
  width: 240px;
  height: 240px;
  border-radius: 8px;
  background: #fff;
  image-rendering: pixelated;
}

.qr-enter-active,
.qr-leave-active { transition: opacity 0.2s, transform 0.24s var(--ease-out-cubic); }
.qr-enter-from,
.qr-leave-to { opacity: 0; transform: translateY(-6px); }
</style>
