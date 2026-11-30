// Exportar listados a Excel, CSV y PDF, con las mismas columnas que la tabla.
import { cellText, type Column } from './columns'
import { fmtDateTime } from './format'
import logoUrl from '@/assets/nexacreon-gato.png'

function stamp() {
  return new Date().toISOString().slice(0, 16).replace(/[-:T]/g, '')
}

function download(blob: Blob, name: string) {
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(a.href), 2000)
}

export async function exportExcel<T>(title: string, columns: Column<T>[], rows: T[]) {
  const { default: writeXlsxFile } = await import('write-excel-file/browser')
  const header = [{ value: 'N°', fontWeight: 'bold' as const, backgroundColor: '#C8283C', textColor: '#FFFFFF' }].concat(
    columns.map((c) => ({ value: c.label, fontWeight: 'bold' as const, backgroundColor: '#C8283C', textColor: '#FFFFFF' })),
  )
  const body = rows.map((r, i) => [
    { value: i + 1, type: Number } as any,
    ...columns.map((c) => {
      const raw = c.value(r)
      if (c.sort === 'number' && raw !== null && raw !== undefined && raw !== '') {
        return { value: Number(raw), type: Number, format: '#,##0.00' }
      }
      return { value: cellText(c, r), type: String }
    }),
  ])
  await writeXlsxFile([header, ...body] as any, {
    sheet: title.slice(0, 31),
    stickyRowsCount: 1,
    columns: [{ width: 6 }, ...columns.map((c) => ({ width: Math.max(12, Math.min(40, Math.round((c.minWidth ?? 120) / 7))) }))],
  }).toFile(`${slug(title)}-${stamp()}.xlsx`)
}

export function exportCsv<T>(title: string, columns: Column<T>[], rows: T[]) {
  const esc = (s: string) => (/[",;\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s)
  const lines = [['N°', ...columns.map((c) => c.label)].map(esc).join(';')]
  rows.forEach((r, i) => {
    lines.push(
      [String(i + 1), ...columns.map((c) => {
        const raw = c.value(r)
        if (c.sort === 'number' && raw !== null && raw !== undefined && raw !== '') return String(raw)
        return cellText(c, r)
      })].map(esc).join(';'),
    )
  })
  // BOM para que Excel abra bien las tildes
  download(new Blob(['﻿' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' }), `${slug(title)}-${stamp()}.csv`)
}

export async function exportPdf<T>(title: string, columns: Column<T>[], rows: T[], subtitle?: string) {
  const { doc, startY } = await pdfDocument(title, subtitle, columns.length > 6 ? 'landscape' : 'portrait')
  const { autoTable } = await import('jspdf-autotable')
  autoTable(doc, {
    startY,
    head: [['N°', ...columns.map((c) => c.label)]],
    body: rows.map((r, i) => [String(i + 1), ...columns.map((c) => cellText(c, r))]),
    styles: { font: 'helvetica', fontSize: 8, cellPadding: 4, textColor: [36, 23, 27], lineColor: [216, 205, 200] },
    headStyles: { fillColor: [59, 16, 26], textColor: 255, fontStyle: 'bold' },
    alternateRowStyles: { fillColor: [248, 245, 243] },
    columnStyles: Object.fromEntries(
      columns.map((c, i) => [i + 1, { halign: c.align === 'right' ? 'right' : c.align === 'center' ? 'center' : 'left' }]),
    ),
    margin: { left: 32, right: 32 },
    didDrawPage: () => pdfFooter(doc),
  })
  doc.save(`${slug(title)}-${stamp()}.pdf`)
}

/** Documento PDF con la cabecera de marca. Lo usan tambien los comprobantes de liquidacion. */
export async function pdfDocument(title: string, subtitle?: string, orientation: 'portrait' | 'landscape' = 'portrait') {
  const { jsPDF } = await import('jspdf')
  const doc = new jsPDF({ unit: 'pt', format: 'a4', orientation })
  const w = doc.internal.pageSize.getWidth()
  doc.setFillColor(29, 7, 12)
  doc.rect(0, 0, w, 64, 'F')
  try {
    const img = await loadImage(logoUrl)
    doc.addImage(img, 'PNG', 28, 8, 48, 48, undefined, 'FAST')
  } catch {
    /* sin logo si no carga */
  }
  doc.setTextColor(255, 255, 255)
  doc.setFont('helvetica', 'bold')
  doc.setFontSize(16)
  doc.text('NEXACREON', 86, 30)
  doc.setFont('helvetica', 'normal')
  doc.setFontSize(9)
  doc.text('Pasarela de cobros QR', 86, 45)
  doc.setTextColor(58, 13, 22)
  doc.setFont('helvetica', 'bold')
  doc.setFontSize(14)
  doc.text(title, 32, 92)
  doc.setFont('helvetica', 'normal')
  doc.setFontSize(9)
  doc.setTextColor(119, 105, 108)
  doc.text(subtitle ? `${subtitle}  |  Generado: ${fmtDateTime(new Date().toISOString())}` : `Generado: ${fmtDateTime(new Date().toISOString())}`, 32, 108)
  return { doc, startY: 122 }
}

export function pdfFooter(doc: any) {
  const w = doc.internal.pageSize.getWidth()
  const h = doc.internal.pageSize.getHeight()
  doc.setFontSize(8)
  doc.setTextColor(119, 105, 108)
  doc.text(`Pagina ${doc.getNumberOfPages()}`, w - 32, h - 18, { align: 'right' })
  doc.text('Nexacreon - documento generado desde el panel', 32, h - 18)
}

/** Logo reducido a 144 px: el original (512 px) sumaba 1 MB a cada PDF. */
function loadImage(src: string, size = 144): Promise<string> {
  return new Promise((resolve, reject) => {
    const img = new Image()
    img.onload = () => {
      const canvas = document.createElement('canvas')
      canvas.width = canvas.height = size
      canvas.getContext('2d')?.drawImage(img, 0, 0, size, size)
      resolve(canvas.toDataURL('image/png'))
    }
    img.onerror = reject
    img.src = src
  })
}

function slug(s: string) {
  return s
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/(^-|-$)/g, '')
}
