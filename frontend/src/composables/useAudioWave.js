/**
 * 背景音频波浪：在全屏播放器背景上画几层随音乐起伏的柔性波浪。
 *
 * 音调映射：
 * - 各频段能量（64 段对数频谱，经邻域平滑）决定横向每个位置波峰的高低；
 * - 谱质心（整体音调高低）决定波纹密度：音越高波纹越密、颜色越偏粉；
 * - 低频与总能量决定浪的整体高度，高频只叠一层很轻的细涟漪。
 *
 * 性能约束（这版专门为「卡顿」做过收敛，改参数时请保留）：
 * - 画布 DPR 固定 1：整屏柔波不需要高分屏，2x/1.5x 的像素量是 4x/2.25x；
 * - 绘制节流到约 30fps（暂停时约 9fps）：音乐可视化不需要 60fps；
 * - 渐变按画布尺寸缓存，绘制时只用 globalAlpha 调节强度，避免每帧 new 渐变；
 * - 采样点预分配 Float32Array，并用二次贝塞尔中点法平滑，既圆润又省点；
 * - 歌词面板去掉了 backdrop-filter：它正好压在每帧变化的画布上，
 *   全屏实时模糊是这类页面最大的掉帧来源（详见 FullPlayer.vue）。
 *
 * Web Audio 的硬约束：同一个 HTMLAudioElement 只能 createMediaElementSource 一次；
 * AudioContext close() 之后该元素再也接不回音频图，所以模块级单例、永不 close。
 * 拿不到频谱数据时退化成模拟律动，不会变成一条死线。
 */

import { onBeforeUnmount, watch } from 'vue'

const BANDS = 64
const FFT_SIZE = 1024
/** 目标帧间隔：播放 30fps，暂停 9fps（暂停时画面基本静止，没必要重画） */
const FRAME_MS = 33
const IDLE_FRAME_MS = 110

/** 青 → 紫 → 粉，与播放器既有配色一致 */
const STOPS = [
  [125, 211, 252],
  [167, 139, 250],
  [244, 114, 182]
]

/**
 * 三层波浪：波数刻意压低（1~2 个周期），避免满屏碎峰。
 * 三层共用同一个 wavePhase（不再各用不同 speed 各走各的），只给固定相位偏移，
 * 这样看起来是同一股波列的三层，而不是三条互不相干的色带。
 */
const LAYERS = [
  // 低音拖起最外层的大浪，中音托住中层，高音让最上层细碎地跳——
  // 三层各用各的频段能量，才不会像「同一个包络复制三条」。
  { base: 0.66, amp: 0.12, color: [125, 211, 252], phase: 0, count: 1.0, alpha: 0.24, drive: 'bass', gainScale: 1.8, beatScale: 0.8 },
  { base: 0.78, amp: 0.1, color: [167, 139, 250], phase: 0.75, count: 1.5, alpha: 0.21, drive: 'mid', gainScale: 2.2, beatScale: 0.55 },
  { base: 0.9, amp: 0.08, color: [244, 114, 182], phase: 1.5, count: 2.0, alpha: 0.2, drive: 'treble', gainScale: 3.4, beatScale: 0.35 }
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
    const node = audioCtx.createAnalyser()
    node.fftSize = FFT_SIZE
    node.smoothingTimeConstant = 0.8
    const src = audioCtx.createMediaElementSource(el)
    src.connect(node)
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
  // 上限约 200 bin（≈8.6kHz @44.1k）：再往上基本只剩噪声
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
  /** 能量包络：起音快、回落慢，浪高才会跟着人声 / 鼓点起伏，而不是一条固定高度的色带 */
  let env = 0.25
  /** 低频滑动均值，用来做鼓点脉冲 */
  let bassAvg = 0.25
  let beat = 0

  let lastDraw = 0
  let lastAttachTry = 0
  let sizeCache = null
  /** 缓存渐变：只在画布尺寸变化时重建 */
  let gcache = null
  /** 采样点缓冲，避免每帧分配对象数组 */
  let buf = new Float32Array(512)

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
    // 背景柔波固定 1x：视觉几乎看不出差别，像素量却只有 1.5x 的 44%
    const dpr = 1
    const w = Math.round(rect.width * dpr)
    const h = Math.round(rect.height * dpr)
    if (el.width !== w || el.height !== h) {
      el.width = w
      el.height = h
    }
    return { w, h, dpr }
  }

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
      const tilt = 1 + (i / (BANDS - 1)) * 0.75
      const v = Math.min(1, toLevel(peak) * tilt)
      smooth[i] = v > smooth[i] ? v : smooth[i] * 0.9
    }
    return true
  }

  /** 无真实频谱时的兜底律动，波数比真实频谱更少，避免看起来像在乱抖 */
  function simulate(playing) {
    simulatePhase += playing ? 0.05 : 0
    for (let i = 0; i < BANDS; i++) {
      if (!playing) {
        smooth[i] *= 0.9
        continue
      }
      const v =
        0.4 +
        0.26 * Math.sin(simulatePhase + i * 0.16) +
        0.14 * Math.sin(simulatePhase * 1.5 + i * 0.33)
      const level = Math.max(0.04, Math.min(1, v))
      smooth[i] = level > smooth[i] ? level : smooth[i] * 0.9
    }
  }

  /** 11 点邻域平滑：频谱 bin 的尖刺是「碎峰」的主要来源，多平滑一遍最省事 */
  function buildCurve() {
    for (let i = 0; i < BANDS; i++) {
      let sum = 0
      let n = 0
      for (let k = -5; k <= 5; k++) {
        const j = i + k
        if (j < 0 || j >= BANDS) continue
        sum += smooth[j]
        n += 1
      }
      curve[i] = sum / n
    }
  }

  function curveAt(t) {
    const p = Math.max(0, Math.min(0.9999, t)) * (BANDS - 1)
    const i = Math.floor(p)
    let f = p - i
    f = f * f * (3 - 2 * f)
    const a = curve[i]
    const b = curve[Math.min(BANDS - 1, i + 1)]
    return a + (b - a) * f
  }

  function ensureBuf(n) {
    if (buf.length < n * 2) buf = new Float32Array(n * 2)
  }

  /** 用二次贝塞尔中点法把折线画成平滑曲线，比逐点 lineTo 更圆润 */
  function traceCurve(ctx, n, closeBottom, w, h) {
    if (n < 2) return
    ctx.beginPath()
    ctx.moveTo(buf[0], buf[1])
    for (let i = 1; i < n - 1; i++) {
      const cx = buf[i * 2]
      const cy = buf[i * 2 + 1]
      const nx = buf[(i + 1) * 2]
      const ny = buf[(i + 1) * 2 + 1]
      ctx.quadraticCurveTo(cx, cy, (cx + nx) / 2, (cy + ny) / 2)
    }
    ctx.lineTo(buf[(n - 1) * 2], buf[(n - 1) * 2 + 1])
    if (closeBottom) {
      ctx.lineTo(w, h)
      ctx.lineTo(0, h)
      ctx.closePath()
    }
  }

  /** 尺寸变化时才创建渐变；alpha 烘进色标，强度用 globalAlpha 调 */
  function ensureGradients(ctx, w, h) {
    if (gcache && gcache.w === w && gcache.h === h) return gcache
    const fills = []
    const strokes = []
    for (const layer of LAYERS) {
      const c = layer.color
      const top = h * layer.base - h * layer.amp * 1.7
      // 只填充到基线下方约 0.16h：形成一条淡淡的光带，而不是一直糊到画面底部的色块。
      // 三层叠在一起也不会在底部堆成一片死色，主体（歌名、按钮）背景更干净。
      const bottom = h * layer.base + h * 0.16
      const f = ctx.createLinearGradient(0, top, 0, bottom)
      f.addColorStop(0, rgba(c, layer.alpha))
      f.addColorStop(0.55, rgba(c, layer.alpha * 0.32))
      f.addColorStop(1, rgba(c, 0))
      fills.push(f)

      const s = ctx.createLinearGradient(0, 0, w, 0)
      s.addColorStop(0, rgba(c, 0))
      s.addColorStop(0.18, rgba(c, 0.5))
      s.addColorStop(0.5, rgba(c, 0.62))
      s.addColorStop(0.82, rgba(c, 0.5))
      s.addColorStop(1, rgba(c, 0))
      strokes.push(s)
    }
    gcache = { w, h, fills, strokes }
    return gcache
  }

  function drawLayer(ctx, layer, index, w, h, dpr, levels, strength) {
    // 音调越高 → 波数略增（1.6 倍系数，避免又变成碎峰）
    const count = layer.count + pitch * 1.6
    // 每层吃自己的频段能量，再叠加统一鼓点脉冲；夹住上限，别冲到唱片中部抢主体
    const drive = layer.drive === 'bass' ? levels.bass : layer.drive === 'mid' ? levels.mid : levels.treble
    const gain = Math.min(1.9, 0.14 + drive * layer.gainScale + beat * layer.beatScale)
    const amp = h * layer.amp * gain
    const baseY = h * layer.base
    // 采样间距放大到 18px：曲线更顺，点数少一半以上
    const step = Math.max(12, 18 * dpr)

    let n = 0
    let x = 0
    while (true) {
      const t = Math.min(1, x / w)
      const envelope = Math.pow(Math.sin(Math.PI * t), 0.55)
      // 三层共用同一个 wavePhase，只差固定相位：同向流动，视觉上是一股波列
      const wobble =
        Math.sin(t * count * Math.PI * 2 + wavePhase + layer.phase) +
        0.28 * Math.sin(t * count * 1.5 * Math.PI * 2 - wavePhase * 0.65 + layer.phase * 0.4)
      // 高频细涟漪只保留很轻的一层，之前 0.3 会让波峰长出一圈小锯齿
      const ripple = Math.sin(t * count * 2.4 * Math.PI * 2 + wavePhase * 2) * levels.treble * 0.14
      const v = 0.12 + curveAt(t) * 0.88 + wobble * 0.22 + ripple
      ensureBuf(n + 1)
      buf[n * 2] = x
      buf[n * 2 + 1] = baseY - amp * v * envelope
      n += 1
      if (x >= w) break
      x = Math.min(w, x + step)
    }

    const g = ensureGradients(ctx, w, h)
    ctx.save()
    ctx.globalCompositeOperation = 'lighter'

    traceCurve(ctx, n, true, w, h)
    ctx.globalAlpha = Math.min(1, strength)
    ctx.fillStyle = g.fills[index]
    ctx.fill()

    traceCurve(ctx, n, false, w, h)
    ctx.strokeStyle = g.strokes[index]
    // 粗线低透明度当光晕，省掉每帧开销很大的 shadowBlur
    ctx.lineWidth = 5 * dpr
    ctx.globalAlpha = 0.14 * strength
    ctx.stroke()
    ctx.lineWidth = 1.4 * dpr
    ctx.globalAlpha = Math.min(1, strength)
    ctx.stroke()
    ctx.restore()
  }

  /** 上半部一条细音高线：波长由谱质心决定，音越高波纹越密、颜色越偏粉 */
  function drawPitchLine(ctx, w, h, dpr, treble, strength) {
    const c = colorAt(pitch)
    // 频率同样压到 1~3 个周期
    const count = 1.2 + pitch * 3.6
    const amp = h * 0.045 * (0.12 + env * 1.5 + beat * 0.5 + treble * 0.2)
    const baseY = h * 0.3
    const step = Math.max(12, 18 * dpr)

    let n = 0
    let x = 0
    while (true) {
      const t = Math.min(1, x / w)
      const envelope = Math.pow(Math.sin(Math.PI * t), 0.7)
      ensureBuf(n + 1)
      buf[n * 2] = x
      buf[n * 2 + 1] = baseY - amp * envelope * Math.sin(t * count * Math.PI * 2 + wavePhase * 1.3)
      n += 1
      if (x >= w) break
      x = Math.min(w, x + step)
    }

    const stroke = ctx.createLinearGradient(0, 0, w, 0)
    stroke.addColorStop(0, rgba(c, 0))
    stroke.addColorStop(0.25, rgba(c, 0.34))
    stroke.addColorStop(0.5, rgba(c, 0.5))
    stroke.addColorStop(0.75, rgba(c, 0.34))
    stroke.addColorStop(1, rgba(c, 0))

    ctx.save()
    ctx.globalCompositeOperation = 'lighter'
    traceCurve(ctx, n, false, w, h)
    ctx.strokeStyle = stroke
    ctx.lineWidth = 1.1 * dpr
    // 音高线更亮一点，并跟着鼓点闪，作为「整首曲子有在动」的视觉锚点
    ctx.globalAlpha = Math.min(1, 0.35 + strength * 0.6 + beat * 0.25)
    ctx.stroke()
    ctx.restore()
  }

  function draw(playing) {
    const el = canvas.value
    if (!el) return
    if (!ctx2d) ctx2d = el.getContext('2d')
    if (!ctx2d) return
    // 尺寸读取每帧做一次很便宜，且不写 DOM，不会触发强制重排
    const size = fitCanvas(el)
    if (!size) return
    if (!sizeCache || sizeCache.w !== size.w || sizeCache.h !== size.h) {
      sizeCache = size
      gcache = null
    }
    const { w, h, dpr } = size

    ctx2d.setTransform(1, 0, 0, 1, 0, 0)
    ctx2d.clearRect(0, 0, w, h)

    buildCurve()

    let sum = 0
    let weighted = 0
    let bass = 0
    let mid = 0
    let treble = 0
    for (let i = 0; i < BANDS; i++) {
      const v = curve[i]
      sum += v
      weighted += v * i
      if (i < 8) bass += v
      else if (i < 28) mid += v
      else treble += v
    }
    const energy = sum / BANDS
    bass /= 8
    mid /= 20
    treble /= BANDS - 28
    const levels = { bass, mid, treble }
    const centroid = sum > 0 ? weighted / sum / (BANDS - 1) : 0.3
    pitch = pitch * 0.9 + Math.max(0, Math.min(1, centroid * 1.35)) * 0.1

    // 包络快攻慢放 + 低频相对均值做鼓点脉冲：
    // 之前直接用平均能量，响度从 -36dB 升到 -21dB 浪高也几乎不变，看起来就是一潭死水。
    env = energy > env ? env + (energy - env) * 0.55 : env * 0.9 + energy * 0.1
    bassAvg = bassAvg * 0.95 + bass * 0.05
    beat = Math.max(0, Math.min(1, (bass - bassAvg) * 4 + 0.12))

    // 相位推进加快：波峰少，但要让整条波明显流动起来，和唱片旋转、歌词滚动同一个节奏感
    if (playing) wavePhase += 0.035 + env * 0.06
    const strength = Math.min(1.2, 0.3 + env * 1.0 + beat * 0.32)

    for (let i = 0; i < LAYERS.length; i++) {
      drawLayer(ctx2d, LAYERS[i], i, w, h, dpr, levels, strength)
    }
    drawPitchLine(ctx2d, w, h, dpr, treble, strength)
  }

  function tick(ts) {
    if (!running) return
    const playing = isPlaying ? isPlaying() : false
    // 每秒重试一次接管 AudioContext，直到成功
    if (!analyserNode && !graphFailed && getAudioEl && ts - lastAttachTry > 1000) {
      lastAttachTry = ts
      ensureGraph(getAudioEl())
    }
    // 节流：30fps 对音乐可视化足够，省下的时间让页面滚动 / 歌词切换更顺
    const interval = playing ? FRAME_MS : IDLE_FRAME_MS
    if (!lastDraw || ts - lastDraw >= interval) {
      lastDraw = ts
      const hasData = sample()
      if (!hasData) simulate(playing)
      draw(playing)
    }
    rafId = window.requestAnimationFrame(tick)
  }

  function start() {
    if (running || pendingId) return
    if (!canvas.value) {
      // 全屏打开与画布挂载可能在同一轮渲染里，下一帧再试一次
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
    lastDraw = 0
    lastAttachTry = 0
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
    env = 0.25
    bassAvg = 0.25
    beat = 0
    sizeCache = null
    gcache = null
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
    if (running && !rafId) {
      lastDraw = 0
      rafId = window.requestAnimationFrame(tick)
    }
  }

  document.addEventListener('visibilitychange', onVisibility)

  watch(active, (on) => (on ? start() : stop()), { immediate: true })
  watch(canvas, () => {
    ctx2d = null
    sizeCache = null
    gcache = null
    if (active()) start()
  })

  onBeforeUnmount(() => {
    document.removeEventListener('visibilitychange', onVisibility)
    stop()
    // 刻意不 close audioCtx：close 之后这个 audio 元素就再也接不回音频图了
  })

  return { resume }
}
