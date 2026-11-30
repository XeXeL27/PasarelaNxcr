<script setup lang="ts">
// Ficha de un usuario de comercio: habilitar / deshabilitar y restablecer la contrasena.
import { reactive, ref, watch } from 'vue'
import { KeyRound, Save, UserCheck, UserRound, UserX } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxField from '@/components/ui/NxField.vue'
import NxFicha from '@/components/ui/NxFicha.vue'
import NxFichaField from '@/components/ui/NxFichaField.vue'
import { api } from '@/lib/api'
import { v, validate } from '@/lib/rules'
import { roles, userActive } from '@/lib/labels'
import { fmtDateTime } from '@/lib/format'
import type { AppUser } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'
import { withLoading } from '@/composables/useLoading'

const props = defineProps<{ open: boolean; user: AppUser | null }>()
const emit = defineEmits<{ close: []; changed: [user: AppUser] }>()
const { errors, serverError, reset, fromApi } = useFormErrors()
const resetting = ref(false)
const saving = ref(false)
const form = reactive({ password: '' })

watch(
  () => props.open,
  (o) => {
    if (o) {
      resetting.value = false
      form.password = ''
      reset()
    }
  },
)

async function toggle() {
  if (!props.user) return
  const enable = !props.user.active
  const ok = await dialog.confirm({
    title: enable ? 'Habilitar usuario' : 'Deshabilitar usuario',
    message: enable ? `${props.user.username} podra volver a ingresar.` : `${props.user.username} ya no podra ingresar al panel.`,
    confirmText: enable ? 'Habilitar' : 'Deshabilitar',
    tone: enable ? 'verde' : 'naranja',
  })
  if (!ok) return
  try {
    const u = await withLoading(() => api.post<AppUser>(`/api/admin/users/${props.user!.id}/${enable ? 'enable' : 'disable'}`))
    emit('changed', u)
    dialog.success(enable ? 'Usuario habilitado' : 'Usuario deshabilitado')
  } catch (e) {
    dialog.error('No se pudo cambiar el usuario', (e as Error).message)
  }
}

async function savePassword() {
  reset()
  errors.value = validate(form, { password: [v.required('Ingrese la contrasena'), v.minLength(8), v.max(72)] })
  if (Object.keys(errors.value).length) return
  const ok = await dialog.confirm({ title: 'Restablecer contrasena', message: 'La contrasena anterior dejara de funcionar.', confirmText: 'Restablecer', tone: 'azul' })
  if (!ok) return
  saving.value = true
  try {
    const u = await api.post<AppUser>(`/api/admin/users/${props.user!.id}/password`, { password: form.password })
    emit('changed', u)
    resetting.value = false
    dialog.success('Contrasena restablecida', 'Comuniquela al usuario por un medio seguro.')
  } catch (e) {
    fromApi(e)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <NxWindow :open="open" :title="user?.fullName ?? 'Usuario'" :subtitle="user?.username" :icon="UserRound" :width="520" :server-error="serverError" @close="emit('close')">
    <template v-if="user" #actions>
      <NxButton :tone="user.active ? 'naranja' : 'verde'" size="chico" :icon="user.active ? UserX : UserCheck" @click="toggle">
        {{ user.active ? 'Deshabilitar' : 'Habilitar' }}
      </NxButton>
      <NxButton tone="azul" size="chico" :icon="KeyRound" @click="resetting = !resetting">Restablecer contrasena</NxButton>
    </template>
    <template v-if="user">
      <NxFicha>
        <NxFichaField label="Usuario" :model-value="user.username" />
        <NxFichaField label="Rol" :model-value="user.role" :options="roles" badge />
        <NxFichaField label="Estado" :model-value="String(user.active)" :options="userActive" badge />
        <NxFichaField label="Creado" :display="fmtDateTime(user.createdAt)" />
        <NxFichaField label="Ultimo ingreso" :display="fmtDateTime(user.lastLoginAt)" />
      </NxFicha>
      <Transition name="aparece">
        <div v-if="resetting" class="panel-hundido nueva-clave">
          <NxField v-model="form.password" label="Contrasena nueva" type="password" :maxlength="72" :error="errors.password" autocomplete="new-password" help="Minimo 8 caracteres." />
          <div class="botones">
            <NxButton size="chico" @click="resetting = false">Cancelar</NxButton>
            <NxButton tone="verde" size="chico" :icon="Save" :loading="saving" @click="savePassword">Guardar contrasena</NxButton>
          </div>
        </div>
      </Transition>
    </template>
  </NxWindow>
</template>

<style scoped>
.nueva-clave {
  margin-top: 18px;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.botones {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.aparece-enter-active,
.aparece-leave-active { transition: opacity 0.2s, transform 0.22s var(--ease-out-cubic); }
.aparece-enter-from,
.aparece-leave-to { opacity: 0; transform: translateY(-6px); }
</style>
