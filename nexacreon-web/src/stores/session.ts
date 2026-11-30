import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { api } from '@/lib/api'
import type { SessionResponse, SessionUser } from '@/lib/types'

const KEY = 'nexacreon.sesion'

/** La sesion se cierra tras 2 horas sin actividad; se avisa 2 minutos antes. */
export const IDLE_LIMIT_MS = 2 * 60 * 60 * 1000
export const IDLE_WARNING_MS = 2 * 60 * 1000

function load(): SessionResponse | null {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return null
    const s = JSON.parse(raw) as SessionResponse
    return new Date(s.expiresAt).getTime() > Date.now() ? s : null
  } catch {
    return null
  }
}

function save(s: SessionResponse | null) {
  try {
    if (s) localStorage.setItem(KEY, JSON.stringify(s))
    else localStorage.removeItem(KEY)
  } catch {
    /* navegador sin almacenamiento: la sesion dura mientras la pestana este abierta */
  }
}

export const useSession = defineStore('session', () => {
  const current = ref<SessionResponse | null>(load())
  const lastActivity = ref(Date.now())
  const closedReason = ref<string | null>(null)

  const token = computed(() => current.value?.token ?? null)
  const user = computed<SessionUser | null>(() => current.value?.user ?? null)
  const isAdmin = computed(() => user.value?.role === 'ADMIN')
  const loggedIn = computed(() => !!current.value)

  async function login(username: string, password: string) {
    const s = await api.post<SessionResponse>('/api/auth/login', { username, password })
    current.value = s
    closedReason.value = null
    lastActivity.value = Date.now()
    save(s)
  }

  /** "Seguir conectado": token nuevo con la vigencia completa. */
  async function refresh() {
    const s = await api.post<SessionResponse>('/api/auth/refresh')
    current.value = s
    lastActivity.value = Date.now()
    save(s)
  }

  /**
   * Cambia la contrasena propia. El servidor cierra todas las sesiones del usuario y devuelve una
   * nueva para esta pestana.
   */
  async function changePassword(currentPassword: string, newPassword: string) {
    const s = await api.post<SessionResponse>('/api/auth/password', { currentPassword, newPassword })
    current.value = s
    lastActivity.value = Date.now()
    save(s)
  }

  function logout(reason: string | null = null) {
    current.value = null
    closedReason.value = reason
    save(null)
  }

  function touch() {
    lastActivity.value = Date.now()
  }

  /** Milisegundos hasta que vence el token. */
  function tokenRemaining() {
    return current.value ? new Date(current.value.expiresAt).getTime() - Date.now() : 0
  }

  return { current, token, user, isAdmin, loggedIn, lastActivity, closedReason, login, refresh, changePassword, logout, touch, tokenRemaining }
})
