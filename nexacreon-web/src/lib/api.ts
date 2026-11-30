// Cliente HTTP del panel. Agrega el token, traduce los errores de la API a ApiError
// (con los errores por campo) y avisa a la sesion cuando el token ya no sirve.

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fields: Record<string, string>

  constructor(status: number, code: string, message: string, fields?: Record<string, string>) {
    super(message)
    this.status = status
    this.code = code
    this.fields = fields ?? {}
  }
}

type Hooks = {
  token: () => string | null
  onUnauthorized: () => void
}

let hooks: Hooks = { token: () => null, onUnauthorized: () => {} }

export function configureApi(h: Hooks) {
  hooks = h
}

async function request<T>(method: string, url: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  const token = hooks.token()
  // La sesion va a la API y a los controles del simulador (que corre dentro de la pasarela).
  if (token && (url.startsWith('/api/') || url.startsWith('/sim/'))) headers.Authorization = `Bearer ${token}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'

  let res: Response
  try {
    res = await fetch(url, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  } catch {
    throw new ApiError(0, 'NETWORK', 'No se pudo conectar con el servidor. Revise que la pasarela este encendida.')
  }

  const text = await res.text()
  let data: any = null
  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      data = null
    }
  }

  if (!res.ok) {
    if (res.status === 401 && url !== '/api/auth/login') hooks.onUnauthorized()
    const message =
      data?.message || data?.error || (res.status >= 500 ? 'Ocurrio un error en el servidor' : `Error ${res.status}`)
    throw new ApiError(res.status, data?.error ?? 'HTTP_' + res.status, message, data?.fields)
  }
  return data as T
}

export const api = {
  get: <T>(url: string) => request<T>('GET', url),
  post: <T>(url: string, body?: unknown) => request<T>('POST', url, body ?? {}),
  put: <T>(url: string, body: unknown) => request<T>('PUT', url, body),
}

/** Arma ?a=1&b=2 omitiendo vacios. */
export function query(params: Record<string, string | number | null | undefined>) {
  const q = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) {
    if (v !== null && v !== undefined && v !== '') q.set(k, String(v))
  }
  const s = q.toString()
  return s ? `?${s}` : ''
}
