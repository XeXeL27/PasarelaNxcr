// Carga global: el logo con un anillo que gira, sobre la pantalla oscurecida.
// Aparece a los 300 ms (las respuestas rapidas no parpadean) y bloquea los toques.
import { computed, ref } from 'vue'

const pending = ref(0)
const visible = ref(false)
let timer: ReturnType<typeof setTimeout> | null = null

export const loadingVisible = computed(() => visible.value)

function start() {
  pending.value++
  if (pending.value === 1) {
    timer = setTimeout(() => (visible.value = true), 300)
  }
}

function stop() {
  pending.value = Math.max(0, pending.value - 1)
  if (pending.value === 0) {
    if (timer) clearTimeout(timer)
    timer = null
    visible.value = false
  }
}

/** Ejecuta la tarea mostrando la carga global. */
export async function withLoading<T>(task: () => Promise<T>): Promise<T> {
  start()
  try {
    return await task()
  } finally {
    stop()
  }
}
