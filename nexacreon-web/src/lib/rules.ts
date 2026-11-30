// Reglas de los campos: se filtra AL ESCRIBIR (lo que no corresponde no entra, tampoco al
// pegar) y se valida al guardar con las mismas reglas que el servidor (common/Patterns.java).

export type Filter = (value: string) => string

const collapse = (s: string) => s.replace(/\s{2,}/g, ' ').replace(/^\s+/, '')

export const filters = {
  /** Nombres de personas: letras con tildes y Ñ, en MAYUSCULAS. */
  personName: ((v) => collapse(v.toLocaleUpperCase('es-BO').replace(/[^A-ZÁÉÍÓÚÜÑ ]/g, ''))) as Filter,
  /** Razon social / nombre comercial / titular: letras, numeros y . , & - */
  businessName: ((v) => collapse(v.toLocaleUpperCase('es-BO').replace(/[^A-ZÁÉÍÓÚÜÑ0-9.,&\- ]/g, ''))) as Filter,
  digits: ((v) => v.replace(/\D/g, '')) as Filter,
  email: ((v) => v.replace(/\s/g, '').toLowerCase()) as Filter,
  username: ((v) => v.toLowerCase().replace(/[^a-z0-9._-]/g, '')) as Filter,
  document: ((v) => v.toUpperCase().replace(/[^0-9A-Z-]/g, '')) as Filter,
  noSpaces: ((v) => v.replace(/\s/g, '')) as Filter,
  /** Montos: digitos y un punto, maximo 2 decimales (acepta coma y la pasa a punto). */
  decimal: ((v) => {
    let s = v.replace(',', '.').replace(/[^0-9.]/g, '')
    const i = s.indexOf('.')
    if (i >= 0) s = s.slice(0, i + 1) + s.slice(i + 1).replace(/\./g, '').slice(0, 2)
    return s
  }) as Filter,
  /** Referencia de la orden: MAYUSCULAS, numeros y - _ . / # sin espacios. */
  reference: ((v) => v.toUpperCase().replace(/[^A-Z0-9\-_./#]/g, '')) as Filter,
  /** Texto libre: sin espacios dobles. */
  text: ((v) => collapse(v)) as Filter,
  upperText: ((v) => collapse(v.toLocaleUpperCase('es-BO'))) as Filter,
}

const RX = {
  personName: /^[A-ZÁÉÍÓÚÜÑ]+( [A-ZÁÉÍÓÚÜÑ]+)*$/,
  businessName: /^[A-ZÁÉÍÓÚÜÑ0-9.,&-]+( [A-ZÁÉÍÓÚÜÑ0-9.,&-]+)*$/,
  digits: /^[0-9]+$/,
  document: /^[0-9]{4,15}(-[0-9A-Z]{1,3})?$/,
  username: /^[a-z0-9._-]{4,50}$/,
  email: /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/,
}

type Check = (v: string) => string | null

/** Validadores: devuelven el mensaje de error o null. */
export const v = {
  required: (msg: string): Check => (x) => (x.trim() ? null : msg),
  max: (n: number): Check => (x) => (x.length > n ? `Maximo ${n} caracteres` : null),
  between: (a: number, b: number, what = 'digitos'): Check => (x) =>
    x.length < a || x.length > b ? `Entre ${a} y ${b} ${what}` : null,
  personName: ((x) => (!x || RX.personName.test(x.trim()) ? null : 'Solo letras')) as Check,
  businessName: ((x) => (!x || RX.businessName.test(x.trim()) ? null : 'Solo letras, numeros y . , & -')) as Check,
  digits: ((x) => (!x || RX.digits.test(x) ? null : 'Solo digitos')) as Check,
  document: ((x) => (!x || RX.document.test(x) ? null : 'CI o NIT, con complemento opcional (1234567-1B)')) as Check,
  username: ((x) =>
    !x || RX.username.test(x) ? null : 'De 4 a 50: letras sin tilde, numeros, punto, guion y guion bajo') as Check,
  email: ((x) => (!x || RX.email.test(x) ? null : 'Correo no valido')) as Check,
  range: (min: number, max: number, msg?: string): Check => (x) => {
    if (!x) return null
    const n = Number(x)
    return Number.isFinite(n) && n >= min && n <= max ? null : msg ?? `Entre ${min} y ${max}`
  },
  minLength: (n: number): Check => (x) => (x.length < n ? `Minimo ${n} caracteres` : null),
}

/** Valida un formulario: { campo: [reglas] } -> { campo: mensaje } solo con los que fallan. */
export function validate<T extends Record<string, unknown>>(
  data: T,
  rules: Partial<Record<keyof T, Check[]>>,
): Record<string, string> {
  const errors: Record<string, string> = {}
  for (const [key, checks] of Object.entries(rules) as [string, Check[]][]) {
    const raw = data[key]
    const value = raw === null || raw === undefined ? '' : String(raw)
    for (const check of checks) {
      const msg = check(value)
      if (msg) {
        errors[key] = msg
        break
      }
    }
  }
  return errors
}
