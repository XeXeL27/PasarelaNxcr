// Definicion de columnas compartida por la tabla, el ordenamiento y las exportaciones.

export type SortKind = 'text' | 'number' | 'date'

export interface Column<T> {
  key: string
  label: string
  /** Valor crudo para ordenar y exportar. */
  value: (row: T) => string | number | null | undefined
  /** Texto mostrado (por defecto el valor). */
  text?: (row: T) => string
  sort?: SortKind
  align?: 'left' | 'right' | 'center'
  /** Ancho minimo en px: si no entran, se ocultan columnas de la derecha. */
  minWidth?: number
  /** Ancho fijo (px) para columnas cortas. */
  width?: number
}

export function cellText<T>(col: Column<T>, row: T): string {
  if (col.text) return col.text(row)
  const v = col.value(row)
  return v === null || v === undefined ? '' : String(v)
}
