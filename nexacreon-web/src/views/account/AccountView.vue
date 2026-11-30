<script setup lang="ts">
// Mi cuenta: datos del usuario y cambio de contrasena. El usuario de comercio ademas ve los datos
// de su comercio (solo lectura: los cambia Nexacreon), puede generar una nueva API key y configurar
// la integracion (duracion del QR y avisos automaticos).
import { computed, onMounted, reactive, ref } from 'vue'
import { KeyRound, Lock, Plug, Save, ShieldCheck, Store, UserRound } from 'lucide-vue-next'
import NxPageHeader from '@/components/ui/NxPageHeader.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxField from '@/components/ui/NxField.vue'
import NxFicha from '@/components/ui/NxFicha.vue'
import NxFichaField from '@/components/ui/NxFichaField.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import ApiKeyRevealWindow from '../shared/ApiKeyRevealWindow.vue'
import MerchantIntegration from '../shared/MerchantIntegration.vue'
import { api } from '@/lib/api'
import { v, validate } from '@/lib/rules'
import { bankAccountType, bankEnvironments, currencies, label, roles, settlementMode } from '@/lib/labels'
import { fmtDateTime, fmtNumber } from '@/lib/format'
import type { Merchant, NewApiKey } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'
import { withLoading } from '@/composables/useLoading'
import { useSession } from '@/stores/session'
import { useSystem } from '@/stores/system'

const session = useSession()
const system = useSystem()
const merchant = ref<Merchant | null>(null)
const merchantError = ref<string | null>(null)

onMounted(async () => {
  if (session.isAdmin) return
  try {
    merchant.value = await api.get<Merchant>('/api/panel/merchant')
  } catch (e) {
    merchantError.value = (e as Error).message
  }
})

// ---- contrasena
const pwd = reactive({ currentPassword: '', newPassword: '', confirm: '' })
const { errors, serverError, reset, fromApi } = useFormErrors()
const saving = ref(false)

async function changePassword() {
  reset()
  errors.value = validate(pwd, {
    currentPassword: [v.required('Ingrese la contrasena actual')],
    newPassword: [v.required('Ingrese la contrasena nueva'), v.minLength(8), v.max(72)],
    confirm: [v.required('Repita la contrasena nueva'), (x: string) => (x === pwd.newPassword ? null : 'No coincide con la nueva')],
  })
  if (!errors.value.newPassword && pwd.newPassword && pwd.newPassword === pwd.currentPassword) errors.value.newPassword = 'Debe ser distinta de la actual'
  if (Object.keys(errors.value).length) return
  saving.value = true
  try {
    await session.changePassword(pwd.currentPassword, pwd.newPassword)
    Object.assign(pwd, { currentPassword: '', newPassword: '', confirm: '' })
    dialog.success('Contrasena cambiada', 'Se cerraron sus sesiones en otros equipos. Use la nueva contrasena la proxima vez que ingrese.')
  } catch (e) {
    fromApi(e, 'No se pudo cambiar la contrasena')
  } finally {
    saving.value = false
  }
}

// ---- API key del comercio
const newKey = ref<string | null>(null)
async function regenerateKey() {
  const ok = await dialog.confirm({
    title: 'Generar nueva API key',
    message: 'La API key actual dejara de funcionar de inmediato. Tendra que actualizarla en su sistema (tienda en linea, caja).',
    confirmText: 'Generar',
    tone: 'naranja',
  })
  if (!ok) return
  try {
    const k = await withLoading(() => api.post<NewApiKey>('/api/panel/merchant/api-key'))
    newKey.value = k.apiKey
    merchant.value = await api.get<Merchant>('/api/panel/merchant')
  } catch (e) {
    dialog.error('No se pudo generar la API key', (e as Error).message)
  }
}

const expires = computed(() => fmtDateTime(session.current?.expiresAt))
</script>

<template>
  <div class="pantalla">
    <NxPageHeader title="Mi cuenta" :subtitle="session.user?.fullName ?? ''" :icon="UserRound" />

    <div class="columnas">
      <section class="tarjeta bloque">
        <h2><UserRound :size="17" aria-hidden="true" /> Usuario</h2>
        <NxFicha>
          <NxFichaField label="Usuario" :model-value="session.user?.username" />
          <NxFichaField label="Nombre" :model-value="session.user?.fullName" />
          <NxFichaField label="Rol" :model-value="session.user?.role" :options="roles" badge />
          <NxFichaField v-if="!session.isAdmin" label="Comercio" :model-value="session.user?.merchantName" />
          <NxFichaField label="Sesion vence" :display="expires" />
          <NxFichaField v-if="session.isAdmin && system.info" label="Banco conectado" :display="label(bankEnvironments, system.info.bankEnvironment)" />
          <NxFichaField v-if="session.isAdmin && system.info" label="Comision por defecto" :display="`${fmtNumber(system.info.defaultCommissionPercent)} %`" />
        </NxFicha>
      </section>

      <section class="tarjeta bloque">
        <h2><Lock :size="17" aria-hidden="true" /> Cambiar contrasena</h2>
        <NxAlert v-if="serverError" tone="error">{{ serverError }}</NxAlert>
        <form class="formulario" novalidate @submit.prevent="changePassword">
          <NxField v-model="pwd.currentPassword" label="Contrasena actual" type="password" autocomplete="current-password" :maxlength="72" :error="errors.currentPassword" />
          <NxField v-model="pwd.newPassword" label="Contrasena nueva" type="password" autocomplete="new-password" :maxlength="72" :error="errors.newPassword" help="Minimo 8 caracteres." />
          <NxField v-model="pwd.confirm" label="Repita la contrasena nueva" type="password" autocomplete="new-password" :maxlength="72" :error="errors.confirm" />
          <div class="pie">
            <NxButton tone="verde" type="submit" :icon="Save" :loading="saving">Cambiar contrasena</NxButton>
          </div>
        </form>
      </section>
    </div>

    <template v-if="!session.isAdmin">
      <NxAlert v-if="merchantError" tone="error" title="No se pudieron cargar los datos del comercio">{{ merchantError }}</NxAlert>
      <section v-if="merchant" class="tarjeta bloque">
        <h2><Store :size="17" aria-hidden="true" /> Mi comercio</h2>
        <p class="explica">Para cambiar estos datos o la cuenta bancaria, comuniquese con Nexacreon.</p>
        <NxFicha>
          <NxFichaField label="Nombre comercial" :model-value="merchant.tradeName" />
          <NxFichaField label="Razon social" :model-value="merchant.legalName" />
          <NxFichaField label="NIT" :model-value="merchant.taxId" />
          <NxFichaField label="Comision Nexacreon" :display="`${fmtNumber(merchant.commissionPercent)} %`" />
          <NxFichaField label="A donde va el dinero" :model-value="merchant.settlementMode" :options="settlementMode" badge />
          <NxFichaField label="Banco" :model-value="merchant.bankAccount?.bankName" />
          <NxFichaField label="Cuenta" :display="merchant.bankAccount ? `${bankAccountType.find((o) => o.value === merchant!.bankAccount!.accountType)?.label ?? ''} ${merchant.bankAccount.accountNumber}` : ''" />
          <NxFichaField label="Moneda de la cuenta" :model-value="merchant.bankAccount?.currency" :options="currencies" />
          <NxFichaField label="Titular" :model-value="merchant.bankAccount?.holderName" />
        </NxFicha>

        <div class="api">
          <div>
            <h3><KeyRound :size="16" aria-hidden="true" /> API key</h3>
            <p class="explica">
              {{ merchant.apiKey.configured ? `Activa, empieza con ${merchant.apiKey.prefix}... (generada ${fmtDateTime(merchant.apiKey.createdAt)}).` : 'Todavia no tiene API key.' }}
              Su sistema la envia en el encabezado X-Api-Key para crear cobros.
            </p>
          </div>
          <NxButton tone="naranja" :icon="ShieldCheck" @click="regenerateKey">{{ merchant.apiKey.configured ? 'Generar nueva' : 'Generar API key' }}</NxButton>
        </div>
      </section>

      <section v-if="merchant" class="tarjeta bloque">
        <h2><Plug :size="17" aria-hidden="true" /> Integracion con su sistema</h2>
        <MerchantIntegration :merchant="merchant" base-path="/api/panel/merchant" @updated="(x) => (merchant = x)" />
      </section>
    </template>

    <ApiKeyRevealWindow :open="!!newKey" :api-key="newKey" :merchant-name="merchant?.tradeName" @close="newKey = null" />
  </div>
</template>

<style scoped>
.pantalla {
  display: flex;
  flex-direction: column;
  gap: 18px;
  max-width: 1100px;
  margin: 0 auto;
}

.columnas {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 18px;
  align-items: start;
}

.bloque {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 20px 22px 22px;
}

h2 {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font: 700 16px/1.3 var(--fuente);
  color: var(--tinta);
}

h3 {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font: 700 14.5px/1.3 var(--fuente);
  color: var(--tinta);
  margin-bottom: 4px;
}

.formulario {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.pie {
  display: flex;
  justify-content: flex-end;
}

.explica {
  color: var(--tenue);
  font-size: 13px;
}

.api {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  padding-top: 14px;
  border-top: 1px solid var(--linea-suave);
}

@media (max-width: 400px) {
  .columnas {
    grid-template-columns: 1fr;
  }

  .bloque {
    padding: 16px;
  }
}
</style>
