/**
 * 环形音频频谱：在唱片外围画一圈跟随音乐律动的柱状光环。
 *
 * 关于 Web Audio 的两个硬约束（决定了下面的单例写法）：
 * 1. 同一个 HTMLAudioElement 只能被 createMediaElementSource() 接管一次，
 *    第二次调用会抛 InvalidStateError。
 * 2. AudioContext 一旦 close()，被接管的元素就再也接不回音频图，等于永久静音。
 * 所以 AudioContext / source 提到模块级只建一次，组件卸载时只停动画、不拆图。
 *
 * 拿不到频谱数据时（浏览器不支持 Web Audio、接管失败等）不会变成一条死线，
 * 而是退化成一层模拟律动，视觉效果仍然成立。
 */

import { onBeforeUnmount, watch } from 'vue'

/** 圆周上的柱子数；左右镜像后实际只有 HALF 个独立频段 */
const BARS = 96
const HALF = BARS / 2
const FFT_SIZE = 512
/** 暂停时柱子的保底高度 */
const IDLE_LEVEL = 0.09

/** 低→高频段的渐变色（青 → 紫 → 粉），与播放器既有配色一致 */
const STOPS = [
  [125, 211, 252],
  [167, 139, 250],
  [244, 114, 182]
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
    // 关键：AudioContext 处于 suspended 时如果接管元素，音频会被 routing 到暂停的图里，
    // 表现就是「画面正常但音乐突然没声」。所以先唤醒，等它真的 running 再接管，
    // 在此之前退回模拟律动（视觉效果不受影响）。
    if (audioCtx.state !== 'running') {
      audioCtx.resume().catch(() => {})
      return null
    }
    // 先建 analyser 再接管元素：万一接管抛错，也不会把音频图拆坏
    const node = audioCtx.createAnalyser()
    node.fftSize = FFT_SIZE
    node.smoothingTimeConstant = 0.78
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

/** 把 0~1 的位置映射到渐变色，返回 'rgb(r,g,b)'（alpha 交给 globalAlpha） */
function colorAt(t) {
  const p = Math.max(0, Math.min(0.9999, t)) * (STOPS.length - 1)
  const i = Math.floor(p)
  const f = p - i
  const a = STOPS[i]
  const b = STOPS[i + 1]
  return `rgb(${Math.round(a[0] + (b[0] - a[0]) * f)},${Math.round(a[1] + (b[1] - a[1]) * f)},${Math.round(
    a[2] + (b[2] - a[2]) * f
  )})`
}

/** 对数分段：低频给更多柱子，避免整圈都在动高频、低频挤成一根 */
function buildBands(binCount) {
  const out = []
  // 上限收到 128 bin（约 11kHz）：再往上基本只剩噪声，画出来是一圈空齿
  const logMax = Math.log(Math.min(binCount - 1, 48))
  for (let i = 0; i < HALF; i++) {
    const a = Math.floor(Math.exp(((logMax - 0) * i) / HALF))
    const b = Math.ceil(Math.exp((logMax * (i + 1)) / HALF))
    out.push([Math.max(1, a), Math.max(Math.max(1, a) + 1, b)])
  }
  return out
}

/** 把 0~255 的 FFT 幅值映射成 0~1 的视觉值。
 *  用 dB 而不是线性：中高频的幅值往往只有低频的几十分之一，
 *  线性归一化会把它们压到看不见，整圈只剩低音那一小段有柱子。
 *  取 -48dB 作为可视下界，正好覆盖音乐里"能看见的细节"到"满格"的区间。 */
function toLevel(peak) {
  const db = 20 * Math.log10((peak + 1) / 256)
  const v = (db + 48) / 48
  return v < 0 ? 0 : v > 1 ? 1 : v
}

/**
 * @param {object} opts
 * @param {import('vue').Ref<HTMLCanvasElement|null>} opts.canvas 画布
 * @param {import('vue').Ref<HTMLElement|null>} opts.stage 承载 --beat 变量的容器
 * @param {() => boolean} opts.active 是否显示动画（全屏播放器打开）
 * @param {() => HTMLAudioElement|null} opts.getAudioEl 取播放器正在用的 audio 元素
 * @param {() => boolean} [opts.isPlaying] 是否在播放，用于降级模式判断
 */
export function useAudioSpectrum({ canvas, stage, active, getAudioEl, isPlaying }) {
  const COLORS = Array.from({ length: HALF }, (_, i) => colorAt(i / (HALF - 1)))
  // 每根柱子的方向三角函数是固定的，预先算好，绘制时不再调 Math.cos
  const DIRS = Array.from({ length: BARS }, (_, k) => {
    const angle = -Math.PI / 2 + (k / BARS) * Math.PI * 2
    return { cos: Math.cos(angle), sin: Math.sin(angle), band: k < HALF ? k : BARS - 1 - k }
  })

  let rafId = 0
  let running = false
  let ctx2d = null
  let bands = null
  let freqData = null
  let smooth = new Float32Array(HALF)
  let bassAvg = 0.25
  let simulatePhase = 0
  let reduced = false
  let lastBeat = -1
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
    const dpr = Math.min(window.devicePixelRatio || 1, 2)
    const w = Math.round(rect.width * dpr)
    const h = Math.round(rect.height * dpr)
    if (el.width !== w || el.height !== h) {
      el.width = w
      el.height = h
    }
    return { w, h, dpr }
  }

  /** 取一帧频段数据；返回 false 表示这帧没有真实数据、需要走模拟 */
  function sample() {
    const node = analyserNode
    if (!node) return false
    if (!freqData || freqData.length !== node.frequencyBinCount) {
      freqData = new Uint8Array(node.frequencyBinCount)
      bands = buildBands(node.frequencyBinCount)
    }
    node.getByteFrequencyData(freqData)

    for (let i = 0; i < HALF; i++) {
      const [a, b] = bands[i]
      let peak = 0
      for (let j = a; j < b && j < freqData.length; j++) {
        if (freqData[j] > peak) peak = freqData[j]
      }
      // dB 映射已经把弱频段等比放大，这里再给高频一点温和倾斜
      const tilt = 1 + (i / (HALF - 1)) * 0.8
      const v = Math.min(1, toLevel(peak) * tilt)
      // attack 快、release 慢，柱子的下落才有弹性
      smooth[i] = v > smooth[i] ? v : smooth[i] * 0.9
    }
    return true
  }

  /** 没有真实频谱时的兜底律动，按正弦波错相位铺开 */
  function simulate(playing) {
    simulatePhase += playing ? 0.075 : 0
    for (let i = 0; i < HALF; i++) {
      if (!playing) {
        smooth[i] *= 0.9
        continue
      }
      const wave =
        0.42 +
        0.3 * Math.sin(simulatePhase + i * 0.42) +
        0.18 * Math.sin(simulatePhase * 1.7 + i * 0.91)
      const v = Math.max(0.05, Math.min(1, wave))
      smooth[i] = v > smooth[i] ? v : smooth[i] * 0.9
    }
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

    const cx = w / 2
    const cy = h / 2
    // 画布比唱片大 32%（left/top -16%），唱片半径约占画布半径的 0.76
    const radius = Math.min(w, h) / 2
    const inner = radius * 0.78
    const maxLen = radius * 0.22
    const gap = 2 * dpr

    // 唱片边缘的呼吸光晕，随低音鼓点起伏。
    // 低频在整首歌里几乎恒定，直接取值会一直贴在 1 上、看不出鼓点；
    // 改用「比近期平均值高出多少」做脉冲，鼓点才闪得出来。
    const bass = (smooth[0] + smooth[1] + smooth[2] + smooth[3]) / 4
    bassAvg = bassAvg * 0.955 + bass * 0.045
    const beat = Math.max(0, Math.min(1, (bass - bassAvg) * 5 + 0.3))
    if (beat > 0.01) {
      const halo = ctx2d.createRadialGradient(cx, cy, inner, cx, cy, inner + maxLen)
      halo.addColorStop(0, `rgba(125,211,252,${(0.2 * beat).toFixed(3)})`)
      halo.addColorStop(0.55, `rgba(167,139,250,${(0.08 * beat).toFixed(3)})`)
      halo.addColorStop(1, 'rgba(244,114,182,0)')
      ctx2d.save()
      ctx2d.globalCompositeOperation = 'lighter'
      ctx2d.fillStyle = halo
      ctx2d.beginPath()
      ctx2d.arc(cx, cy, inner + maxLen, 0, Math.PI * 2)
      ctx2d.fill()
      ctx2d.restore()
    }

    ctx2d.save()
    ctx2d.globalCompositeOperation = 'lighter'
    ctx2d.lineCap = 'round'
    ctx2d.lineWidth = Math.max(1.5, 2.1 * dpr)
    for (let k = 0; k < BARS; k++) {
      const { cos, sin, band } = DIRS[k]
      // 暂停时保留一圈很短的待机齿，避免光环突然整圈消失
      const v = playing ? smooth[band] : Math.max(smooth[band], IDLE_LEVEL)
      if (v <= 0.012) continue
      const len = maxLen * (0.08 + v * 0.92)
      ctx2d.globalAlpha = 0.22 + v * 0.78
      ctx2d.strokeStyle = COLORS[band]
      ctx2d.beginPath()
      ctx2d.moveTo(cx + cos * (inner + gap), cy + sin * (inner + gap))
      ctx2d.lineTo(cx + cos * (inner + gap + len), cy + sin * (inner + gap + len))
      ctx2d.stroke()
    }
    ctx2d.restore()

    // 把低音能量交给 CSS，让唱片与光环一起轻微起伏
    const stageEl = stage.value
    if (stageEl) {
      const rounded = Math.round(beat * 100) / 100
      if (rounded !== lastBeat) {
        lastBeat = rounded
        stageEl.style.setProperty('--beat', String(rounded))
      }
    }
  }

  function tick() {
    if (!running) return
    const playing = isPlaying ? isPlaying() : false
    // 首次进入时 AudioContext 可能还没跑起来，每 30 帧重试一次接管
    if (!analyserNode && !graphFailed && getAudioEl && (frame % 30 === 0)) {
      ensureGraph(getAudioEl())
    }
    frame += 1
    const hasData = sample()
    if (!hasData) simulate(playing)
    draw(playing)
    rafId = window.requestAnimationFrame(tick)
  }

  function start() {
    if (running) return
    if (!canvas.value) return
    reduced = readReducedMotion()
    ensureGraph(getAudioEl ? getAudioEl() : null)
    running = true
    if (reduced) {
      // 尊重系统的「减少动态效果」：只出一帧静态光环
      simulate(false)
      draw(false)
      running = false
      return
    }
    rafId = window.requestAnimationFrame(tick)
  }

  function stop() {
    running = false
    if (rafId) {
      window.cancelAnimationFrame(rafId)
      rafId = 0
    }
    smooth = new Float32Array(HALF)
    bassAvg = 0.25
    lastBeat = -1
    const el = canvas.value
    const c = el && el.getContext('2d')
    if (c) c.clearRect(0, 0, el.width, el.height)
    if (stage.value) stage.value.style.setProperty('--beat', '0')
  }

  /** 页面切回来时 AudioContext 可能被系统挂起，需要主动唤醒，否则音乐不动 */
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
    if (active()) start()
  })

  onBeforeUnmount(() => {
    document.removeEventListener('visibilitychange', onVisibility)
    stop()
    // 刻意不 close audioCtx：close 之后这个 audio 元素就再也接不回音频图了
  })

  return { resume }
}
