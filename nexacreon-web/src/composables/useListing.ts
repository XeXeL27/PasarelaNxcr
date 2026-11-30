// Buscar, ordenar y filtrar un listado en el navegador, con las mismas columnas de la tabla.
import { computed, ref, type Ref } from 'vue'
import { cellText, type Column } from '@/lib/columns'

export interface SortOption {
  value: string
  label: string
}

function normalize(s: string) {
  return s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()
}

export function useListing<T>(
  rows: Ref<T[]>,
  columns: Ref<Column<T>[]> | Column<T>[],
  opts: { defaultSort?: string; filter?: (row: T) => boolean } = {},
) {
  const cols = computed(() => (Array.isArray(columns) ? columns : columns.value))
  const search = ref('')
  const sort = ref(opts.defaultSort ?? '')

  const sortOptions = computed<SortOption[]>(() =>
    cols.value.flatMap((c) => {
      if (!c.sort) return []
      const [a, b] =
        c.sort === 'date'
          ? ['Mas reciente primero', 'Mas antiguo primero']
          : c.sort === 'number'
            ? ['Menor a mayor', 'Mayor a menor']
            : ['De la A a la Z', 'De la Z a la A']
      const [da, db] = c.sort === 'date' ? ['desc', 'asc'] : ['asc', 'desc']
      return [
        { value: `${c.key}:${da}`, label: `${c.label}: ${a}` },
        { value: `${c.key}:${db}`, label: `${c.label}: ${b}` },
      ]
    }),
  )

  const result = computed(() => {
    let list = rows.value
    if (opts.filter) list = list.filter(opts.filter)
    const q = normalize(search.value.trim())
    if (q) {
      list = list.filter((r) => cols.value.some((c) => normalize(cellText(c, r)).includes(q)))
    }
    if (sort.value) {
      const [key, dir] = sort.value.split(':')
      const col = cols.value.find((c) => c.key === key)
      if (col) {
        const sign = dir === 'desc' ? -1 : 1
        list = [...list].sort((a, b) => {
          const va = col.value(a)
          const vb = col.value(b)
          if (va === vb) return 0
          if (va === null || va === undefined || va === '') return 1
          if (vb === null || vb === undefined || vb === '') return -1
          if (col.sort === 'number') return (Number(va) - Number(vb)) * sign
          return String(va).localeCompare(String(vb), 'es', { numeric: true }) * sign
        })
      }
    }
    return list
  })

  return { search, sort, sortOptions, result }
}
