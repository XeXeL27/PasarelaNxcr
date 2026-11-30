<script setup lang="ts">
// Alta de comercio: datos generales y, opcional, la cuenta bancaria para liquidaciones.
import { computed, reactive, ref, watch } from 'vue'
import { Save, Store } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxField from '@/components/ui/NxField.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import { api } from '@/lib/api'
import { filters, validate } from '@/lib/rules'
import { bankAccountType, banks, currencies, qrLifetimes, settlementMode } from '@/lib/labels'
import type { Merchant } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'
import { useSystem } from '@/stores/system'
import {
  bankFrom, bankIsEmpty, bankPayload, bankRules, modeHelp, profileFrom, profilePayload, profileRules, qrLifetimeHelp,
} from './merchantForm'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; created: [m: Merchant] }>()
const system = useSystem()
const { errors, serverError, reset, fromApi } = useFormErrors()

const profile = reactive(profileFrom(null, system.info?.defaultCommissionPercent ?? 1))
const bank = reactive(bankFrom(null))
const saving = ref(false)

watch(
  () => props.open,
  (o) => {
    if (o) {
      Object.assign(profile, profileFrom(null, system.info?.defaultCommissionPercent ?? 1))
      Object.assign(bank, bankFrom(null))
      reset()
    }
  },
)

const dirty = computed(() => !!(profile.tradeName || profile.legalName || profile.taxId || !bankIsEmpty(bank)))

async function beforeClose() {
  if (!dirty.value) return true
  return dialog.confirm({ title: 'Descartar comercio', message: 'Los datos ingresados se perderan.', confirmText: 'Descartar', tone: 'rojo' })
}

async function submit() {
  reset()
  const withBank = !bankIsEmpty(bank)
  errors.value = { ...validate(profile, profileRules), ...(withBank ? validate(bank, bankRules) : {}) }
  if (Object.keys(errors.value).length) {
    serverError.value = 'Revise los campos marcados'
    return
  }
  saving.value = true
  try {
    const m = await api.post<Merchant>('/api/admin/merchants', {
      profile: profilePayload(profile),
      bankAccount: withBank ? bankPayload(bank) : null,
    })
    await system.loadMerchants()
    emit('created', m)
    await dialog.success(
      'Comercio registrado',
      m.settlementMode === 'DIRECT'
        ? `${m.tradeName} cobra en su propia cuenta: cargue sus credenciales del banco en la ficha para que pueda generar QR.`
        : `${m.tradeName} ya puede generar cobros QR.`,
    )
  } catch (e) {
    fromApi(e, 'No se pudo registrar el comercio')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <NxWindow :open="open" title="Agregar comercio" subtitle="Registre un comercio para que cobre con QR" :icon="Store" :width="640"
    :server-error="serverError" :before-close="beforeClose" @close="emit('close')">
    <form class="formulario" novalidate @submit.prevent="submit">
      <h3 class="seccion">Datos generales</h3>
      <div class="grilla">
        <NxField v-model="profile.tradeName" label="Nombre comercial" :filter="filters.businessName" :maxlength="100" :error="errors.tradeName" />
        <NxField v-model="profile.legalName" label="Razon social" :filter="filters.businessName" :maxlength="150" :error="errors.legalName" />
        <NxField v-model="profile.taxId" label="NIT" :filter="filters.digits" inputmode="numeric" :maxlength="15" :error="errors.taxId" />
        <NxField v-model="profile.contactName" label="Nombre del contacto" :filter="filters.personName" :maxlength="100" :error="errors.contactName" />
        <NxField v-model="profile.email" label="Correo" type="email" :filter="filters.email" :maxlength="120" :error="errors.email" inputmode="email" />
        <NxField v-model="profile.phone" label="Telefono" :filter="filters.digits" inputmode="tel" :maxlength="15" :error="errors.phone" />
        <NxField v-model="profile.commissionPercent" label="Comision Nexacreon" :filter="filters.decimal" inputmode="decimal" :maxlength="5" suffix="%" :error="errors.commissionPercent" />
        <NxField v-model="profile.settlementMode" label="A donde va el dinero" type="select" :options="settlementMode" :error="errors.settlementMode" />
        <NxField v-model="profile.qrLifetimeMinutes" label="Duracion del QR" type="select" :options="qrLifetimes" :error="errors.qrLifetimeMinutes" :help="qrLifetimeHelp" />
      </div>
      <NxAlert tone="info">{{ modeHelp[profile.settlementMode] }}</NxAlert>

      <h3 class="seccion">Cuenta bancaria <span class="opcional">(opcional, se puede cargar despues)</span></h3>
      <div class="grilla">
        <NxField v-model="bank.bankName" label="Banco" type="select" :options="banks" :error="errors.bankName" />
        <NxField v-model="bank.accountType" label="Tipo de cuenta" type="select" :options="bankAccountType" :error="errors.accountType" />
        <NxField v-model="bank.accountNumber" label="Numero de cuenta" :filter="filters.digits" inputmode="numeric" :maxlength="20" :error="errors.accountNumber" />
        <NxField v-model="bank.currency" label="Moneda de la cuenta" type="select" :options="currencies" :error="errors.currency" />
        <NxField v-model="bank.holderName" label="Titular" :filter="filters.businessName" :maxlength="120" :error="errors.holderName" />
        <NxField v-model="bank.holderDocument" label="CI o NIT del titular" :filter="filters.document" :maxlength="20" :error="errors.holderDocument" />
      </div>
    </form>
    <template #footer>
      <NxButton @click="emit('close')">Cancelar</NxButton>
      <NxButton tone="verde" :icon="Save" :loading="saving" @click="submit">Guardar</NxButton>
    </template>
  </NxWindow>
</template>

<style scoped>
.formulario {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.seccion {
  font: 700 14px/1.3 var(--fuente);
  color: var(--tinta);
  padding-bottom: 6px;
  border-bottom: 1px solid var(--linea-suave);
}

.seccion:not(:first-child) {
  margin-top: 8px;
}

.opcional {
  font-weight: 500;
  color: var(--tenue);
  font-size: 12.5px;
}

.grilla {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 14px 16px;
}
</style>
