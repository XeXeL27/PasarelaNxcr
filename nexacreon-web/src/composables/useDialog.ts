// Modales de confirmacion y resultado (verde, naranja, rojo). Devuelven una promesa:
//   if (await dialog.confirm({...})) { ... }
import { reactive } from 'vue'

export type DialogKind = 'success' | 'confirm' | 'error'
export type ConfirmTone = 'azul' | 'verde' | 'rojo' | 'naranja' | 'celeste' | 'primario'

interface DialogState {
  open: boolean
  kind: DialogKind
  title: string
  message: string
  confirmText: string
  cancelText: string
  tone: ConfirmTone
  resolve: ((ok: boolean) => void) | null
}

export const dialogState = reactive<DialogState>({
  open: false,
  kind: 'success',
  title: '',
  message: '',
  confirmText: 'Aceptar',
  cancelText: 'Cancelar',
  tone: 'verde',
  resolve: null,
})

function show(kind: DialogKind, opts: Partial<DialogState> & { title: string }): Promise<boolean> {
  // Si habia uno abierto se resuelve como cancelado.
  dialogState.resolve?.(false)
  return new Promise((resolve) => {
    Object.assign(dialogState, {
      open: true,
      kind,
      message: '',
      confirmText: kind === 'confirm' ? 'Confirmar' : 'Aceptar',
      cancelText: 'Cancelar',
      tone: kind === 'error' ? 'rojo' : 'verde',
      ...opts,
      resolve,
    })
  })
}

export function closeDialog(ok: boolean) {
  const r = dialogState.resolve
  dialogState.open = false
  dialogState.resolve = null
  r?.(ok)
}

export const dialog = {
  /** Verde con check: la accion se hizo. */
  success: (title: string, message = '') => show('success', { title, message }),
  /** Rojo con X: se elimino un registro o la accion fallo. */
  error: (title: string, message = '') => show('error', { title, message }),
  /** Naranja con signo de pregunta: confirmar antes de editar, eliminar, suspender... */
  confirm: (opts: { title: string; message?: string; confirmText?: string; tone?: ConfirmTone }) =>
    show('confirm', opts),
}
