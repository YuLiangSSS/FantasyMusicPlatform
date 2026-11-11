/**
 * 背景音频波浪：在全屏播放器背景上画几层随音乐起伏的柔性波浪。
 *
 * 音调映射：
 * - 各频段能量（64 段对数频谱，经邻域平滑）决定横向每个位置波峰的高低；
 * - 谱质心（整体音调高低）决定波纹密度：音越高波纹越密、颜色越偏粉；
 * - 低 / 中 / 高频分别驱动最外、中间、最上层，让三层各有性格；
 * - 低频突变（鼓点）给一个衰减脉冲，让浪「跳一下」而不是整体换高度。
 *
 * 流畅性的核心（改之前务必看懂，这是前几版一直被说「卡顿」的根因）：
 * - **必须跟着 rAF 跑满**，不能节流到 30fps。实测这台机器刷新率约 160Hz（帧间隔 6.2ms），
 *   满屏其他元素 160fps、只有波浪 30fps，视觉上就是明显的顿挫，
 *   再怎么调形状也没用。canvas 实测每秒总耗时只有 2~3ms，完全画得起；
 * - **一切按 dt（秒）推进**，不按帧数。之前 wavePhase 每帧加固定值、包络每帧乘 0.9，
 *   帧率一变速度就变，画面忽快忽慢；
 * - **所有驱动量都过一遍指数平滑**（approach()）。浪高直接等于 bass*1.8+beat*0.8 时，
 *   增益会在相邻帧之间大跳，画布上就是浪峰瞬移，看起来是「抽搐」而不是「起伏」；
 * - 真·弱机兜底：只有当 JS 绘制耗时超过本帧预算一半时才隔帧画，
 *   阈值按实测帧间隔推算（165Hz 一帧 6ms、60Hz 16.7ms），避免在高刷屏上误判。
 *
 * Web Audio 的硬约束：同一个 HTMLAudioElement 只能 createMediaElementSource 一次；
 * AudioContext close() 之后该元素再也接不回音频图，所以模块级单例、永不 close。
 * 拿不到频谱数据时退化成模拟律动，不会变成一条死线。
 */

import { onBeforeUnmount, watch } from 'vue'

const BANDS = 64
const FFT_SIZE = 1024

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
 * gainScale 是各层吃自己频段能量的力度；beatScale 是鼓点脉冲对浪高的加成。
 */
const LAYERS = [
  { base: 0.66, amp: 0.12, color: [125, 211, 252], phase: 0, count: 1.0, alpha: 0.24, drive: 'bass', gainScale: 1.5, beatScale: 0.55 },
  { base: 0.78, amp: 0.1, color: [167, 139, 250], phase: 0.75, count: 1.5, alpha: 0.21, drive: 'mid', gainScale: 1.9, beatScale: 0.4 },
  { base: 0.9, amp: 0.08, color: [244, 114, 182], phase: 1.5, count: 2.0, alpha: 0.2, drive: 'treble', gainScale: 2.8, beatScale: 0.25 }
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

/**
 * 指数逼近：把 cur 拉向 target，k 越大越快。
 * 用 1-exp(-dt*k) 而不是固定系数，帧率变化时手感完全一致——
 * 这是「按秒推进」的关键，固定系数会随 fps 变快变慢。
 */
function approach(cur, target, dt, k) {
  return cur + (target - cur) * (1 - Math.exp(-dt * k))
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
  /** 谱质心 0~1（平滑后） */
  let pitch = 0.3
  let reduced = false

  /** 三个频段的能量（都已平滑，直接用于绘制，不要再拿原始值） */
  let bassS = 0.2
  let midS = 0.2
  let trebleS = 0.2
  /** 总能量包络 */
  let env = 0.22
  /** 鼓点脉冲 0~1，起音后按秒衰减 */
  let beat = 0
  /** 低频慢速均值，用来做起音检测（比能量本身慢很多） */
  let bassSlow = 0.2

  /** 每层独立的、平滑后的浪高增益：这是「不抖」的关键，绘制时直接用它 */
  const gains = new Float32Array(LAYERS.length)
  for (let i = 0; i < LAYERS.length; i++) gains[i] = 0.5
  /** 整体亮度/不透明度，同样平滑 */
  let strength = 0.6
  /** 当前静息增益：暂停时各层收敛到的目标值，用于判断「画面是否已经彻底静止」 */
  let restGain = 0.16

  let lastTs = 0
  let lastAttachTry = 0
  let sizeCache = null
  /** 缓存渐变：只在画布尺寸变化时重建 */
  let gcache = null
  /** 采样点缓冲，避免每帧分配对象数组 */
  let buf = new Float32Array(512)
  /** draw 的 JS 耗时滑动均值（不含 GPU 光栅化），用于弱机自动隔帧 */
  let drawCost = 0
  /** 最近观察到的帧间隔均值，用来判断「这一帧还剩多少预算」 */
  let frameMs = 16.7
  let skipFlip = false
  /** 暂停后画面静止：连续若干帧没有明显变化就停止重绘，省电 */
  let idleFrames = 0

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

  function sample(dt) {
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
      // 上升立刻、回落按秒：之前是乘固定 0.9，帧率越高回落越快，手感会变
      smooth[i] = v > smooth[i] ? v : approach(smooth[i], v, dt, 2.2)
    }
    return true
  }

  /** 无真实频谱时的兜底律动，波数比真实频谱更少，避免看起来像在乱抖 */
  function simulate(dt) {
    simulatePhase += dt * 1.6
    for (let i = 0; i < BANDS; i++) {
      const v =
        0.42 +
        0.22 * Math.sin(simulatePhase + i * 0.14) +
        0.12 * Math.sin(simulatePhase * 1.4 + i * 0.3)
      const level = Math.max(0.05, Math.min(1, v))
      // 兜底也要用 dt 衰减，否则帧率一变抖动幅度就变
      smooth[i] = level > smooth[i] ? level : approach(smooth[i], level, dt, 6)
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

  function drawLayer(ctx, layer, index, w, h, dpr) {
    // 音调越高 → 波数略增（1.6 倍系数，避免又变成碎峰）
    const count = layer.count + pitch * 1.6
    // gains[index] 是已经平滑过的增益，这里不要再叠加任何原始能量
    const amp = h * layer.amp * gains[index]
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
      const ripple = Math.sin(t * count * 2.4 * Math.PI * 2 + wavePhase * 2) * trebleS * 0.14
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
  function drawPitchLine(ctx, w, h, dpr) {
    const c = colorAt(pitch)
    // 频率同样压到 1~3 个周期
    const count = 1.2 + pitch * 3.6
    const amp = h * 0.045 * (0.12 + env * 1.5 + beat * 0.35)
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

  /** 用最近的频谱更新所有「已平滑」的驱动量；dt 保证手感与帧率无关 */
  function updateLevels(dt, playing) {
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

    // 暂停时 analyser 会一直返回最后一帧的频谱（不是 0），如果照常使用，
    // 波浪会保持满速空转、永远不停。这里直接喂 0，让它自然沉静下来再停止重绘。
    const inBass = playing ? bass : 0
    const inMid = playing ? mid : 0
    const inTreble = playing ? treble : 0
    const inEnergy = playing ? energy : 0

    // 起音检测：低频比「慢均值」高出多少。之前直接用 bass-bassAvg*4+0.12，
    // 每帧都在 0/1 之间乱跳，浪高跟着抽搐；现在只用来点亮一个按秒衰减的脉冲。
    bassSlow = approach(bassSlow, inBass, dt, 1.6)
    const onset = inBass - bassSlow
    if (playing && onset > 0.055) {
      // 起音立刻把脉冲顶上去（有冲击感），但最多到 1
      beat = Math.min(1, beat + onset * 3.2)
    }
    // 衰减按秒走：k=5 时大约 0.2s 从 1 落到 0.37，像鼓点自然余振
    beat = approach(beat, 0, dt, 5)

    // 三频段各自平滑：起音快、回落慢，浪高才会「涌上来」而不是瞬间换高度
    bassS = energyApproach(bassS, inBass, dt)
    midS = energyApproach(midS, inMid, dt)
    trebleS = energyApproach(trebleS, inTreble, dt)
    env = energyApproach(env, inEnergy, dt)

    const centroid = sum > 0 ? weighted / sum / (BANDS - 1) : 0.3
    pitch = approach(pitch, Math.max(0, Math.min(1, centroid * 1.35)), dt, 2.2)

    // 每层增益单独平滑（k≈3.4：约 0.3s 跟上音乐，比人耳感觉「跟上」稍快一点点）
    // rest：暂停时的「静息高度」。不给 0 是因为那样波浪会塌成一条直线，
    // 给 0.55 保留一条安静的波，看起来像「音乐停了但画面还在」，而不是坏掉。
    const rest = playing ? 0.16 : 0.55
    restGain = rest
    for (let i = 0; i < LAYERS.length; i++) {
      const L = LAYERS[i]
      const drive = L.drive === 'bass' ? bassS : L.drive === 'mid' ? midS : trebleS
      const target = Math.min(1.75, rest + drive * L.gainScale + beat * L.beatScale)
      gains[i] = approach(gains[i], target, dt, 3.4)
    }
    strength = approach(strength, Math.min(1.1, 0.34 + env * 0.95 + beat * 0.25), dt, 3)
  }

  /** 包络专用：上升快（k=9）、下降慢（k=2.4），听感上是「涌起 → 慢慢退去」 */
  function energyApproach(cur, target, dt) {
    return approach(cur, target, dt, target > cur ? 9 : 2.4)
  }

  function draw(dt, playing) {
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
    updateLevels(dt, playing)

    // 相位按秒推进：帧率高时每帧走得更少，观感速度恒定
    if (playing) wavePhase += dt * (1.5 + env * 1.9)

    for (let i = 0; i < LAYERS.length; i++) {
      drawLayer(ctx2d, LAYERS[i], i, w, h, dpr)
    }
    drawPitchLine(ctx2d, w, h, dpr)
  }

  function tick(ts) {
    if (!running) return
    // dt 夹到 50ms：切后台回来或卡住时不要让相位一次跳很远
    const dt = lastTs ? Math.min(0.05, (ts - lastTs) / 1000) : 1 / 60
    if (lastTs) frameMs = frameMs * 0.9 + Math.min(50, (ts - lastTs)) * 0.1
    lastTs = ts

    const playing = isPlaying ? isPlaying() : false
    // 每秒重试一次接管 AudioContext，直到成功
    if (!analyserNode && !graphFailed && getAudioEl && ts - lastAttachTry > 1000) {
      lastAttachTry = ts
      ensureGraph(getAudioEl())
    }

    // 弱机兜底：JS 绘制本身吃掉本帧一半以上预算时才隔帧画。
    // 阈值跟着实际刷新率走（165Hz 屏一帧只有 6ms，60Hz 有 16.7ms），
    // 否则高端屏上会误判成弱机、又把帧率砍一半 —— 那正是「不流畅」的来源。
    skipFlip = !skipFlip
    const skip = drawCost > frameMs * 0.5 && skipFlip

    if (!skip) {
      const hasData = sample(dt)
      if (!hasData) simulate(dt)
      const t0 = performance.now()
      draw(dt, playing)
      const cost = performance.now() - t0
      drawCost = drawCost * 0.9 + cost * 0.1

      // 暂停后能量衰减、浪高收敛到静息值就不再重绘（画面已经静止），直到再次播放
      const still = !playing && env < 0.02 && beat < 0.01 && Math.abs(gains[0] - restGain) < 0.012
      if (still) idleFrames += 1
      else idleFrames = 0
      if (idleFrames > 40) {
        rafId = 0
        return
      }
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
      simulate(1 / 60)
      draw(1 / 60, false)
      running = false
      return
    }
    lastTs = 0
    lastAttachTry = 0
    drawCost = 0
    idleFrames = 0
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
    env = 0.22
    bassS = midS = trebleS = 0.2
    bassSlow = 0.2
    beat = 0
    strength = 0.6
    wavePhase = 0
    for (let i = 0; i < LAYERS.length; i++) gains[i] = 0.5
    sizeCache = null
    gcache = null
    idleFrames = 0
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
      lastTs = 0
      idleFrames = 0
      rafId = window.requestAnimationFrame(tick)
    }
  }

  document.addEventListener('visibilitychange', onVisibility)

  watch(active, (on) => (on ? start() : stop()), { immediate: true })
  // 从暂停恢复播放时，tick 可能已经因为「静止」退出了，需要重新拉起来
  watch(
    () => (isPlaying ? isPlaying() : false),
    (playing) => {
      if (playing && running && !rafId) {
        lastTs = 0
        idleFrames = 0
        rafId = window.requestAnimationFrame(tick)
      }
    }
  )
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
