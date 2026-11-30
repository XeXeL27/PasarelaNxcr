<script setup lang="ts">
// El gato de Nexacreon "se genera": la imagen aparece por cuadritos (como los pixeles del fondo
// del logo), desde el centro hacia afuera con un poco de azar. Cada cuadrito entra con un destello
// granate o dorado que se apaga. Al terminar se dibuja la imagen completa y nitida.
import { onBeforeUnmount, onMounted, ref } from 'vue'
import catUrl from '@/assets/nexacreon-gato.webp'

const props = withDefaults(defineProps<{ duration?: number; instant?: boolean }>(), { duration: 1500, instant: false })
const emit = defineEmits<{ done: [] }>()

const canvas = ref<HTMLCanvasElement | null>(null)
const GRID = 30
const TILE_IN = 0.3 // fraccion de la duracion que tarda cada cuadrito
const FLASH = ['140, 29, 47', '197, 144, 40', '167, 43, 64', '92, 20, 32']

let img: HTMLImageElement | null = null
let raf = 0
let start = 0
let finished = false
let tiles: { x: number; y: number; delay: number; flash: string }[] = []
let observer: ResizeObserver | null = null

function setup() {
  tiles = []
  const c = (GRID - 1) / 2
  const maxD = Math.hypot(c, c)
  for (let y = 0; y < GRID; y++) {
    for (let x = 0; x < GRID; x++) {
      const d = Math.hypot(x - c, y - c) / maxD
      const delay = Math.min(1 - TILE_IN, d * 0.55 + Math.random() * 0.17)
      tiles.push({ x, y, delay, flash: FLASH[Math.floor(Math.random() * FLASH.length)]! })
    }
  }
}

function fit() {
  const el = canvas.value
  if (!el) return null
  const dpr = Math.min(window.devicePixelRatio || 1, 2)
  const size = Math.round(el.clientWidth * dpr)
  if (el.width !== size) {
    el.width = size
    el.height = size
  }
  return el.getContext('2d')
}

function drawFull() {
  const ctx = fit()
  if (!ctx || !img) return
  ctx.clearRect(0, 0, ctx.canvas.width, ctx.canvas.height)
  ctx.globalAlpha = 1
  ctx.drawImage(img, 0, 0, ctx.canvas.width, ctx.canvas.height)
}

function frame(now: number) {
  const ctx = fit()
  if (!ctx || !img) return
  if (!start) start = now
  const t = Math.min(1, (now - start) / props.duration)
  const W = ctx.canvas.width
  const cell = W / GRID
  const src = img.naturalWidth / GRID
  ctx.clearRect(0, 0, W, W)
  for (const tile of tiles) {
    const p = Math.max(0, Math.min(1, (t - tile.delay) / TILE_IN))
    if (p <= 0) continue
    const e = 1 - Math.pow(1 - p, 3)
    const dx = tile.x * cell
    const dy = tile.y * cell
    // El cuadrito crece desde su centro mientras aparece.
    const k = 0.55 + 0.45 * e
    const off = (cell * (1 - k)) / 2
    ctx.globalAlpha = e
    ctx.drawImage(img, tile.x * src, tile.y * src, src, src, dx + off, dy + off, cell * k + 0.6, cell * k + 0.6)
    if (p < 1) {
      ctx.globalAlpha = (1 - p) * 0.55 * (img ? 1 : 0)
      ctx.fillStyle = `rgb(${tile.flash})`
      ctx.fillRect(dx + off, dy + off, cell * k, cell * k)
    }
  }
  ctx.globalAlpha = 1
  if (t < 1) {
    raf = requestAnimationFrame(frame)
  } else {
    finish()
  }
}

/** Termina ya (el usuario toco la pantalla o se pidio sin animacion). */
function finish() {
  cancelAnimationFrame(raf)
  drawFull()
  if (!finished) {
    finished = true
    emit('done')
  }
}

onMounted(async () => {
  img = new Image()
  img.src = catUrl
  try {
    await img.decode()
  } catch {
    /* si no carga, se termina igual para no trabar el ingreso */
  }
  setup()
  observer = new ResizeObserver(() => finished && drawFull())
  if (canvas.value) observer.observe(canvas.value)
  if (props.instant) finish()
  else raf = requestAnimationFrame(frame)
})

onBeforeUnmount(() => {
  cancelAnimationFrame(raf)
  observer?.disconnect()
})

defineExpose({ finish })
</script>

<template>
  <canvas ref="canvas" class="gato" role="img" aria-label="Nexacreon" />
</template>

<style scoped>
.gato {
  display: block;
  width: 100%;
  height: 100%;
}
</style>
