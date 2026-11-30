<script setup lang="ts">
// Fondo de cuadritos granate y dorado apagados que titilan despacio, como el fondo del logo.
// Se concentran en los bordes y se apagan hacia el centro para no competir con el gato ni con
// el texto. ~24 cuadros por segundo; se detiene si la pestana no esta visible o si el sistema
// pide menos movimiento (entonces queda quieto).
import { onBeforeUnmount, onMounted, ref } from 'vue'

const canvas = ref<HTMLCanvasElement | null>(null)
const CELL = 16
const COLORS = ['92, 20, 32', '122, 26, 42', '61, 13, 22', '140, 29, 47', '120, 88, 34']

let cells: { x: number; y: number; color: string; base: number; speed: number; phase: number }[] = []
let raf = 0
let last = 0
let still = false
let observer: ResizeObserver | null = null

function build() {
  const el = canvas.value
  if (!el) return
  const dpr = Math.min(window.devicePixelRatio || 1, 2)
  el.width = Math.round(el.clientWidth * dpr)
  el.height = Math.round(el.clientHeight * dpr)
  const cols = Math.ceil(el.clientWidth / CELL)
  const rows = Math.ceil(el.clientHeight / CELL)
  cells = []
  for (let y = 0; y < rows; y++) {
    for (let x = 0; x < cols; x++) {
      // Distancia al centro normalizada (elipse de la pantalla): 0 centro, ~1 esquinas.
      const nx = (x / cols - 0.5) * 2
      const ny = (y / rows - 0.5) * 2
      const d = Math.min(1, Math.hypot(nx, ny) / 1.25)
      const edge = Math.max(0, (d - 0.45) / 0.55)
      if (Math.random() > 0.015 + edge * 0.4) continue
      cells.push({
        x, y,
        color: COLORS[Math.floor(Math.random() * COLORS.length)]!,
        base: (0.08 + Math.random() * 0.26) * (0.15 + edge * 0.85),
        speed: 0.6 + Math.random() * 1.2,
        phase: Math.random() * Math.PI * 2,
      })
    }
  }
  draw(performance.now())
}

function draw(now: number) {
  const el = canvas.value
  const ctx = el?.getContext('2d')
  if (!el || !ctx) return
  const dpr = el.width / el.clientWidth
  const size = (CELL - 3) * dpr
  ctx.clearRect(0, 0, el.width, el.height)
  const t = now / 1000
  for (const c of cells) {
    const a = still ? c.base : c.base * (0.45 + 0.55 * (0.5 + 0.5 * Math.sin(t * c.speed + c.phase)))
    ctx.fillStyle = `rgba(${c.color}, ${a.toFixed(3)})`
    ctx.fillRect(c.x * CELL * dpr, c.y * CELL * dpr, size, size)
  }
}

function loop(now: number) {
  raf = requestAnimationFrame(loop)
  if (document.hidden || now - last < 42) return
  last = now
  draw(now)
}

onMounted(() => {
  still = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  observer = new ResizeObserver(build)
  if (canvas.value) observer.observe(canvas.value)
  build()
  if (!still) raf = requestAnimationFrame(loop)
})

onBeforeUnmount(() => {
  cancelAnimationFrame(raf)
  observer?.disconnect()
})
</script>

<template>
  <canvas ref="canvas" class="campo" aria-hidden="true" />
</template>

<style scoped>
.campo {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
</style>
