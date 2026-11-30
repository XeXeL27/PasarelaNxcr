// Formatos de fechas y dinero (hora de La Paz).

const TZ = 'America/La_Paz'

const money = new Intl.NumberFormat('es-BO', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const dateTime = new Intl.DateTimeFormat('es-BO', {
  timeZone: TZ,
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
})
const dateOnly = new Intl.DateTimeFormat('es-BO', { timeZone: TZ, day: '2-digit', month: '2-digit', year: 'numeric' })

export function fmtMoney(v: number | null | undefined, currency?: string) {
  if (v === null || v === undefined) return ''
  const s = money.format(Number(v))
  if (!currency) return s
  return currency === 'USD' ? `$us ${s}` : `Bs ${s}`
}

export function fmtNumber(v: number | null | undefined) {
  return v === null || v === undefined ? '' : money.format(Number(v))
}

export function fmtDateTime(iso: string | null | undefined) {
  return iso ? dateTime.format(new Date(iso)).replace(',', '') : ''
}

/** Fechas "2026-11-30" (sin hora) se muestran tal cual, sin pasar por zona horaria. */
export function fmtDate(iso: string | null | undefined) {
  if (!iso) return ''
  if (/^\d{4}-\d{2}-\d{2}$/.test(iso)) {
    const [y, m, d] = iso.split('-')
    return `${d}/${m}/${y}`
  }
  return dateOnly.format(new Date(iso))
}

/** Hoy en La Paz como "2026-11-30". */
export function todayIso() {
  const parts = new Intl.DateTimeFormat('en-CA', { timeZone: TZ, year: 'numeric', month: '2-digit', day: '2-digit' })
  return parts.format(new Date())
}

export function firstOfMonthIso() {
  return todayIso().slice(0, 8) + '01'
}

export function addDaysIso(iso: string, days: number) {
  const d = new Date(iso + 'T12:00:00Z')
  d.setUTCDate(d.getUTCDate() + days)
  return d.toISOString().slice(0, 10)
}
