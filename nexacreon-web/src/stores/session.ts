import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { api, ApiError } from '@/lib/api'
import type { SessionResponse, SessionUser } from '@/lib/types'

const KEY = 'nexacreon.sesion'
const ACTIVITY_KEY = 'nexacreon.actividad'

/** La sesion se cierra tras 2 horas sin actividad; se avisa 2 minutos antes. */
export const IDLE_LIMIT_MS = 2 * 60 * 60 * 1000
export const IDLE_WARNING_MS = 2 * 60 * 1000

const EXPIRED = 'Su sesion vencio. Vuelva a ingresar.'
const IDLE = 'Su sesion se cerro despues de 2 horas sin actividad.'

function parseSession(raw: string | null): SessionResponse | null {
  if (!raw) return null
  try {
    return JSON.parse(raw) as SessionResponse
  } catch {
    return null
  }
}

function read(key: string): string | null {
  try {
    return localStorage.getItem(key)
  } catch {
    return null
  }
}

function write(key: string, value: string | null) {
  try {
    if (value === null) localStorage.removeItem(key)
    else localStorage.setItem(key, value)
  } catch {
    /* navegador sin almacenamiento: la sesion dura mientras la pestana este abierta */
  }
}

/** Motivo por el que una sesion guardada ya no sirve, o null si sigue vigente. */
function deadReason(s: SessionResponse, lastActivity: number): string | null {
  if (new Date(s.expiresAt).getTime() <= Date.now()) return EXPIRED
  if (Date.now() - lastActivity >= IDLE_LIMIT_MS) return IDLE
  return null
}

/**
 * Sesion guardada al abrir la pestana. Si el token vencio o paso el limite de inactividad (aunque la
 * pestana haya estado cerrada), se descarta: abrir una URL del panel no alcanza para entrar.
 */
function restore(): { session: SessionResponse | null; lastActivity: number; reason: string | null } {
  const s = parseSession(read(KEY))
  const stored = Number(read(ACTIVITY_KEY))
  const lastActivity = Number.isFinite(stored) && stored > 0 ? stored : 0
  if (!s) return { session: null, lastActivity: Date.now(), reason: null }
  const reason = deadReason(s, lastActivity)
  if (reason) {
    write(KEY, null)
    write(ACTIVITY_KEY, null)
    return { session: null, lastActivity: Date.now(), reason }
  }
  return { session: s, lastActivity, reason: null }
}

export const useSession = defineStore('session', () => {
  const initial = restore()
  const current = ref<SessionResponse | null>(initial.session)
  const lastActivity = ref(initial.lastActivity)
  const closedReason = ref<string | null>(initial.reason)
  /** El servidor ya confirmo esta sesion (en esta pestana). Hasta entonces no se muestra el panel. */
  const verified = ref(false)

  const token = computed(() => current.value?.token ?? null)
  const user = computed<SessionUser | null>(() => current.value?.user ?? null)
  const isAdmin = computed(() => user.value?.role === 'ADMIN')
  const loggedIn = computed(() => !!current.value)

  function start(s: SessionResponse) {
    current.value = s
    closedReason.value = null
    verified.value = true
    touch(true)
    write(KEY, JSON.stringify(s))
  }

  async function login(username: string, password: string) {
    start(await api.post<SessionResponse>('/api/auth/login', { username, password }))
  }

  /** "Seguir conectado": token nuevo con la vigencia completa. */
  async function refresh() {
    start(await api.post<SessionResponse>('/api/auth/refresh'))
  }

  /**
   * Cambia la contrasena propia. El servidor cierra todas las sesiones del usuario y devuelve una
   * nueva para esta pestana.
   */
  async function changePassword(currentPassword: string, newPassword: string) {
    start(await api.post<SessionResponse>('/api/auth/password', { currentPassword, newPassword }))
  }

  function logout(reason: string | null = null) {
    current.value = null
    closedReason.value = reason
    verified.value = false
    write(KEY, null)
    write(ACTIVITY_KEY, null)
  }

  /** Registra actividad; se comparte con las otras pestanas para medir la inactividad en conjunto. */
  function touch(force = false) {
    const now = Date.now()
    lastActivity.value = now
    if (force || current.value) write(ACTIVITY_KEY, String(now))
  }

  /** Cierra la sesion si el token vencio o paso el limite de inactividad. Devuelve si sigue abierta. */
  function checkAlive() {
    if (!current.value) return false
    const reason = deadReason(current.value, lastActivity.value)
    if (reason) logout(reason)
    return !reason
  }

  /**
   * Confirma la sesion con el servidor (token valido, usuario habilitado, sin revocar) y toma de ahi
   * los datos del usuario, no de lo guardado en el navegador. Si el servidor la rechaza, se cierra.
   * Si el servidor no responde se deja pasar: cada pantalla mostrara su error y se reintenta luego.
   */
  async function verify() {
    if (!current.value) return
    try {
      const me = await api.get<SessionUser>('/api/auth/me')
      if (!current.value) return
      current.value = { ...current.value, user: me }
      write(KEY, JSON.stringify(current.value))
      verified.value = true
    } catch (e) {
      if (e instanceof ApiError && (e.status === 401 || e.status === 403)) {
        if (current.value) logout('Su sesion ya no es valida. Vuelva a ingresar.')
      }
    }
  }

  /** Milisegundos hasta que vence el token. */
  function tokenRemaining() {
    return current.value ? new Date(current.value.expiresAt).getTime() - Date.now() : 0
  }

  // Otras pestanas: cerrar sesion en una la cierra en todas; la actividad en una cuenta para todas.
  if (typeof window !== 'undefined') {
    window.addEventListener('storage', (e) => {
      if (e.key === ACTIVITY_KEY) {
        const t = Number(e.newValue)
        if (Number.isFinite(t) && t > lastActivity.value) lastActivity.value = t
        return
      }
      if (e.key !== KEY && e.key !== null) return
      const s = parseSession(read(KEY))
      if (!s) {
        if (current.value) {
          current.value = null
          verified.value = false
          closedReason.value = 'La sesion se cerro en otra pestana.'
        }
        return
      }
      if (s.token === current.value?.token) return
      // Ingreso o renovacion en otra pestana: se adopta, pero hay que volver a confirmarla.
      const previous = current.value?.user.username
      current.value = s
      if (s.user.username !== previous) verified.value = false
      closedReason.value = null
    })
  }

  return {
    current, token, user, isAdmin, loggedIn, verified, lastActivity, closedReason,
    login, refresh, changePassword, logout, touch, checkAlive, verify, tokenRemaining,
  }
})
