// Etiquetas en espanol y tono de insignia para cada valor de la API.

export type Tone = 'verde' | 'ambar' | 'roja' | 'azul' | 'morada' | 'dorada' | 'gris'

export interface Option {
  value: string
  label: string
  tone?: Tone
}

export const paymentStatus: Option[] = [
  { value: 'PENDING', label: 'PENDIENTE', tone: 'ambar' },
  { value: 'PAID', label: 'PAGADO', tone: 'verde' },
  { value: 'EXPIRED', label: 'VENCIDO', tone: 'gris' },
  { value: 'CANCELLED', label: 'ANULADO', tone: 'roja' },
  { value: 'FAILED', label: 'FALLIDO', tone: 'roja' },
]

export const merchantStatus: Option[] = [
  { value: 'ACTIVE', label: 'ACTIVO', tone: 'verde' },
  { value: 'SUSPENDED', label: 'SUSPENDIDO', tone: 'roja' },
  { value: 'INACTIVE', label: 'DADO DE BAJA', tone: 'gris' },
]

export const settlementMode: Option[] = [
  { value: 'COLLECTED', label: 'RECAUDA NEXACREON', tone: 'dorada' },
  { value: 'DIRECT', label: 'CUENTA DIRECTA', tone: 'azul' },
]

export const fundsDestination: Option[] = [
  { value: 'NEXACREON', label: 'CUENTA NEXACREON', tone: 'dorada' },
  { value: 'MERCHANT', label: 'CUENTA DEL COMERCIO', tone: 'azul' },
]

export const settlementType: Option[] = [
  { value: 'PAYOUT', label: 'PAGO AL COMERCIO', tone: 'azul' },
  { value: 'COMMISSION_CHARGE', label: 'COBRO DE COMISION', tone: 'morada' },
]

export const settlementStatus: Option[] = [
  { value: 'PENDING', label: 'PENDIENTE', tone: 'ambar' },
  { value: 'COMPLETED', label: 'TRANSFERIDA', tone: 'verde' },
  { value: 'CANCELLED', label: 'ANULADA', tone: 'gris' },
]

export const bankAccountType: Option[] = [
  { value: 'CAJA_AHORRO', label: 'CAJA DE AHORRO' },
  { value: 'CUENTA_CORRIENTE', label: 'CUENTA CORRIENTE' },
]

export const currencies: Option[] = [
  { value: 'BOB', label: 'BOLIVIANOS (BOB)' },
  { value: 'USD', label: 'DOLARES (USD)' },
]

export const roles: Option[] = [
  { value: 'ADMIN', label: 'ADMINISTRADOR', tone: 'morada' },
  { value: 'MERCHANT', label: 'COMERCIO', tone: 'azul' },
]

export const userActive: Option[] = [
  { value: 'true', label: 'HABILITADO', tone: 'verde' },
  { value: 'false', label: 'DESHABILITADO', tone: 'roja' },
]

/** Cuanto dura un QR antes de anularse solo (minutos). Maximo un dia. */
export const qrLifetimes: Option[] = [
  { value: '5', label: '5 MINUTOS' },
  { value: '10', label: '10 MINUTOS' },
  { value: '15', label: '15 MINUTOS' },
  { value: '30', label: '30 MINUTOS' },
  { value: '60', label: '1 HORA' },
  { value: '120', label: '2 HORAS' },
  { value: '360', label: '6 HORAS' },
  { value: '720', label: '12 HORAS' },
  { value: '1440', label: '1 DIA (MAXIMO)' },
]

export function qrLifetimeLabel(minutes: number | null | undefined) {
  if (minutes === null || minutes === undefined) return ''
  const o = find(qrLifetimes, minutes)
  if (o) return o.label.replace(' (MAXIMO)', '')
  return minutes % 60 === 0 ? `${minutes / 60} HORAS` : `${minutes} MINUTOS`
}

export const webhookStatus: Option[] = [
  { value: 'PENDING', label: 'POR ENVIAR', tone: 'ambar' },
  { value: 'DELIVERED', label: 'ENTREGADO', tone: 'verde' },
  { value: 'FAILED', label: 'FALLIDO', tone: 'roja' },
]

export const webhookEvents: Option[] = [
  { value: 'payment.paid', label: 'COBRO PAGADO', tone: 'verde' },
  { value: 'payment.expired', label: 'COBRO VENCIDO', tone: 'gris' },
  { value: 'payment.cancelled', label: 'COBRO ANULADO', tone: 'roja' },
  { value: 'payment.failed', label: 'COBRO FALLIDO', tone: 'roja' },
  { value: 'test.ping', label: 'PRUEBA', tone: 'azul' },
]

/** Estados del simulador de cobros (statusId). */
export const simStatus: Option[] = [
  { value: '1', label: 'PENDIENTE', tone: 'ambar' },
  { value: '2', label: 'PAGADO', tone: 'verde' },
  { value: '3', label: 'VENCIDO', tone: 'gris' },
  { value: '4', label: 'ERROR / ANULADO', tone: 'roja' },
]

/** Ambiente del banco al que esta conectada la pasarela (valor de la API: bankEnvironment). */
export const bankEnvironments: Option[] = [
  { value: 'SIMULATOR', label: 'SIMULADOR DE COBROS', tone: 'ambar' },
  { value: 'TEST', label: 'BANCO DE PRUEBAS', tone: 'azul' },
  { value: 'PROD', label: 'BANCO EN PRODUCCION', tone: 'verde' },
]

/** Insignia corta del ambiente (barra superior). */
export const bankEnvironmentBadges: Option[] = [
  { value: 'SIMULATOR', label: 'SIMULADOR' },
  { value: 'TEST', label: 'BANCO DE PRUEBAS' },
  { value: 'PROD', label: 'BANCO' },
]

/** Bancos de Bolivia para la cuenta de liquidacion. */
export const banks: Option[] = [
  'BANCO NACIONAL DE BOLIVIA',
  'BANCO MERCANTIL SANTA CRUZ',
  'BANCO DE CREDITO DE BOLIVIA',
  'BANCO UNION',
  'BANCO BISA',
  'BANCO ECONOMICO',
  'BANCO GANADERO',
  'BANCO FIE',
  'BANCOSOL',
  'BANCO PYME DE LA COMUNIDAD',
  'BANCO FORTALEZA',
  'BANCO PRODEM',
].map((b) => ({ value: b, label: b }))

export function find(options: Option[], value: unknown): Option | undefined {
  return options.find((o) => o.value === String(value))
}

export function label(options: Option[], value: unknown) {
  return find(options, value)?.label ?? (value === null || value === undefined ? '' : String(value))
}
