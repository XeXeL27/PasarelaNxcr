// Directiva v-tooltip: un solo globo para toda la app, aparece a los 350 ms.
// Con el modificador .overflow solo aparece si el texto esta cortado con "...".
import type { Directive } from 'vue'

let tip: HTMLDivElement | null = null
let timer: ReturnType<typeof setTimeout> | null = null

function el() {
  if (!tip) {
    tip = document.createElement('div')
    tip.className = 'nx-tooltip'
    tip.setAttribute('role', 'tooltip')
    document.body.appendChild(tip)
  }
  return tip
}

function hide() {
  if (timer) clearTimeout(timer)
  timer = null
  tip?.classList.remove('visible')
}

function place(target: HTMLElement) {
  const t = el()
  const r = target.getBoundingClientRect()
  const tr = t.getBoundingClientRect()
  let top = r.top - tr.height - 8
  if (top < 8) top = r.bottom + 8
  let left = r.left + r.width / 2 - tr.width / 2
  left = Math.max(8, Math.min(left, window.innerWidth - tr.width - 8))
  t.style.top = `${top}px`
  t.style.left = `${left}px`
}

type TipEl = HTMLElement & { _tip?: string; _onlyOverflow?: boolean; _cleanup?: () => void }

export const vTooltip: Directive<TipEl, string | null | undefined> = {
  mounted(target, binding) {
    target._tip = binding.value ?? ''
    target._onlyOverflow = !!binding.modifiers.overflow
    const show = () => {
      if (!target._tip) return
      if (target._onlyOverflow && target.scrollWidth <= target.clientWidth) return
      timer = setTimeout(() => {
        const t = el()
        t.textContent = target._tip ?? ''
        t.style.top = '-999px'
        t.style.left = '-999px'
        requestAnimationFrame(() => {
          place(target)
          t.classList.add('visible')
        })
      }, 350)
    }
    target.addEventListener('mouseenter', show)
    target.addEventListener('mouseleave', hide)
    target.addEventListener('focus', show)
    target.addEventListener('blur', hide)
    target.addEventListener('mousedown', hide)
    target._cleanup = () => {
      target.removeEventListener('mouseenter', show)
      target.removeEventListener('mouseleave', hide)
      target.removeEventListener('focus', show)
      target.removeEventListener('blur', hide)
      target.removeEventListener('mousedown', hide)
    }
  },
  updated(target, binding) {
    target._tip = binding.value ?? ''
  },
  unmounted(target) {
    hide()
    target._cleanup?.()
  },
}
