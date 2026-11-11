<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { usePlayerStore } from '@/stores/player'

const props = defineProps({
  density: { type: Number, default: 0.00016 },
  drift: { type: Number, default: 0.08 },
  shooting: { type: Boolean, default: true }
})

const player = usePlayerStore()

/** 星空是纯装饰，30fps 足够；每帧几百次 arc+fill，60fps 纯属浪费 */
const FRAME_MS = 33

const canvasRef = ref(null)
let ctx = null
let raf = 0
let lastDraw = 0
let width = 0
let height = 0
let dpr = 1
let stars = []
let meteors = []
let lastMeteor = 0
let resizeTimer = null

function randomStar(seedY = null) {
  return {
    x: Math.random() * width,
    y: seedY === null ? Math.random() * height : seedY,
    r: Math.random() * 1.5 + 0.35,
    base: Math.random() * 0.55 + 0.25,
    phase: Math.random() * Math.PI * 2,
    speed: Math.random() * 0.9 + 0.35,
    hue: Math.random() > 0.82 ? 'rgba(167,139,250,' : Math.random() > 0.6 ? 'rgba(125,211,252,' : 'rgba(255,255,255,'
  }
}

function buildStars() {
  const count = Math.min(360, Math.max(90, Math.round(width * height * props.density)))
  stars = Array.from({ length: count }, () => randomStar())
}

function resize() {
  const canvas = canvasRef.value
  if (!canvas) return
  const rect = canvas.parentElement.getBoundingClientRect()
  dpr = Math.min(window.devicePixelRatio || 1, 1.5)
  width = rect.width
  height = rect.height
  canvas.width = Math.floor(width * dpr)
  canvas.height = Math.floor(height * dpr)
  canvas.style.width = width + 'px'
  canvas.style.height = height + 'px'
  ctx = canvas.getContext('2d')
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  buildStars()
}

function spawnMeteor() {
  meteors.push({
    x: Math.random() * width * 0.9,
    y: Math.random() * height * 0.45,
    vx: 5.5 + Math.random() * 2.4,
    vy: 1.6 + Math.random() * 0.8,
    life: 1,
    len: 90 + Math.random() * 90
  })
}

function draw(ts) {
  raf = requestAnimationFrame(draw)
  if (!ctx) return
  if (ts - lastDraw < FRAME_MS) return
  lastDraw = ts
  ctx.clearRect(0, 0, width, height)
  const t = ts / 1000

  for (const star of stars) {
    star.y += props.drift * star.speed
    if (star.y > height + 2) {
      star.y = -2
      star.x = Math.random() * width
    }
    const alpha = Math.max(0.08, star.base * (0.55 + 0.45 * Math.sin(t * star.speed + star.phase)))
    ctx.beginPath()
    ctx.fillStyle = star.hue + alpha.toFixed(3) + ')'
    ctx.arc(star.x, star.y, star.r, 0, Math.PI * 2)
    ctx.fill()
    if (star.r > 1.35) {
      ctx.beginPath()
      ctx.fillStyle = star.hue + (alpha * 0.14).toFixed(3) + ')'
      ctx.arc(star.x, star.y, star.r * 3.4, 0, Math.PI * 2)
      ctx.fill()
    }
  }

  if (!props.shooting) return
  if (t - lastMeteor > 4.5 + Math.random() * 4) {
    lastMeteor = t
    spawnMeteor()
  }
  meteors = meteors.filter((m) => m.life > 0)
  for (const m of meteors) {
    m.x += m.vx
    m.y += m.vy
    m.life -= 0.008
    const grad = ctx.createLinearGradient(m.x, m.y, m.x - m.len, m.y - (m.len * m.vy) / m.vx)
    grad.addColorStop(0, `rgba(255,255,255,${0.85 * m.life})`)
    grad.addColorStop(0.4, `rgba(167,139,250,${0.4 * m.life})`)
    grad.addColorStop(1, 'rgba(125,211,252,0)')
    ctx.strokeStyle = grad
    ctx.lineWidth = 1.6
    ctx.beginPath()
    ctx.moveTo(m.x, m.y)
    ctx.lineTo(m.x - m.len, m.y - (m.len * m.vy) / m.vx)
    ctx.stroke()
  }
}

function stopLoop() {
  if (raf) {
    cancelAnimationFrame(raf)
    raf = 0
  }
}

function startLoop() {
  if (!raf && !document.hidden && !player.fullscreen) {
    lastDraw = 0
    raf = requestAnimationFrame(draw)
  }
}

function onVisibility() {
  if (document.hidden) stopLoop()
  else startLoop()
}

// 全屏播放器是覆盖整个视口的不透明层，底下的星空完全看不见。
// 不停掉的话它会一直每帧画几百颗星（实测 1.5 秒 7.6 万次 fill），
// 和背景波浪抢主线程 / GPU，表现为播放器明显卡顿。
watch(() => player.fullscreen, (full) => (full ? stopLoop() : startLoop()))

function onResize() {
  clearTimeout(resizeTimer)
  resizeTimer = setTimeout(resize, 160)
}

onMounted(() => {
  resize()
  startLoop()
  window.addEventListener('resize', onResize)
  document.addEventListener('visibilitychange', onVisibility)
})

onBeforeUnmount(() => {
  stopLoop()
  window.removeEventListener('resize', onResize)
  document.removeEventListener('visibilitychange', onVisibility)
  clearTimeout(resizeTimer)
})
</script>

<template>
  <canvas ref="canvasRef" class="star-field" />
</template>

<style scoped>
.star-field {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
  z-index: 1;
}
</style>
