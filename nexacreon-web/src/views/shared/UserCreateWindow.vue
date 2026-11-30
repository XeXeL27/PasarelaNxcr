<script setup lang="ts">
// Alta de un usuario del panel para un comercio.
import { reactive, ref, watch } from 'vue'
import { Save, UserPlus } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxField from '@/components/ui/NxField.vue'
import NxButton from '@/components/ui/NxButton.vue'
import { api } from '@/lib/api'
import { filters, v, validate } from '@/lib/rules'
import type { AppUser } from '@/lib/types'
import { useFormErrors } from '@/composables/useForm'
import { dialog } from '@/composables/useDialog'

const props = defineProps<{ open: boolean; merchantId: string; merchantName: string }>()
const emit = defineEmits<{ close: []; created: [user: AppUser] }>()
const { errors, serverError, reset, fromApi } = useFormErrors()
const form = reactive({ username: '', fullName: '', password: '' })
const saving = ref(false)

watch(
  () => props.open,
  (o) => {
    if (o) {
      Object.assign(form, { username: '', fullName: '', password: '' })
      reset()
    }
  },
)

async function submit() {
  reset()
  errors.value = validate(form, {
    username: [v.required('Ingrese el usuario'), v.username],
    fullName: [v.required('Ingrese el nombre'), v.personName, v.max(100)],
    password: [v.required('Ingrese la contrasena'), v.minLength(8), v.max(72)],
  })
  if (Object.keys(errors.value).length) return
  saving.value = true
  try {
    const u = await api.post<AppUser>(`/api/admin/merchants/${props.merchantId}/users`, { ...form, fullName: form.fullName.trim() })
    emit('created', u)
    emit('close')
    dialog.success('Usuario creado', `${u.username} ya puede ingresar al panel de ${props.merchantName}.`)
  } catch (e) {
    fromApi(e)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <NxWindow :open="open" title="Agregar usuario" :subtitle="merchantName" :icon="UserPlus" :width="480" :server-error="serverError" @close="emit('close')">
    <form class="formulario" novalidate @submit.prevent="submit">
      <NxField v-model="form.username" label="Usuario" :filter="filters.username" :maxlength="50" :error="errors.username"
        help="Letras sin tilde, numeros, punto, guion y guion bajo." />
      <NxField v-model="form.fullName" label="Nombre completo" :filter="filters.personName" :maxlength="100" :error="errors.fullName" />
      <NxField v-model="form.password" label="Contrasena inicial" type="password" :maxlength="72" :error="errors.password"
        autocomplete="new-password" help="Minimo 8 caracteres. El usuario la puede cambiar en Mi comercio." />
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
</style>
