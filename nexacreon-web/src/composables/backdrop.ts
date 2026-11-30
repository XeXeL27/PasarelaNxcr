// Fondo de las ventanas: mientras haya al menos una ventana o modal abierto, el panel (#app) se
// difumina y no hace scroll. Al cerrar la ultima vuelve a verse nitido. Las ventanas y modales se
// montan en <body>, fuera de #app, asi que ellas no se difuminan.

const CLASS = 'nx-fondo-difuminado'
let open = 0

export function holdBackdrop(on: boolean) {
  open = Math.max(0, open + (on ? 1 : -1))
  if (typeof document === 'undefined') return
  document.documentElement.classList.toggle(CLASS, open > 0)
  document.body.style.overflow = open > 0 ? 'hidden' : ''
}
