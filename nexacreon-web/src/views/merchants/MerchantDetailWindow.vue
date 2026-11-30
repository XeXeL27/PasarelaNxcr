<script setup lang="ts">
// Expediente del comercio: pestanas Datos / Cuenta bancaria / Credenciales del banco / Integracion / Accesos.
// Editar (azul) convierte la ficha de la pestana en formulario; Guardar cambios (verde) pide
// confirmacion (naranja) y muestra el resultado (verde). Si hay cambios sin guardar, se pregunta
// antes de cambiar de pestana o cerrar.
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  Ban, CircleCheck, KeyRound, Landmark, Pencil, Plug, Plus, QrCode, Save, ShieldCheck, Store, Trash2, UserRound, Users, X,
} from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxTabs from '@/components/ui/NxTabs.vue'
import NxFicha from '@/components/ui/NxFicha.vue'
import NxFichaField from '@/components/ui/NxFichaField.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import NxTable from '@/components/ui/NxTable.vue'
import NxBadge from '@/components/ui/NxBadge.vue'
import ApiKeyRevealWindow from '../shared/ApiKeyRevealWindow.vue'
import UserCreateWindow from '../shared/UserCreateWindow.vue'
import UserDetailWindow from '../shared/UserDetailWindow.vue'
import MerchantIntegration from '../shared/MerchantIntegration.vue'
import { api } from '@/lib/api'
import { filters, v, validate } from '@/lib/rules'
import { bankAccountType, banks, currencies, find, label, merchantStatus, qrLifetimeLabel, qrLifetimes, settlementMode, userActive, type Option } from '@/lib/labels'
import { fmtDateTime, fmtNumber } from '@/lib/format'
import type { Column } from '@/lib/columns'
import type { AppUser, Merchant, NewApiKey } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'
import { withLoading } from '@/composables/useLoading'
import {
  bankFrom, bankPayload, bankRules, bankCredentialsFrom, modeHelp, profileFrom, profilePayload, profileRules,
  type BankForm, type BankCredentialsForm, type ProfileForm,
} from './merchantForm'

const props = defineProps<{ open: boolean; merchantId: string | null }>()
const emit = defineEmits<{ close: []; changed: [] }>()

const router = useRouter()
const { errors, serverError, reset, fromApi } = useFormErrors()

type Tab = 'datos' | 'banco' | 'credenciales' | 'integracion' | 'accesos'
const merchant = ref<Merchant | null>(null)
const users = ref<AppUser[]>([])
const tab = ref<Tab>('datos')
const editing = ref<Tab | null>(null)
const saving = ref(false)
const loadError = ref<string | null>(null)

const profile = reactive<ProfileForm>(profileFrom(null))
const bank = reactive<BankForm>(bankFrom(null))
const credentials = reactive<BankCredentialsForm>(bankCredentialsFrom(null))
let snapshot = ''

const destinationOptions: Option[] = [
  { value: '1', label: 'CUENTA 1' },
  { value: '2', label: 'CUENTA 2' },
]

async function load() {
  if (!props.merchantId) return
  loadError.value = null
  try {
    const [m, u] = await Promise.all([
      api.get<Merchant>(`/api/admin/merchants/${props.merchantId}`),
      api.get<AppUser[]>(`/api/admin/merchants/${props.merchantId}/users`),
    ])
    merchant.value = m
    users.value = u
  } catch (e) {
    loadError.value = (e as Error).message
  }
}

watch(
  () => [props.open, props.merchantId] as const,
  ([open]) => {
    if (open) {
      merchant.value = null
      users.value = []
      tab.value = 'datos'
      editing.value = null
      reset()
      withLoading(load)
    }
  },
)

const m = computed(() => merchant.value)
const inactive = computed(() => m.value?.status === 'INACTIVE')

// ---- edicion
function currentForm() {
  return editing.value === 'datos' ? profile : editing.value === 'banco' ? bank : credentials
}

const dirty = computed(() => !!editing.value && JSON.stringify(currentForm()) !== snapshot)

function startEdit() {
  if (!m.value || tab.value === 'accesos' || tab.value === 'integracion') return
  reset()
  if (tab.value === 'datos') Object.assign(profile, profileFrom(m.value))
  if (tab.value === 'banco') Object.assign(bank, bankFrom(m.value.bankAccount))
  if (tab.value === 'credenciales') Object.assign(credentials, bankCredentialsFrom(m.value))
  editing.value = tab.value
  snapshot = JSON.stringify(currentForm())
}

async function confirmDiscard() {
  if (!dirty.value) return true
  return dialog.confirm({ title: 'Descartar cambios', message: 'Los cambios que hizo no se guardaran.', confirmText: 'Descartar', tone: 'rojo' })
}

async function cancelEdit() {
  if (!(await confirmDiscard())) return
  editing.value = null
  reset()
}

async function changeTab(t: string) {
  if (t === tab.value) return
  if (editing.value) {
    if (!(await confirmDiscard())) return
    editing.value = null
    reset()
  }
  tab.value = t as Tab
}

async function beforeClose() {
  return editing.value ? confirmDiscard() : true
}

function validateCurrent() {
  if (editing.value === 'datos') return validate(profile, profileRules)
  if (editing.value === 'banco') return validate(bank, bankRules)
  const authRequired = !m.value?.bankCredentials.configured
  const e = validate(credentials, {
    accountId: [v.required('Ingrese el accountId del banco'), v.max(100), (x: string) => (/\s/.test(x) ? 'Sin espacios' : null)],
    authorizationId: authRequired ? [v.required('Ingrese la clave de autorizacion del banco'), v.max(200)] : [v.max(200)],
    destinationAccountId: [v.required('Elija la cuenta destino')],
  })
  return e
}

async function save() {
  if (!m.value || !editing.value) return
  reset()
  errors.value = validateCurrent()
  if (Object.keys(errors.value).length) {
    serverError.value = 'Revise los campos marcados'
    return
  }
  if (!dirty.value) {
    editing.value = null
    return
  }
  const what = { datos: 'los datos', banco: 'la cuenta bancaria', credenciales: 'las credenciales del banco' }[editing.value as 'datos' | 'banco' | 'credenciales']
  const ok = await dialog.confirm({ title: 'Guardar cambios', message: `Se actualizaran ${what} de ${m.value.tradeName}.`, confirmText: 'Guardar', tone: 'naranja' })
  if (!ok) return

  saving.value = true
  try {
    const base = `/api/admin/merchants/${m.value.id}`
    if (editing.value === 'datos') merchant.value = await api.put<Merchant>(base, profilePayload(profile))
    else if (editing.value === 'banco') merchant.value = await api.put<Merchant>(`${base}/bank-account`, bankPayload(bank))
    else
      merchant.value = await api.put<Merchant>(`${base}/bank-credentials`, {
        accountId: credentials.accountId.trim(),
        authorizationId: credentials.authorizationId.trim() || null,
        destinationAccountId: credentials.destinationAccountId,
      })
    editing.value = null
    emit('changed')
    dialog.success('Cambios guardados', `Se actualizaron ${what}.`)
  } catch (e) {
    fromApi(e, 'No se pudieron guardar los cambios')
  } finally {
    saving.value = false
  }
}

// ---- estado del comercio
async function changeStatus(action: 'suspend' | 'activate' | 'deactivate') {
  if (!m.value) return
  const name = m.value.tradeName
  const texts = {
    suspend: { title: 'Suspender comercio', message: `${name} no podra generar cobros hasta que lo reactive. Sus QR pendientes se pueden seguir pagando.`, confirmText: 'Suspender', tone: 'naranja' as const },
    activate: { title: 'Reactivar comercio', message: `${name} podra volver a generar cobros.`, confirmText: 'Reactivar', tone: 'verde' as const },
    deactivate: { title: 'Dar de baja', message: `${name} dejara de operar y de aparecer en las listas. Sus cobros y liquidaciones se conservan.`, confirmText: 'Dar de baja', tone: 'rojo' as const },
  }[action]
  if (!(await dialog.confirm(texts))) return
  try {
    merchant.value = await withLoading(() => api.post<Merchant>(`/api/admin/merchants/${m.value!.id}/${action}`))
    emit('changed')
    if (action === 'deactivate') {
      await dialog.error('Comercio dado de baja', `${name} ya no opera.`)
      emit('close')
    } else {
      dialog.success(action === 'suspend' ? 'Comercio suspendido' : 'Comercio reactivado', action === 'suspend' ? `${name} no puede generar cobros.` : `${name} ya puede generar cobros.`)
    }
  } catch (e) {
    dialog.error('No se pudo cambiar el estado', (e as Error).message)
  }
}

function viewPayments() {
  if (!m.value) return
  const id = m.value.id
  emit('close')
  router.push({ path: '/cobros', query: { comercio: id } })
}

// ---- accesos
const newKey = ref<string | null>(null)
const creatingUser = ref(false)
const selectedUser = ref<AppUser | null>(null)

async function regenerateKey() {
  if (!m.value) return
  const ok = await dialog.confirm({
    title: m.value.apiKey.configured ? 'Generar nueva API key' : 'Generar API key',
    message: m.value.apiKey.configured
      ? 'La API key actual dejara de funcionar de inmediato. El sistema del comercio tendra que usar la nueva.'
      : 'El sistema del comercio la usara para crear cobros por la API.',
    confirmText: 'Generar',
    tone: 'naranja',
  })
  if (!ok) return
  try {
    const k = await withLoading(() => api.post<NewApiKey>(`/api/admin/merchants/${m.value!.id}/api-key`))
    newKey.value = k.apiKey
    await load()
    emit('changed')
  } catch (e) {
    dialog.error('No se pudo generar la API key', (e as Error).message)
  }
}

function onUserCreated(u: AppUser) {
  creatingUser.value = false
  users.value = [...users.value, u]
}

function onUserChanged(u: AppUser) {
  users.value = users.value.map((x) => (x.id === u.id ? u : x))
  selectedUser.value = u
}

const userColumns: Column<AppUser>[] = [
  { key: 'username', label: 'Usuario', value: (r) => r.username, minWidth: 120 },
  { key: 'fullName', label: 'Nombre', value: (r) => r.fullName, minWidth: 150 },
  { key: 'active', label: 'Estado', value: (r) => label(userActive, r.active), minWidth: 130, width: 140 },
  { key: 'lastLogin', label: 'Ultimo ingreso', value: (r) => r.lastLoginAt, text: (r) => fmtDateTime(r.lastLoginAt) || 'Nunca', minWidth: 140, width: 145 },
]

// ---- presentacion
const tabs = computed(() => [
  { key: 'datos', label: 'Datos', icon: Store },
  { key: 'banco', label: 'Cuenta bancaria', icon: Landmark, dot: m.value?.settlementMode === 'COLLECTED' && !m.value.bankAccount },
  { key: 'credenciales', label: 'Credenciales del banco', icon: QrCode, dot: m.value?.settlementMode === 'DIRECT' && !m.value.bankCredentials.configured },
  { key: 'integracion', label: 'Integracion', icon: Plug },
  { key: 'accesos', label: 'Accesos', icon: Users, dot: !!m.value && !m.value.apiKey.configured && !users.value.length },
])

const subtitle = computed(() => {
  if (!m.value) return 'Cargando...'
  return `${label(merchantStatus, m.value.status)} - ${label(settlementMode, m.value.settlementMode)} - comision ${fmtNumber(m.value.commissionPercent)} %`
})
</script>

<template>
  <NxWindow :open="open" :title="m?.tradeName ?? 'Comercio'" :subtitle="subtitle" :icon="Store" :width="820"
    :server-error="serverError || loadError" :before-close="beforeClose" @close="emit('close')">
    <template v-if="m && !inactive" #actions>
      <template v-if="editing">
        <NxButton size="chico" :icon="X" @click="cancelEdit">Cancelar</NxButton>
        <NxButton tone="verde" size="chico" :icon="Save" :loading="saving" loading-text="Guardando..." @click="save">Guardar cambios</NxButton>
      </template>
      <template v-else>
        <NxButton v-if="tab !== 'accesos' && tab !== 'integracion'" tone="azul" size="chico" :icon="Pencil" @click="startEdit">Editar</NxButton>
        <NxButton tone="oscuro" size="chico" :icon="QrCode" @click="viewPayments">Ver cobros</NxButton>
        <NxButton v-if="m.status === 'ACTIVE'" tone="naranja" size="chico" :icon="Ban" @click="changeStatus('suspend')">Suspender</NxButton>
        <NxButton v-else tone="verde" size="chico" :icon="CircleCheck" @click="changeStatus('activate')">Reactivar</NxButton>
        <NxButton tone="rojo" size="chico" :icon="Trash2" @click="changeStatus('deactivate')">Dar de baja</NxButton>
      </template>
    </template>

    <template v-if="m">
      <NxAlert v-if="inactive" tone="aviso">Este comercio esta dado de baja. Sus datos se muestran solo como consulta.</NxAlert>
      <NxAlert v-else-if="m.status === 'SUSPENDED'" tone="aviso">Comercio suspendido: no puede generar cobros nuevos.</NxAlert>

      <NxTabs :tabs="tabs" :model-value="tab" @update:model-value="changeTab" />

      <!-- DATOS -->
      <section v-show="tab === 'datos'" class="pestana">
        <NxFicha :editing="editing === 'datos'">
          <template v-if="editing === 'datos'">
            <NxFichaField v-model="profile.tradeName" label="Nombre comercial" :filter="filters.businessName" :maxlength="100" :error="errors.tradeName" />
            <NxFichaField v-model="profile.legalName" label="Razon social" :filter="filters.businessName" :maxlength="150" :error="errors.legalName" />
            <NxFichaField v-model="profile.taxId" label="NIT" :filter="filters.digits" inputmode="numeric" :maxlength="15" :error="errors.taxId" />
            <NxFichaField v-model="profile.contactName" label="Contacto" :filter="filters.personName" :maxlength="100" :error="errors.contactName" />
            <NxFichaField v-model="profile.email" label="Correo" :filter="filters.email" inputmode="email" :maxlength="120" :error="errors.email" />
            <NxFichaField v-model="profile.phone" label="Telefono" :filter="filters.digits" inputmode="tel" :maxlength="15" :error="errors.phone" />
            <NxFichaField v-model="profile.commissionPercent" label="Comision Nexacreon" :filter="filters.decimal" inputmode="decimal" :maxlength="5" suffix="%" :error="errors.commissionPercent" />
            <NxFichaField v-model="profile.settlementMode" label="A donde va el dinero" type="select" :options="settlementMode" :error="errors.settlementMode" />
            <NxFichaField v-model="profile.qrLifetimeMinutes" label="Duracion del QR" type="select" :options="qrLifetimes" :error="errors.qrLifetimeMinutes" />
          </template>
          <template v-else>
            <NxFichaField label="Nombre comercial" :model-value="m.tradeName" />
            <NxFichaField label="Razon social" :model-value="m.legalName" />
            <NxFichaField label="NIT" :model-value="m.taxId" />
            <NxFichaField label="Contacto" :model-value="m.contactName" />
            <NxFichaField label="Correo" :model-value="m.email" />
            <NxFichaField label="Telefono" :model-value="m.phone" />
            <NxFichaField label="Comision Nexacreon" :display="`${fmtNumber(m.commissionPercent)} %`" />
            <NxFichaField label="A donde va el dinero" :model-value="m.settlementMode" :options="settlementMode" badge />
            <NxFichaField label="Duracion del QR" :display="qrLifetimeLabel(m.qrLifetimeMinutes)" />
          </template>
          <NxFichaField label="Estado" :model-value="m.status" :options="merchantStatus" badge readonly />
          <NxFichaField label="Registrado" :display="fmtDateTime(m.createdAt)" readonly />
          <NxFichaField label="Ultimo cambio" :display="fmtDateTime(m.updatedAt)" readonly />
        </NxFicha>
        <NxAlert tone="info" class="nota">{{ modeHelp[editing === 'datos' ? profile.settlementMode : m.settlementMode] }}</NxAlert>
      </section>

      <!-- CUENTA BANCARIA -->
      <section v-show="tab === 'banco'" class="pestana">
        <NxAlert v-if="!m.bankAccount && editing !== 'banco'" :tone="m.settlementMode === 'COLLECTED' ? 'aviso' : 'info'" class="nota-arriba">
          {{ m.settlementMode === 'COLLECTED'
            ? 'Sin cuenta bancaria no se le puede liquidar lo cobrado. Toque Editar para cargarla.'
            : 'Opcional: los cobros van directo a su cuenta del banco. Se usa como referencia para los cobros de comision.' }}
        </NxAlert>
        <NxFicha v-if="m.bankAccount || editing === 'banco'" :editing="editing === 'banco'">
          <template v-if="editing === 'banco'">
            <NxFichaField v-model="bank.bankName" label="Banco" type="select" :options="banks" :error="errors.bankName" />
            <NxFichaField v-model="bank.accountType" label="Tipo de cuenta" type="select" :options="bankAccountType" :error="errors.accountType" />
            <NxFichaField v-model="bank.accountNumber" label="Numero de cuenta" :filter="filters.digits" inputmode="numeric" :maxlength="20" :error="errors.accountNumber" />
            <NxFichaField v-model="bank.currency" label="Moneda" type="select" :options="currencies" :error="errors.currency" />
            <NxFichaField v-model="bank.holderName" label="Titular" :filter="filters.businessName" :maxlength="120" :error="errors.holderName" />
            <NxFichaField v-model="bank.holderDocument" label="CI o NIT del titular" :filter="filters.document" :maxlength="20" :error="errors.holderDocument" />
          </template>
          <template v-else-if="m.bankAccount">
            <NxFichaField label="Banco" :model-value="m.bankAccount.bankName" />
            <NxFichaField label="Tipo de cuenta" :model-value="m.bankAccount.accountType" :options="bankAccountType" />
            <NxFichaField label="Numero de cuenta" :model-value="m.bankAccount.accountNumber" />
            <NxFichaField label="Moneda" :model-value="m.bankAccount.currency" :options="currencies" />
            <NxFichaField label="Titular" :model-value="m.bankAccount.holderName" />
            <NxFichaField label="CI o NIT del titular" :model-value="m.bankAccount.holderDocument" />
          </template>
        </NxFicha>
      </section>

      <!-- CREDENCIALES DEL BANCO -->
      <section v-show="tab === 'credenciales'" class="pestana">
        <NxAlert :tone="m.settlementMode === 'DIRECT' && !m.bankCredentials.configured ? 'aviso' : 'info'" class="nota-arriba">
          {{ m.settlementMode === 'DIRECT'
            ? (m.bankCredentials.configured
              ? 'Los QR de este comercio se generan con estas credenciales y el banco le deposita directo.'
              : 'Este comercio cobra en su propia cuenta: sin estas credenciales no puede generar QR.')
            : 'Este comercio recauda por Nexacreon: estas credenciales se guardan pero no se usan mientras no cambie a cuenta directa.' }}
        </NxAlert>
        <NxFicha :editing="editing === 'credenciales'">
          <template v-if="editing === 'credenciales'">
            <NxFichaField v-model="credentials.accountId" label="accountId del banco" :filter="filters.noSpaces" :maxlength="100" :error="errors.accountId" />
            <NxFichaField v-model="credentials.authorizationId" label="Clave de autorizacion" type="password" :maxlength="200" :error="errors.authorizationId"
              :placeholder="m.bankCredentials.configured ? 'Dejar vacio para no cambiarla' : ''" :help="m.bankCredentials.configured ? 'Se guarda cifrada. Vacio = se conserva la actual.' : 'Se guarda cifrada.'" />
            <NxFichaField v-model="credentials.destinationAccountId" label="Cuenta destino" type="select" :options="destinationOptions" :error="errors.destinationAccountId" />
          </template>
          <template v-else>
            <NxFichaField label="Estado" :display="m.bankCredentials.configured ? 'CONFIGURADA' : 'SIN CONFIGURAR'" />
            <NxFichaField label="accountId del banco" :model-value="m.bankCredentials.accountId" />
            <NxFichaField label="Cuenta destino" :model-value="m.bankCredentials.destinationAccountId" :options="destinationOptions" />
            <NxFichaField label="Clave de autorizacion" :display="m.bankCredentials.configured ? '•••••••• (cifrada)' : ''" />
          </template>
        </NxFicha>
      </section>

      <!-- INTEGRACION -->
      <section v-if="tab === 'integracion'" class="pestana">
        <MerchantIntegration :merchant="m" :base-path="`/api/admin/merchants/${m.id}`" :readonly="inactive"
          @updated="(x) => { merchant = x; emit('changed') }" />
      </section>

      <!-- ACCESOS -->
      <section v-show="tab === 'accesos'" class="pestana">
        <div class="bloque">
          <header class="bloque-cabecera">
            <h3><KeyRound :size="16" aria-hidden="true" /> API key</h3>
            <NxButton v-if="!inactive" tone="naranja" size="chico" :icon="ShieldCheck" @click="regenerateKey">
              {{ m.apiKey.configured ? 'Generar nueva' : 'Generar API key' }}
            </NxButton>
          </header>
          <p class="explica">La usa el sistema del comercio (tienda en linea, caja) para crear cobros por la API con el encabezado X-Api-Key.</p>
          <NxFicha>
            <NxFichaField label="Estado" :display="m.apiKey.configured ? 'ACTIVA' : 'SIN GENERAR'" />
            <NxFichaField label="Empieza con" :display="m.apiKey.prefix ? `${m.apiKey.prefix}...` : ''" />
            <NxFichaField label="Generada" :display="fmtDateTime(m.apiKey.createdAt)" />
          </NxFicha>
        </div>

        <div class="bloque">
          <header class="bloque-cabecera">
            <h3><UserRound :size="16" aria-hidden="true" /> Usuarios del panel</h3>
            <NxButton v-if="!inactive" tone="primario" size="chico" :icon="Plus" @click="creatingUser = true">Agregar usuario</NxButton>
          </header>
          <p class="explica">Personas del comercio que entran a este panel para ver sus cobros y liquidaciones.</p>
          <NxTable :columns="userColumns" :rows="users" :row-key="(r) => r.id" empty="Este comercio todavia no tiene usuarios" @row-click="(r) => (selectedUser = r)">
            <template #cell-active="{ row }">
              <NxBadge :tone="find(userActive, row.active)?.tone" :text="label(userActive, row.active)" />
            </template>
          </NxTable>
        </div>
      </section>
    </template>

    <ApiKeyRevealWindow :open="!!newKey" :api-key="newKey" :merchant-name="m?.tradeName" @close="newKey = null" />
    <UserCreateWindow v-if="m" :open="creatingUser" :merchant-id="m.id" :merchant-name="m.tradeName" @close="creatingUser = false" @created="onUserCreated" />
    <UserDetailWindow :open="!!selectedUser" :user="selectedUser" @close="selectedUser = null" @changed="onUserChanged" />
  </NxWindow>
</template>

<style scoped>
.pestana {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.nota {
  margin-top: 4px;
}

.bloque {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.bloque + .bloque {
  margin-top: 14px;
  padding-top: 16px;
  border-top: 1px solid var(--linea-suave);
}

.bloque-cabecera {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.bloque-cabecera h3 {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font: 700 14.5px/1.3 var(--fuente);
  color: var(--tinta);
}

.explica {
  color: var(--tenue);
  font-size: 13px;
}
</style>
