// Errores de un formulario: los del servidor por campo van debajo de cada campo y el mensaje
// general va arriba del cuerpo de la ventana, en una alerta roja.
import { ref } from 'vue'
import { ApiError } from '@/lib/api'

export function useFormErrors() {
  const errors = ref<Record<string, string>>({})
  const serverError = ref<string | null>(null)

  function reset() {
    errors.value = {}
    serverError.value = null
  }

  /** Aplica un error de la API. Devuelve el mensaje general. */
  function fromApi(e: unknown, fallback = 'No se pudo completar la accion') {
    if (e instanceof ApiError) {
      errors.value = { ...e.fields }
      const fieldCount = Object.keys(e.fields).length
      serverError.value = fieldCount ? (fieldCount > 1 ? 'Revise los campos marcados' : e.message) : e.message
      return e.message
    }
    serverError.value = fallback
    return fallback
  }

  return { errors, serverError, reset, fromApi }
}
