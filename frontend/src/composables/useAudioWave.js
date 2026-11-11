/**
 * 背景音频波浪：把音乐本身的「音高 + 频段能量」画成会滚动的波浪。
 *
 * 为什么不用正弦叠加（上一版的写法）：
 * 正弦波是固定周期的，无论怎么调相位、增益，横向形状永远是同一串波峰在平移，
 * 看起来就是「重复的」，跟音乐没有一一对应的关系。这一版改成**时间序列**：
 * 每 1/40 秒把当前音乐状态写进环形缓冲区，画布横向 = 过去 6 秒的时间轴，
 * 于是波形是这首曲子真实走过来的轮廓——每一帧都不同，也不可能重复。
 *
 * 音调怎么影响画面（用户要的「根据音调高低来变」）：
 * - 谱质心（音调高低）→ **整条波带的基准高度**上抬/下沉，音调越高越往上、颜色越偏粉；
 * - 谱质心同时影响波峰锐度：高音时波峰更尖、低音时更宽圆；
 * - 低 / 中 / 高频分别喂给三层，三层的时间窗与平滑度不同 → 大浪、中浪、细浪；
 * - 低频起音（鼓点）给一个衰减脉冲，浪尖会跟着「顶一下」。
 *
 * 流畅性（改之前务必看懂，这是前几版被反复说「卡顿」的根因）：
 * - **必须跟着 rAF 跑满**。这台机器刷新率约 160Hz（帧间隔 6.2ms），
 *   全屏其他元素都是满帧，只有波浪节流到 30fps 时，一眼就能看出顿挫；
 * - **一切按 dt（秒）推进**，相位、包络、回落都不按帧数算；
 * - **滚动要用小数插值**：缓冲区 40Hz 写入，若直接按整点绘制，
 *   曲线会每 25ms 跳一格、中间 24ms 静止，看起来是「一顿一顿的抖」。
 *   这里用 writeAccum/step 作为亚样本偏移并线性插值，画面上是连续平移；
 * - 所有驱动量都过指数平滑（approach），避免浪高在相邻帧之间突跳。
 *
 * Web Audio 的硬约束：同一个 HTMLAudioElement 只能 createMediaElementSource 一次，
 * AudioContext close() 之后该元素再也接不回音频图，所以模块级单例、永不 close。
 */

import { onBeforeUnmount, watch } from 'vue'

const BANDS = 64
const FFT_SIZE = 1024
/** 波形写入频率：40Hz。高于刷新率的采样没意义，低于 30Hz 曲线会硌手 */
const SAMPLE_HZ = 40
/** 环缓冲长度：40 × 6 = 6 秒的时间窗 */
const HISTORY = 240

/** 青 → 紫 → 粉，与播放器既有配色一致 */
const STOPS = [
  [125, 211, 252],
  [167, 139, 250],
  [244, 114, 182]
]

/**
 * 三层波浪。base 是基准高度（占画布高度），amp 是浪高比例；
 * drive 决定吃哪个频段，beat 是鼓点加成；
 * count 是波数（音调会在此基础上再放大），span 是该层显示的时间窗（样本数）。
 * 三层时间窗不同 → 包络曲线不同步，峰高模式自然错开，不会像三条复制粘贴的带子。
 */
const LAYERS = [
  { base: 0.67, amp: 0.16, color: [125, 211, 252], alpha: 0.24, drive: 'bass', beat: 0.32, count: 2.0, span: 96, phase: 0 },
  { base: 0.78, amp: 0.12, color: [167, 139, 250], alpha: 0.21, drive: 'mid', beat: 0.26, count: 2.6, span: 120, phase: 0.85 },
  { base: 0.88, amp: 0.09, color: [244, 114, 182], alpha: 0.18, drive: 'treble', beat: 0.16, count: 3.2, span: 150, phase: 1.7 }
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
    // AudioContext suspended 时接管元素会把声音 route 进暂停的图里，
    // 表现就是「画面正常但音乐突然没声」。先唤醒，等 running 再接管。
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
 * 用 1-exp(-dt*k) 而不是固定系数，帧率变化时手感完全一致。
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

  let simulatePhase = 0
  /** 波形自身的滚动相位（按秒推进，帧率变化不影响速度） */
  let wavePhase = 0
  /** 谱质心 0~1（已平滑），0.5 为「中等音调」 */
  let pitch = 0.5
  let reduced = false

  /** 三个频段的能量（都已平滑，直接用于写入历史，不要再拿原始值） */
  let bassS = 0.15
  let midS = 0.15
  let trebleS = 0.15
  /** 总能量包络 */
  let env = 0.2
  /** 鼓点脉冲 0~1，起音后按秒衰减 */
  let beat = 0
  /** 低频慢速均值，用来做起音检测 */
  let bassSlow = 0.15

  /** 三层各自的时间序列（环形缓冲，共用 head） */
  const history = [new Float32Array(HISTORY), new Float32Array(HISTORY), new Float32Array(HISTORY)]
  /** 音高自己的时间序列，用于顶部那条细线 */
  const pitchHist = new Float32Array(HISTORY)
  for (let i = 0; i < HISTORY; i++) {
    for (let j = 0; j < LAYERS.length; j++) history[j][i] = 0.14
    pitchHist[i] = 0.5
  }
  let head = 0
  /** 距离下一次写入的累计时间，同时充当亚样本偏移（滚动插值） */
  let writeAccum = 0

  /** 整体亮度，平滑 */
  let strength = 0.6

  let lastTs = 0
  let lastAttachTry = 0
  let sizeCache = null
  /** 缓存渐变：只在画布尺寸变化时重建 */
  let gcache = null
  /** 曲线点缓冲，避免每帧分配对象数组 */
  let buf = new Float32Array(640)
  /** draw 的 JS 耗时滑动均值（不含 GPU 光栅化），用于弱机自动隔帧 */
  let drawCost = 0
  /** 最近观察到的帧间隔均值，用来判断这一帧还剩多少预算 */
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
      // 上升立刻、回落按秒：乘固定系数会让高刷屏回落更快
      smooth[i] = v > smooth[i] ? v : approach(smooth[i], v, dt, 2.2)
    }
    return true
  }

  /** 无真实频谱时的兜底律动：多个不整除的频率叠加，不会出现明显重复周期 */
  function simulate(dt) {
    simulatePhase += dt
    const t = simulatePhase
    for (let i = 0; i < BANDS; i++) {
      const v =
        0.4 +
        0.2 * Math.sin(t * 1.31 + i * 0.19) +
        0.12 * Math.sin(t * 2.17 - i * 0.41) +
        0.07 * Math.sin(t * 3.73 + i * 0.07)
      const level = Math.max(0.05, Math.min(1, v))
      smooth[i] = level > smooth[i] ? level : approach(smooth[i], level, dt, 6)
    }
  }

  /** 把当前三频段能量写进时间序列；每 SAMPLE_HZ 写一次，与帧率无关 */
  function pushHistory(dt, playing) {
    const step = 1 / SAMPLE_HZ
    writeAccum += dt
    // dt 异常大（切后台回来）时最多补 3 个样本，避免一次性写爆
    let guard = 0
    while (writeAccum >= step && guard < 3) {
      writeAccum -= step
      guard += 1
      head = (head + 1) % HISTORY
      for (let i = 0; i < LAYERS.length; i++) {
        const L = LAYERS[i]
        const drive = L.drive === 'bass' ? bassS : L.drive === 'mid' ? midS : trebleS
        // 归一化到满幅：原始频段能量常年只在 0.05~0.45 之间晃，
        // 不拉伸的话浪高差异只有几十像素，看起来就是「没在变」。
        const norm = Math.max(0, Math.min(1, (drive - 0.04) / 0.34))
        // 暂停时给安静的静息值而不是 0：波浪会缓缓沉下去，但不会塌成死直线
        const v = playing ? 0.05 + norm + beat * L.beat : 0.12
        history[i][head] = Math.max(0.02, Math.min(1.35, v))
      }
      pitchHist[head] = pitch
    }
    if (guard >= 3) writeAccum = 0
  }

  /** 读时间序列：back = 距离最新样本多少个样本（可为小数，做线性插值） */
  function readHist(arr, back) {
    const i0 = back | 0
    const f = back - i0
    const a = (head - i0 + HISTORY * 2) % HISTORY
    const b = (head - i0 - 1 + HISTORY * 2) % HISTORY
    const va = arr[a]
    const vb = arr[b]
    return va + (vb - va) * f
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
      const top = h * layer.base - h * layer.amp * 2.2
      // 填充只到基线下方 0.1h：形成淡淡的光带，而不是一直糊到画面底部的色块
      const bottom = h * layer.base + h * 0.1
      const f = ctx.createLinearGradient(0, top, 0, bottom)
      f.addColorStop(0, rgba(c, layer.alpha))
      f.addColorStop(0.55, rgba(c, layer.alpha * 0.32))
      f.addColorStop(1, rgba(c, 0))
      fills.push(f)

      const s = ctx.createLinearGradient(0, 0, w, 0)
      s.addColorStop(0, rgba(c, 0))
      s.addColorStop(0.16, rgba(c, 0.5))
      s.addColorStop(0.5, rgba(c, 0.62))
      s.addColorStop(0.84, rgba(c, 0.5))
      s.addColorStop(1, rgba(c, 0))
      strokes.push(s)
    }
    gcache = { w, h, fills, strokes }
    return gcache
  }

  function drawLayer(ctx, layer, index, w, h, dpr) {
    const arr = history[index]
    const span = layer.span
    const step = 1 / SAMPLE_HZ
    // 亚样本偏移：40Hz 写入 / 屏幕刷新率绘制，靠它把「跳一格」变成连续平移
    const frac = Math.min(0.999, writeAccum / step)
    // 音调高低 → 整条波带上下移动（用户要的「按音调变」，只改颜色是看不出来的）
    const lift = (pitch - 0.5) * h * 0.22
    const baseY = h * layer.base - lift
    // 音调越高 → 波峰越密（0.8~1.5 倍），这是「音高」最直观的视觉映射
    const count = layer.count * (0.8 + pitch * 0.7)
    // 音调越高 → 浪也更高一点
    const amp = h * layer.amp * (0.65 + pitch * 0.7)

    const px = w / (span - 1)
    ensureBuf(span)

    for (let i = 0; i < span; i++) {
      const back = span - 1 - i + frac
      // 真实音乐能量包络：让每个波峰的峰高来自那一刻的音乐，而不是一律等高
      const e = readHist(arr, back)
      const t = i / (span - 1)
      // 基波 + 一个很轻的倍频：倍频让波峰不是标准正弦那么呆，
      // 系数放大到 0.22 会叠出尖顶山峰，0.14 刚好保留一点「水感」
      const wave =
        Math.sin(t * count * Math.PI * 2 + wavePhase + layer.phase) +
        0.14 * Math.sin(t * count * 2 * Math.PI * 2 - wavePhase * 0.7 + layer.phase * 0.6)
      // 两端收口，避免曲线在画布左右边缘被硬切
      const envelope = Math.pow(Math.sin(Math.PI * t), 0.5)
      buf[i * 2] = i * px
      buf[i * 2 + 1] = baseY - amp * e * (0.5 + 0.5 * wave) * envelope
    }

    const g = ensureGradients(ctx, w, h)
    ctx.save()
    ctx.globalCompositeOperation = 'lighter'

    traceCurve(ctx, span, true, w, h)
    ctx.globalAlpha = Math.min(1, strength)
    ctx.fillStyle = g.fills[index]
    ctx.fill()

    traceCurve(ctx, span, false, w, h)
    ctx.strokeStyle = g.strokes[index]
    // 粗线低透明度当光晕，省掉每帧开销很大的 shadowBlur
    ctx.lineWidth = 5 * dpr
    ctx.globalAlpha = 0.12 * strength
    ctx.stroke()
    ctx.lineWidth = 1.3 * dpr
    ctx.globalAlpha = Math.min(1, strength)
    ctx.stroke()
    ctx.restore()
  }

  /** 顶部细音高线：直接画音高的历史轨迹，音调越高越往上、颜色越偏粉 */
  function drawPitchLine(ctx, w, h, dpr) {
    const step = 1 / SAMPLE_HZ
    const frac = Math.min(0.999, writeAccum / step)
    // 只取最近 4 秒：太长的话音高轨迹被压平，看不出起伏
    const span = 160
    const px = w / (span - 1)
    const baseY = h * 0.33
    const amp = h * 0.12
    ensureBuf(span)

    for (let i = 0; i < span; i++) {
      const back = span - 1 - i + frac
      const p = readHist(pitchHist, back)
      buf[i * 2] = i * px
      // 0.5 是中线，音调高往上、低往下
      buf[i * 2 + 1] = baseY - (p - 0.5) * 2 * amp
    }

    const c = colorAt(pitch * 0.9)
    const stroke = ctx.createLinearGradient(0, 0, w, 0)
    stroke.addColorStop(0, rgba(c, 0))
    stroke.addColorStop(0.2, rgba(c, 0.32))
    stroke.addColorStop(0.5, rgba(c, 0.5))
    stroke.addColorStop(0.8, rgba(c, 0.32))
    stroke.addColorStop(1, rgba(c, 0))

    ctx.save()
    ctx.globalCompositeOperation = 'lighter'
    traceCurve(ctx, span, false, w, h)
    ctx.strokeStyle = stroke
    ctx.lineWidth = 1.1 * dpr
    ctx.globalAlpha = Math.min(1, 0.42 + strength * 0.45 + beat * 0.2)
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
      const v = smooth[i]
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

    // 暂停时 analyser 会一直返回最后一帧频谱（不是 0），照用会让波浪满速空转。
    // 喂 0 让它自然沉静下来，再停止重绘。
    const inBass = playing ? bass : 0
    const inMid = playing ? mid : 0
    const inTreble = playing ? treble : 0
    const inEnergy = playing ? energy : 0

    // 起音检测：低频比「慢均值」高出多少。只用来点亮一个按秒衰减的脉冲，
    // 直接拿差值当增益的话，相邻帧能跳好几个档，画面就是抽搐而不是起伏。
    bassSlow = approach(bassSlow, inBass, dt, 1.6)
    const onset = inBass - bassSlow
    if (playing && onset > 0.05) beat = Math.min(1, beat + onset * 3)
    beat = approach(beat, 0, dt, 5)

    // 三频段各自平滑：起音快、回落慢，浪才会「涌上来」而不是瞬间换高度
    bassS = energyApproach(bassS, inBass, dt)
    midS = energyApproach(midS, inMid, dt)
    trebleS = energyApproach(trebleS, inTreble, dt)
    env = energyApproach(env, inEnergy, dt)

    // 谱质心归一到 0~1 的「音调感」：原始值常年集中在 0.1~0.3，
    // 不拉伸的话整条波带只上下浮动十几像素，等于没变
    const centroid = sum > 0 ? weighted / sum / (BANDS - 1) : 0.15
    const p = Math.max(0, Math.min(1, (centroid - 0.04) / 0.2))
    pitch = approach(pitch, p, dt, 2.2)

    strength = approach(strength, Math.min(1.05, 0.36 + env * 0.85 + beat * 0.2), dt, 3)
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

    updateLevels(dt, playing)
    pushHistory(dt, playing)

    // 波形自身缓慢翻滚：与时间窗滚动叠加，看起来是「波在走」而不是整幅图平移
    if (playing) wavePhase += dt * (0.9 + env * 1.8)

    for (let i = 0; i < LAYERS.length; i++) {
      drawLayer(ctx2d, LAYERS[i], i, w, h, dpr)
    }
    drawPitchLine(ctx2d, w, h, dpr)
  }

  function tick(ts) {
    if (!running) return
    // dt 夹到 50ms：切后台回来或卡住时不要让时间轴一次跳很远
    const dt = lastTs ? Math.min(0.05, (ts - lastTs) / 1000) : 1 / 60
    if (lastTs) frameMs = frameMs * 0.9 + Math.min(50, ts - lastTs) * 0.1
    lastTs = ts

    const playing = isPlaying ? isPlaying() : false
    // 每秒重试一次接管 AudioContext，直到成功
    if (!analyserNode && !graphFailed && getAudioEl && ts - lastAttachTry > 1000) {
      lastAttachTry = ts
      ensureGraph(getAudioEl())
    }

    // 弱机兜底：JS 绘制本身吃掉本帧一半以上预算时才隔帧画。
    // 阈值跟着实际刷新率走（165Hz 一帧只有 6ms，60Hz 有 16.7ms），
    // 写死 7ms 会在高刷屏上误判成弱机、又把帧率砍一半。
    skipFlip = !skipFlip
    const skip = drawCost > frameMs * 0.5 && skipFlip

    if (!skip) {
      const hasData = sample(dt)
      if (!hasData) simulate(dt)
      const t0 = performance.now()
      draw(dt, playing)
      const cost = performance.now() - t0
      drawCost = drawCost * 0.9 + cost * 0.1

      // 暂停后能量衰减、时间序列也写满静息值就不再重绘（画面已经静止）
      const still = !playing && env < 0.02 && beat < 0.01 && Math.abs(bassS) < 0.02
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
    pitch = 0.5
    env = 0.2
    bassS = midS = trebleS = 0.15
    bassSlow = 0.15
    beat = 0
    strength = 0.6
    wavePhase = 0
    writeAccum = 0
    for (let i = 0; i < HISTORY; i++) {
      for (let j = 0; j < LAYERS.length; j++) history[j][i] = 0.14
      pitchHist[i] = 0.5
    }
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
