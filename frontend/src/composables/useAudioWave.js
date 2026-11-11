/**
 * 背景音频波浪：在整个全屏播放器背景上画几层随音乐起伏的柔性波浪。
 *
 * 与旧版「唱片外围环形柱状频谱」的区别：
 * 1. 画布铺满整屏，是背景层，不再叠在唱片上；
 * 2. 画的是连续波浪曲线，不是一根根柱子；
 * 3. 频段能量决定每个横向位置的波峰高度，谱质心（音调高低）决定波纹密度与颜色，
 *    低频能量决定浪的整体高度——音越高波纹越细密、越亮，鼓点越重浪越高。
 *
 * Web Audio 的两个硬约束（决定了模块级单例写法）：
 * 1. 同一个 HTMLAudioElement 只能被 createMediaElementSource() 接管一次，第二次会抛 InvalidStateError；
 * 2. AudioContext 一旦 close()，被接管的元素就再也接不回音频图，等于永久静音。
 * 因此 AudioContext / source 只建一次，组件卸载时只停动画、不拆音频图。
 *
 * 拿不到频谱数据时（浏览器不支持、AudioContext 尚未 running）不会变成死线，
 * 会退化成一层模拟律动，视觉效果依然成立。
 */

import { onBeforeUnmount, watch } from 'vue'

/** 频谱分段数：对数分频，低频更密 */
const BANDS = 64
const FFT_SIZE = 1024
/** 青 → 紫 → 粉，与播放器既有配色一致 */
const STOPS = [
  [125, 211, 252],
  [167, 139, 250],
  [244, 114, 182]
]

/** 三层波浪：由远及近，基线、振幅、颜色、流动速度、基础波数都不同 */
const LAYERS = [
  { base: 0.56, amp: 0.17, color: [125, 211, 252], speed: 0.85, count: 2.0, alpha: 0.26 },
  { base: 0.71, amp: 0.13, color: [167, 139, 250], speed: 1.2, count: 3.1, alpha: 0.22 },
  { base: 0.85, amp: 0.10, color: [244, 114, 182], speed: 1.55, count: 4.3, alpha: 0.19 }
]

let audioCtx = null
let analyserNode = null
let attachedEl = null
let graphFailed = false

/** 建立/复用音频分析图；失败一次就记住，不再重试刷错误 */
function ensureGraph(el) {
  if (!el) return null
  if (attachedEl === el && analyserNode) return analyserNode
  if (graphFailed) return null
  if (attachedEl && attachedEl !== el) return null
  try {
    const Ctx = window.AudioContext || window.webkitAudioContext
    if (!Ctx) {
      graphFailed = true
      return null
    }
    if (!audioCtx) audioCtx = new Ctx()
    // AudioContext 处于 suspended 时接管元素，会把声音 routing 到暂停的图里，
    // 表现就是「画面正常但音乐突然没声」。先唤醒，等真的 running 再接管。
    if (audioCtx.state !== 'running') {
      audioCtx.resume().catch(() => {})
      return null
    }
    // 先建 analyser 再接管元素：万一接管抛错，也不会把音频图拆坏
    const node = audioCtx.createAnalyser()
    node.fftSize = FFT_SIZE
    node.smoothingTimeConstant = 0.8
    const src = audioCtx.createMediaElementSource(el)
    src.connect(node)
    // 必须接回扬声器，否则接管之后就没声音了
    node.connect(audioCtx.destination)
    analyserNode = node
    attachedEl = el
    return node
  } catch (e) {
    graphFailed = true
    analyserNode = null
    return null
  }
}

/** 把 0~1 的位置映射到渐变色 */
function colorAt(t) {
  const p = Math.max(0, Math.min(0.9999, t)) * (STOPS.length - 1)
  const i = Math.floor(p)
  const f = p - i
  const a = STOPS[i]
  const b = STOPS[i + 1]
  return [
    Math.round(a[0] + (b[0] - a[0]) * f),
    Math.round(a[1] + (b[1] - a[1]) * f),
    Math.round(a[2] + (b[2] - a[2]) * f)
  ]
}

function rgba(c, a) {
  return `rgba(${c[0]},${c[1]},${c[2]},${Math.max(0, Math.min(1, a)).toFixed(3)})`
}

/** 对数分段：低频给更多段，避免整条波只被高频噪声带动 */
function buildBands(binCount) {
  const out = []
  // 上限收到约 200 bin（≈8.6kHz @44.1k）：再往上基本只剩噪声
  const logMax = Math.log(Math.min(binCount - 1, 200))
  for (let i = 0; i < BANDS; i++) {
    const a = Math.floor(Math.exp((logMax * i) / BANDS))
    const b = Math.ceil(Math.exp((logMax * (i + 1)) / BANDS))
    out.push([Math.max(1, a), Math.max(Math.max(1, a) + 1, b)])
  }
  return out
}

/** 0~255 的 FFT 幅值 → 0~1 视觉值。用 dB 而非线性，否则中高频会被压到看不见 */
function toLevel(peak) {
  const db = 20 * Math.log10((peak + 1) / 256)
  const v = (db + 48) / 48
  return v < 0 ? 0 : v > 1 ? 1 : v
}

/**
 * @param {object} opts
 * @param {import('vue').Ref<HTMLCanvasElement|null>} opts.canvas 铺满背景的画布
 * @param {() => boolean} opts.active 是否显示动画（全屏播放器打开）
 * @param {() => HTMLAudioElement|null} opts.getAudioEl 取播放器正在用的 audio 元素
 * @param {() => boolean} [opts.isPlaying] 是否在播放
 */
export function useAudioWave({ canvas, active, getAudioEl, isPlaying }) {
  let rafId = 0
  let pendingId = 0
  let running = false
  let ctx2d = null
  let bands = null
  let freqData = null
  let smooth = new Float32Array(BANDS)
  let curve = new Float32Array(BANDS)
  let simulatePhase = 0
  let wavePhase = 0
  let pitch = 0.3
  let reduced = false
  let frame = 0

  function readReducedMotion() {
    try {
      return window.matchMedia('(prefers-reduced-motion: reduce)').matches
    } catch (e) {
      return false
    }
  }

  function fitCanvas(el) {
    const rect = el.getBoundingClientRect()
    if (rect.width < 2 || rect.height < 2) return null
    // 整屏画布按 DPR=2 画会到 2880×1800，多层填充每帧成本偏高，上限收 1.5
    const dpr = Math.min(window.devicePixelRatio || 1, 1.5)
    const w = Math.round(rect.width * dpr)
    const h = Math.round(rect.height * dpr)
    if (el.width !== w || el.height !== h) {
      el.width = w
      el.height = h
    }
    return { w, h, dpr }
  }

  /** 取一帧频段数据；返回 false 表示没有真实数据、这帧走模拟 */
  function sample() {
    const node = analyserNode
    if (!node) return false
    if (!freqData || freqData.length !== node.frequencyBinCount) {
      freqData = new Uint8Array(node.frequencyBinCount)
      bands = buildBands(node.frequencyBinCount)
    }
    node.getByteFrequencyData(freqData)
    for (let i = 0; i < BANDS; i++) {
      const [a, b] = bands[i]
      let peak = 0
      for (let j = a; j < b && j < freqData.length; j++) {
        if (freqData[j] > peak) peak = freqData[j]
      }
      // dB 映射已等比放大弱频段，这里再给高频一点温和倾斜
      const tilt = 1 + (i / (BANDS - 1)) * 0.75
      const v = Math.min(1, toLevel(peak) * tilt)
      // attack 快、release 慢，浪落下时才有余韵
      smooth[i] = v > smooth[i] ? v : smooth[i] * 0.9
    }
    return true
  }

  /** 没有真实频谱时的兜底律动：错相位的正弦波，保证背景不是一条死线 */
  function simulate(playing) {
    simulatePhase += playing ? 0.06 : 0
    for (let i = 0; i < BANDS; i++) {
      if (!playing) {
        smooth[i] *= 0.9
        continue
      }
      const v =
        0.38 +
        0.28 * Math.sin(simulatePhase + i * 0.22) +
        0.16 * Math.sin(simulatePhase * 1.6 + i * 0.47)
      const level = Math.max(0.04, Math.min(1, v))
      smooth[i] = level > smooth[i] ? level : smooth[i] * 0.9
    }
  }

  /** 把 64 段频谱做邻域平滑，避免波形变成锯齿 */
  function buildCurve() {
    for (let i = 0; i < BANDS; i++) {
      let sum = 0
      let n = 0
      for (let k = -3; k <= 3; k++) {
        const j = i + k
        if (j < 0 || j >= BANDS) continue
        sum += smooth[j]
        n += 1
      }
      curve[i] = sum / n
    }
  }

  /** 平滑插值取 t∈[0,1] 处的频谱高度 */
  function curveAt(t) {
    const p = Math.max(0, Math.min(0.9999, t)) * (BANDS - 1)
    const i = Math.floor(p)
    let f = p - i
    f = f * f * (3 - 2 * f)
    const a = curve[i]
    const b = curve[Math.min(BANDS - 1, i + 1)]
    return a + (b - a) * f
  }

  /** 画一层波浪：填充 + 亮边 */
  function drawLayer(ctx, layer, w, h, dpr, energy, bass, treble, strength) {
    const c = layer.color
    // 音调越高 → 波数越多（波纹越细密）；低频越重 → 浪越高
    const count = layer.count + pitch * 3.2
    // 真实音乐的整体能量比模拟律动高不少，夹一下上限，浪峰才不会冲到唱片中部去抢主体
    const gain = Math.min(1.15, 0.16 + energy * 1.05 + bass * 0.35)
    const amp = h * layer.amp * gain
    const baseY = h * layer.base
    const step = Math.max(6, 9 * dpr)
    const pts = []

    for (let x = 0; x <= w + step; x += step) {
      const t = Math.min(1, x / w)
      // 两端收拢，波浪不会在屏幕边缘硬切断
      const envelope = Math.pow(Math.sin(Math.PI * t), 0.55)
      const wobble =
        Math.sin(t * count * Math.PI * 2 + wavePhase * layer.speed) +
        0.42 * Math.sin(t * count * 1.9 * Math.PI * 2 - wavePhase * layer.speed * 0.7)
      // 高频能量转成一圈细涟漪，叠在主浪上
      const ripple = Math.sin(t * count * 3.6 * Math.PI * 2 + wavePhase * 2) * treble * 0.3
      const v = 0.1 + curveAt(t) * 0.9 + wobble * 0.2 + ripple
      const y = baseY - amp * v * envelope
      pts.push([x, y])
    }

    ctx.save()
    ctx.globalCompositeOperation = 'lighter'

    // 浪体：向下渐隐的柔和色带
    const fill = ctx.createLinearGradient(0, baseY - amp, 0, h)
    fill.addColorStop(0, rgba(c, layer.alpha * strength))
    fill.addColorStop(0.5, rgba(c, layer.alpha * 0.34 * strength))
    fill.addColorStop(1, rgba(c, 0))
    ctx.beginPath()
    ctx.moveTo(0, h)
    for (const [x, y] of pts) ctx.lineTo(x, y)
    ctx.lineTo(w, h)
    ctx.closePath()
    ctx.fillStyle = fill
    ctx.fill()

    // 浪尖：横向两端淡出的亮线，细线 + 一层低透明度粗线代替 shadowBlur（省性能）
    const stroke = ctx.createLinearGradient(0, 0, w, 0)
    stroke.addColorStop(0, rgba(c, 0))
    stroke.addColorStop(0.18, rgba(c, 0.5 * strength))
    stroke.addColorStop(0.5, rgba(c, 0.62 * strength))
    stroke.addColorStop(0.82, rgba(c, 0.5 * strength))
    stroke.addColorStop(1, rgba(c, 0))
    ctx.beginPath()
    for (let i = 0; i < pts.length; i++) {
      const [x, y] = pts[i]
      if (i === 0) ctx.moveTo(x, y)
      else ctx.lineTo(x, y)
    }
    ctx.strokeStyle = stroke
    ctx.lineWidth = 6 * dpr
    ctx.globalAlpha = 0.16
    ctx.stroke()
    ctx.lineWidth = 1.4 * dpr
    ctx.globalAlpha = 1
    ctx.stroke()
    ctx.restore()
  }

  /** 上半部一条细「音高线」：波长由谱质心决定，音越高波纹越密、颜色越偏粉 */
  function drawPitchLine(ctx, w, h, dpr, energy, treble, strength) {
    const c = colorAt(pitch)
    const count = 2 + pitch * 9
    const amp = h * 0.045 * (0.2 + energy * 1.1 + treble * 0.3)
    const baseY = h * 0.3
    const step = Math.max(6, 9 * dpr)

    ctx.save()
    ctx.globalCompositeOperation = 'lighter'
    const stroke = ctx.createLinearGradient(0, 0, w, 0)
    stroke.addColorStop(0, rgba(c, 0))
    stroke.addColorStop(0.25, rgba(c, 0.34 * strength))
    stroke.addColorStop(0.5, rgba(c, 0.5 * strength))
    stroke.addColorStop(0.75, rgba(c, 0.34 * strength))
    stroke.addColorStop(1, rgba(c, 0))
    ctx.beginPath()
    for (let x = 0; x <= w + step; x += step) {
      const t = Math.min(1, x / w)
      const envelope = Math.pow(Math.sin(Math.PI * t), 0.7)
      const y = baseY - amp * envelope * Math.sin(t * count * Math.PI * 2 + wavePhase * 1.4)
      if (x === 0) ctx.moveTo(x, y)
      else ctx.lineTo(x, y)
    }
    ctx.strokeStyle = stroke
    ctx.lineWidth = 1.2 * dpr
    ctx.stroke()
    ctx.restore()
  }

  function draw(playing) {
    const el = canvas.value
    if (!el) return
    if (!ctx2d) ctx2d = el.getContext('2d')
    if (!ctx2d) return
    const size = fitCanvas(el)
    if (!size) return
    const { w, h, dpr } = size

    ctx2d.setTransform(1, 0, 0, 1, 0, 0)
    ctx2d.clearRect(0, 0, w, h)

    buildCurve()

    // 整体能量 / 低频 / 高频 / 谱质心（代表当前音调高低）
    let sum = 0
    let weighted = 0
    let bass = 0
    let treble = 0
    for (let i = 0; i < BANDS; i++) {
      const v = curve[i]
      sum += v
      weighted += v * i
      if (i < 8) bass += v
      if (i >= 28) treble += v
    }
    const energy = sum / BANDS
    bass /= 8
    treble /= BANDS - 28
    const centroid = sum > 0 ? weighted / sum / (BANDS - 1) : 0.3
    // 谱质心跳得快，做一层平滑，波纹密度才不会闪
    pitch = pitch * 0.9 + Math.max(0, Math.min(1, centroid * 1.35)) * 0.1

    if (playing) wavePhase += 0.012 + energy * 0.02
    const strength = 0.32 + Math.min(1, energy * 1.7) * 0.9

    for (const layer of LAYERS) {
      drawLayer(ctx2d, layer, w, h, dpr, energy, bass, treble, strength)
    }
    drawPitchLine(ctx2d, w, h, dpr, energy, treble, strength)
  }

  function tick() {
    if (!running) return
    const playing = isPlaying ? isPlaying() : false
    // 首次进入时 AudioContext 可能还没跑起来，每 30 帧重试一次接管
    if (!analyserNode && !graphFailed && getAudioEl && frame % 30 === 0) {
      ensureGraph(getAudioEl())
    }
    frame += 1
    const hasData = sample()
    if (!hasData) simulate(playing)
    draw(playing)
    rafId = window.requestAnimationFrame(tick)
  }

  function start() {
    if (running || pendingId) return
    if (!canvas.value) {
      // 全屏打开与画布挂载可能在同一轮渲染里，下一帧再试一次，避免动画不启动
      pendingId = window.requestAnimationFrame(() => {
        pendingId = 0
        if (active() && !running) start()
      })
      return
    }
    reduced = readReducedMotion()
    ensureGraph(getAudioEl ? getAudioEl() : null)
    running = true
    if (reduced) {
      // 尊重系统的「减少动态效果」：只出一帧静态波浪
      simulate(false)
      draw(false)
      running = false
      return
    }
    rafId = window.requestAnimationFrame(tick)
  }

  function stop() {
    running = false
    if (pendingId) {
      window.cancelAnimationFrame(pendingId)
      pendingId = 0
    }
    if (rafId) {
      window.cancelAnimationFrame(rafId)
      rafId = 0
    }
    smooth = new Float32Array(BANDS)
    curve = new Float32Array(BANDS)
    pitch = 0.3
    const el = canvas.value
    const c = el && el.getContext('2d')
    if (c) c.clearRect(0, 0, el.width, el.height)
  }

  /** 页面切回来时 AudioContext 可能被系统挂起，需要主动唤醒 */
  function resume() {
    if (audioCtx && audioCtx.state === 'suspended') audioCtx.resume().catch(() => {})
  }

  function onVisibility() {
    if (document.hidden) {
      if (rafId) {
        window.cancelAnimationFrame(rafId)
        rafId = 0
      }
      return
    }
    resume()
    if (running && !rafId) rafId = window.requestAnimationFrame(tick)
  }

  document.addEventListener('visibilitychange', onVisibility)

  watch(active, (on) => (on ? start() : stop()), { immediate: true })
  watch(canvas, () => {
    ctx2d = null
    if (active()) start()
  })

  onBeforeUnmount(() => {
    document.removeEventListener('visibilitychange', onVisibility)
    stop()
    // 刻意不 close audioCtx：close 之后这个 audio 元素就再也接不回音频图了
  })

  return { resume }
}
