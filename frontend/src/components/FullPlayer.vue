<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { usePlayerStore } from '@/stores/player'
import { useLibraryStore } from '@/stores/library'
import { useUiStore } from '@/stores/ui'
import { useToastStore } from '@/stores/toast'
import { activeLyricIndex } from '@/utils/lrc'
import { formatTime, formatCount } from '@/utils/format'
import { formatFileSize } from '@/utils/localMusic'
import { useAudioWave } from '@/composables/useAudioWave'
import AppIcon from './AppIcon.vue'

const player = usePlayerStore()
const library = useLibraryStore()
const ui = useUiStore()
const toast = useToastStore()
const router = useRouter()
const route = useRoute()

const lyricRef = ref(null)
const barRef = ref(null)
const sleepOpen = ref(false)
const waveRef = ref(null)

// 背景波浪：铺满全屏、压在内容之下，只在全屏播放器打开时跑动画，关闭即停
const { resume: resumeAudioCtx } = useAudioWave({
  canvas: waveRef,
  active: () => player.fullscreen,
  getAudioEl: () => player.ensureAudio(),
  isPlaying: () => player.playing
})

watch(
  () => player.playing,
  (on) => {
    // 接管音频图后，部分浏览器会挂起 AudioContext，重新播放时必须唤醒
    if (on) resumeAudioCtx()
  }
)

const song = computed(() => player.current)
/** 本地导入歌曲：不显示收藏 / 添加到歌单 / 论坛入口，无歌词 */
const isLocal = computed(() => Boolean(song.value?.isLocal))
const favorited = computed(() => (song.value && !isLocal.value ? library.isFavorite(song.value.id) : false))
const activeIndex = computed(() => activeLyricIndex(player.lyric, player.currentTime))
const modeIcon = computed(() =>
  player.playMode === 'single' ? 'repeat-one' : player.playMode === 'shuffle' ? 'shuffle' : 'repeat'
)
const sleepLabel = computed(() => {
  if (!player.sleepRemaining) return ''
  const m = Math.floor(player.sleepRemaining / 60)
  const s = player.sleepRemaining % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
})

function scrollToActive() {
  const container = lyricRef.value
  if (!container) return
  const el = container.querySelector(`[data-line="${activeIndex.value}"]`)
  if (!el) return
  // 不能用 el.offsetTop：它的参照系是最近的定位祖先（这里是 .fp-lyric），
  // 会把「歌词」标题区的高度也算进来，导致每次滚动都多偏一段、开头几行被滚出视野。
  // 用两个矩形相减得到元素相对滚动容器的真实位置。
  const containerRect = container.getBoundingClientRect()
  const elRect = el.getBoundingClientRect()
  const offsetInContainer = elRect.top - containerRect.top + container.scrollTop
  const target = offsetInContainer - container.clientHeight / 2 + el.clientHeight / 2
  container.scrollTo({ top: Math.max(0, target), behavior: 'smooth' })
}

watch(activeIndex, () => {
  if (player.fullscreen && player.playing) scrollToActive()
})

watch(
  () => player.fullscreen,
  async (open) => {
    if (open) {
      await nextTick()
      scrollToActive()
    }
  }
)

function seek(event) {
  const rect = barRef.value.getBoundingClientRect()
  player.seekByRatio((event.clientX - rect.left) / rect.width)
}

function toggleFavorite() {
  if (!song.value || isLocal.value) return
  if (!localStorage.getItem('fantasy_token')) {
    toast.info('登录后才能收藏喜欢的音乐')
    player.closeFull()
    router.push({ name: 'login', query: { redirect: router.currentRoute.value.fullPath } })
    return
  }
  library.toggleFavorite(song.value)
}

function addToPlaylist() {
  if (!song.value || isLocal.value) return
  if (!localStorage.getItem('fantasy_token')) {
    toast.info('登录后才能添加到歌单')
    return
  }
  ui.openAddToPlaylist(song.value)
}

/** 进入歌曲论坛：本地歌曲没有论坛，仅平台歌曲可用 */
async function openForum() {
  if (!song.value || isLocal.value) return
  const songId = song.value.id
  // 收起可能挡住页面的浮层，再关闭全屏播放器
  player.showQueue = false
  sleepOpen.value = false
  player.closeFull()
  // 已经在这首歌的论坛页：router.push 同路由会被当作重复导航静默忽略，
  // 这里显式给出反馈（回到帖子上方 + 提示），避免用户以为按钮没反应
  if (route.name === 'song-forum' && Number(route.params.id) === Number(songId)) {
    window.scrollTo({ top: 0, behavior: 'smooth' })
    toast.info(`你已经在《${song.value.title}》的歌曲论坛`)
    return
  }
  try {
    await router.push(`/song/${songId}`)
  } catch (e) {
    // 导航失败不能静默：至少给出反馈，避免用户以为按钮没反应
    toast.error(e?.message || '打开歌曲论坛失败，请稍后重试')
  }
}

function setSleep(minutes) {
  player.setSleep(minutes)
  sleepOpen.value = false
  toast.info(minutes > 0 ? `将在 ${minutes} 分钟后暂停播放` : '已取消定时关闭')
}

function close() {
  player.closeFull()
}

function onKeydown(event) {
  if (!player.fullscreen) return
  const tag = event.target?.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA') return
  if (event.code === 'Space') {
    event.preventDefault()
    player.toggle()
  } else if (event.code === 'Escape') {
    close()
  } else if (event.code === 'ArrowRight') {
    player.seek(player.currentTime + 5)
  } else if (event.code === 'ArrowLeft') {
    player.seek(player.currentTime - 5)
  }
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  document.body.style.overflow = ''
})
</script>

<template>
  <div v-if="song" class="full-player">
    <div class="fp-backdrop" :style="{ backgroundImage: `url(${song.coverUrl})` }" />
    <div class="fp-veil" />
    <div class="fp-glow glow-1" />
    <div class="fp-glow glow-2" />
    <canvas ref="waveRef" class="fp-wave" aria-hidden="true" />

    <header class="fp-header">
      <button class="fp-icon" title="收起播放器" @click="close">
        <AppIcon name="collapse" :size="19" />
      </button>
      <div class="fp-header-title">
        <span>正在播放</span>
        <em>FANTASY MUSIC</em>
      </div>
      <div class="fp-header-actions">
        <button v-if="!isLocal" class="fp-icon" title="歌曲论坛" @click.stop="openForum">
          <AppIcon name="message" :size="19" />
        </button>
        <button
          class="fp-icon"
          :class="{ active: player.showQueue }"
          title="播放队列"
          @click="player.showQueue = !player.showQueue"
        >
          <AppIcon name="queue" :size="19" />
        </button>
        <button class="fp-icon" title="关闭" @click="close">
          <AppIcon name="close" :size="18" />
        </button>
      </div>
    </header>

    <div class="fp-body">
      <section class="fp-left">
        <div class="disc-stage">
          <div class="disc-ring" :class="{ spinning: player.playing }" />
          <div class="disc" :class="{ spinning: player.playing }">
            <img :src="song.coverUrl" :alt="song.title" />
            <span class="disc-hole" />
          </div>
          <div class="disc-shadow" />
        </div>

        <div class="fp-info">
          <h1>{{ song.title }}</h1>
          <div class="fp-sub">
            <template v-if="isLocal">
              <span class="fp-artist-plain">{{ song.artistName }}</span>
              <span class="dot">·</span>
              <span>本地文件</span>
            </template>
            <template v-else>
              <router-link :to="`/artist/${song.artistId}`" @click="close">{{ song.artistName }}</router-link>
              <span class="dot">·</span>
              <span>{{ song.albumName }}</span>
              <span class="dot">·</span>
              <span>{{ song.releaseDate?.slice(0, 4) }}</span>
            </template>
          </div>
          <div class="fp-tags">
            <template v-if="isLocal">
              <span class="chip tiny fp-local-chip">本地导入</span>
              <span class="fp-plays">{{ formatFileSize(song.size) }}</span>
            </template>
            <template v-else>
              <span v-for="tag in song.tags" :key="tag" class="chip tiny">{{ tag }}</span>
              <span class="fp-plays">{{ formatCount(song.playCount) }} 次播放</span>
            </template>
          </div>
          <div class="fp-ops">
            <template v-if="!isLocal">
              <button class="fp-op" :class="{ liked: favorited }" @click.stop="toggleFavorite">
                <AppIcon :name="favorited ? 'heart-filled' : 'heart'" :size="18" />
                {{ favorited ? '已收藏' : '收藏' }}
              </button>
              <button class="fp-op" @click.stop="addToPlaylist">
                <AppIcon name="plus" :size="18" /> 添加到歌单
              </button>
              <button class="fp-op" @click.stop="openForum">
                <AppIcon name="message" :size="18" /> 歌曲论坛
              </button>
            </template>
            <span v-else class="fp-local-note">
              <AppIcon name="disc" :size="16" /> 本地导入 · 仅保存在本机
            </span>
          </div>
        </div>
      </section>

      <section class="fp-lyric glass">
        <div class="lyric-head">
          <h3>歌词</h3>
          <span v-if="player.lyricLoading" class="faint">加载中…</span>
        </div>
        <div v-if="player.lyric.length" ref="lyricRef" class="lyric-scroll" :class="{ paused: !player.playing }">
          <div class="lyric-spacer" />
          <p
            v-for="(line, index) in player.lyric"
            :key="index"
            :data-line="index"
            class="lyric-line"
            :class="{ active: index === activeIndex, passed: index < activeIndex }"
            @click="player.seek(line.time)"
          >
            {{ line.text }}
          </p>
          <div class="lyric-spacer" />
        </div>
        <div v-else class="lyric-empty">
          <AppIcon name="music" :size="28" />
          <p>{{ isLocal ? '本地歌曲暂无歌词' : song.genre === '轻音乐' ? '纯音乐，请闭上眼聆听' : '这首歌暂无歌词，请欣赏旋律' }}</p>
        </div>
      </section>
    </div>

    <footer class="fp-footer">
      <div class="fp-progress">
        <span class="time">{{ formatTime(player.currentTime) }}</span>
        <div ref="barRef" class="fp-bar" @click="seek">
          <div class="fp-bar-track">
            <div class="fp-bar-fill" :style="{ width: player.progress * 100 + '%' }" />
          </div>
          <span class="fp-bar-thumb" :style="{ left: player.progress * 100 + '%' }" />
        </div>
        <span class="time">{{ formatTime(player.duration) }}</span>
      </div>

      <div class="fp-controls">
        <button class="fp-side" :title="player.playMode === 'loop' ? '列表循环' : player.playMode === 'single' ? '单曲循环' : '随机播放'" @click="player.togglePlayMode()">
          <AppIcon :name="modeIcon" :size="19" />
        </button>
        <button class="fp-prev" title="上一首" @click="player.prev()">
          <AppIcon name="prev" :size="24" />
        </button>
        <button class="fp-play" :title="player.playing ? '暂停' : '播放'" @click="player.toggle()">
          <AppIcon :name="player.playing ? 'pause' : 'play'" :size="28" filled />
        </button>
        <button class="fp-next" title="下一首" @click="player.next()">
          <AppIcon name="next" :size="24" />
        </button>
        <div class="sleep-wrap">
          <button class="fp-side" :class="{ active: player.sleepActive }" title="定时关闭" @click.stop="sleepOpen = !sleepOpen">
            <AppIcon name="clock" :size="19" />
            <span v-if="player.sleepActive" class="sleep-badge">{{ sleepLabel }}</span>
          </button>
          <transition name="drop">
            <div v-if="sleepOpen" class="sleep-menu glass" @click.stop>
              <p class="sleep-title">定时关闭</p>
              <button v-for="m in [15, 30, 60]" :key="m" class="sleep-item" @click="setSleep(m)">{{ m }} 分钟后暂停</button>
              <button class="sleep-item" :disabled="!player.sleepActive" @click="setSleep(0)">取消定时</button>
            </div>
          </transition>
        </div>
      </div>

      <div class="fp-volume">
        <button class="fp-icon small" @click="player.toggleMute()">
          <AppIcon :name="player.muted || player.volume === 0 ? 'volume-mute' : 'volume'" :size="17" />
        </button>
        <input
          class="volume"
          type="range"
          min="0"
          max="1"
          step="0.01"
          :value="player.volume"
          @input="player.setVolume($event.target.value)"
        />
      </div>
    </footer>

    <transition name="queue">
      <aside v-if="player.showQueue" class="queue-panel glass">
        <header class="queue-head">
          <div>
            <h3>播放队列</h3>
            <p>{{ player.queue.length }} 首歌曲</p>
          </div>
          <button class="fp-icon small" @click="player.showQueue = false">
            <AppIcon name="close" :size="16" />
          </button>
        </header>
        <div class="queue-list">
          <button
            v-for="(item, index) in player.queue"
            :key="item.id + '-' + index"
            class="queue-row"
            :class="{ active: index === player.currentIndex }"
            @click="player.playQueue(player.queue, index)"
          >
            <span class="queue-index">{{ index === player.currentIndex ? '▮▮' : String(index + 1).padStart(2, '0') }}</span>
            <span class="queue-meta">
              <strong>{{ item.title }}</strong>
              <em>{{ item.artistName }}</em>
            </span>
            <span class="queue-time">{{ formatTime(item.duration) }}</span>
          </button>
        </div>
      </aside>
    </transition>
  </div>
</template>

<style scoped>
.full-player {
  position: fixed;
  inset: 0;
  z-index: 200;
  overflow: hidden;
  background: #05060d;
  display: flex;
  flex-direction: column;
  animation: fadeIn 0.35s var(--ease);
}

.fp-backdrop {
  position: absolute;
  inset: -8%;
  background-size: cover;
  background-position: center;
  /* 静态层，只在首次绘制时算一次模糊；范围收小一点，纹理显存也跟着降 */
  filter: blur(68px) saturate(150%) brightness(0.55);
  transform: scale(1.1);
  opacity: 0.75;
  z-index: 0;
}

.fp-veil {
  position: absolute;
  inset: 0;
  z-index: 1;
  background:
    radial-gradient(1200px 700px at 50% -10%, rgba(90, 110, 200, 0.28), transparent 60%),
    linear-gradient(180deg, rgba(5, 6, 13, 0.55), rgba(5, 6, 13, 0.92) 65%, #05060d);
}

/* 两团氛围光：用径向渐变做出柔边，**不要用 filter: blur()**。
   pulseGlow 会改变 transform: scale —— 对一个带 80px 模糊滤镜的元素做缩放，
   浏览器每帧都得按新尺寸重算一次模糊，这是全屏页最典型的掉帧来源。
   径向渐变本身就是柔的，缩放只走合成线程，开销可以忽略。 */
.fp-glow {
  position: absolute;
  border-radius: 50%;
  z-index: 1;
  opacity: 0.45;
  pointer-events: none;
  will-change: transform, opacity;
}

.glow-1 {
  width: 620px;
  height: 620px;
  left: 2%;
  top: 8%;
  background: radial-gradient(circle at 50% 50%, rgba(125, 211, 252, 0.34), rgba(125, 211, 252, 0.1) 46%, transparent 70%);
  animation: pulseGlow 9s ease-in-out infinite;
}

.glow-2 {
  width: 660px;
  height: 660px;
  right: 0%;
  bottom: -4%;
  background: radial-gradient(circle at 50% 50%, rgba(244, 114, 182, 0.26), rgba(244, 114, 182, 0.07) 46%, transparent 70%);
  animation: pulseGlow 11s ease-in-out infinite reverse;
}

/* 音频波浪画布：整屏背景层，在暗色遮罩之上、所有交互内容之下。
   canvas 是替换元素，绝对定位只写 inset 不会自动拉伸，width/height 必须显式给。 */
.fp-wave {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  z-index: 2;
  pointer-events: none;
  /* 背景氛围层，压低透明度，避免色带抢过唱片、歌词和底部控件 */
  opacity: 0.72;
}

.fp-header {
  position: relative;
  z-index: 3;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20px 32px;
}

.fp-icon {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--line);
  transition: all 0.2s;
}

.fp-icon:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.12);
}

.fp-icon.active {
  color: var(--cyan);
  border-color: rgba(125, 211, 252, 0.4);
  background: rgba(125, 211, 252, 0.1);
}

.fp-icon.small {
  width: 32px;
  height: 32px;
}

.fp-header-title {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  font-size: 13px;
  letter-spacing: 0.1em;
  color: var(--text-dim);
}

.fp-header-title em {
  font-style: normal;
  font-size: 9px;
  letter-spacing: 0.35em;
  color: var(--text-faint);
}

.fp-header-actions {
  display: flex;
  gap: 10px;
}

.fp-body {
  position: relative;
  z-index: 3;
  flex: 1;
  display: grid;
  grid-template-columns: minmax(320px, 480px) minmax(360px, 1fr);
  gap: 64px;
  align-items: center;
  padding: 0 8vw;
  min-height: 0;
}

.fp-left {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 34px;
}

.disc-stage {
  position: relative;
  width: min(34vw, 380px);
  aspect-ratio: 1;
  display: grid;
  place-items: center;
}

.disc-ring {
  position: absolute;
  inset: -6%;
  z-index: 0;
  border-radius: 50%;
  background: conic-gradient(from 0deg, rgba(125, 211, 252, 0.5), rgba(167, 139, 250, 0.1), rgba(244, 114, 182, 0.45), rgba(125, 211, 252, 0.5));
  /* 用径向遮罩把外沿和中心都淡掉，替代 blur(22px)：
     模糊滤镜 + 旋转动画会让浏览器每帧重算模糊，这里只有纯 transform 旋转 */
  -webkit-mask-image: radial-gradient(circle at 50% 50%, transparent 40%, #000 56%, #000 88%, transparent 100%);
  mask-image: radial-gradient(circle at 50% 50%, transparent 40%, #000 56%, #000 88%, transparent 100%);
  opacity: 0.5;
  will-change: transform;
}

.disc-ring.spinning {
  animation: spin 14s linear infinite;
}

.disc {
  position: relative;
  z-index: 2;
  width: 100%;
  height: 100%;
  border-radius: 50%;
  padding: 12px;
  background:
    repeating-radial-gradient(circle at center, rgba(255, 255, 255, 0.035) 0 1px, transparent 1px 4px),
    radial-gradient(circle at 50% 50%, #171a26, #0a0c14 70%);
  box-shadow: 0 40px 90px -40px rgba(0, 0, 0, 1), inset 0 0 0 1px rgba(255, 255, 255, 0.08);
}

.disc img {
  width: 100%;
  height: 100%;
  border-radius: 50%;
  object-fit: cover;
  opacity: 0.92;
  will-change: transform;
}

.disc.spinning img {
  animation: spin 26s linear infinite;
}

.disc-hole {
  position: absolute;
  left: 50%;
  top: 50%;
  width: 17%;
  height: 17%;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: radial-gradient(circle at 50% 45%, #0b0d16 55%, #05060c 100%);
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.12);
}

.disc-shadow {
  position: absolute;
  bottom: -34px;
  width: 60%;
  height: 26px;
  border-radius: 50%;
  background: radial-gradient(ellipse, rgba(0, 0, 0, 0.65), transparent 70%);
  filter: blur(6px);
}

.fp-info {
  /* 抬到背景波浪层之上，保证标题、按钮的文字始终清晰可点 */
  position: relative;
  z-index: 3;
  text-align: center;
  max-width: 480px;
}

.fp-info h1 {
  font-size: clamp(24px, 2.6vw, 34px);
  font-weight: 800;
  letter-spacing: -0.01em;
  color: #fff;
  text-shadow: 0 8px 40px rgba(0, 0, 0, 0.6);
}

.fp-sub {
  margin-top: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  font-size: 13px;
  color: var(--text-dim);
}

.fp-sub a {
  color: var(--cyan);
}

.fp-artist-plain {
  color: var(--text-dim);
}

.dot {
  color: var(--text-faint);
}

.fp-tags {
  margin-top: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
}

.chip.tiny {
  height: 24px;
  padding: 0 10px;
  font-size: 11px;
  pointer-events: none;
}

.fp-plays {
  font-size: 11.5px;
  color: var(--text-faint);
}

.fp-ops {
  margin-top: 22px;
  display: flex;
  justify-content: center;
  gap: 12px;
}

.fp-op {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 38px;
  padding: 0 18px;
  border-radius: 99px;
  font-size: 13px;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--line);
  /* 这三个按钮正压在波浪上，实时模糊同样会被画布每帧重算，去掉换流畅 */
  transition: all 0.22s var(--ease);
}

.fp-op:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.11);
  transform: translateY(-2px);
}

.fp-op.liked {
  color: #fb7185;
  border-color: rgba(251, 113, 133, 0.35);
  background: rgba(251, 113, 133, 0.1);
}

.fp-local-chip {
  color: var(--cyan);
  border-color: rgba(125, 211, 252, 0.35);
  background: rgba(125, 211, 252, 0.1);
  pointer-events: none;
}

.fp-local-note {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 38px;
  padding: 0 18px;
  border-radius: 99px;
  font-size: 12.5px;
  color: var(--text-faint);
  border: 1px dashed var(--line-strong);
  background: rgba(255, 255, 255, 0.03);
}

.fp-lyric {
  position: relative;
  height: min(56vh, 520px);
  display: flex;
  flex-direction: column;
  /* 背景波浪会从面板后透过来，压一层深色玻璃，保证歌词文字始终清晰 */
  background: rgba(9, 11, 21, 0.62);
  border-radius: 24px;
  /* 关掉 .glass 的实时背景模糊：面板底下就是每帧变化的波浪画布，
     全屏 backdrop-filter 会强制每帧重算模糊，是卡顿的最大来源。
     深色半透明 + 1px 描边已经足够撑住玻璃质感。 */
  backdrop-filter: none;
  -webkit-backdrop-filter: none;
  overflow: hidden;
}

.lyric-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 22px 28px 14px;
}

.lyric-head h3 {
  font-size: 13px;
  letter-spacing: 0.2em;
  color: var(--text-faint);
  font-weight: 500;
}

.lyric-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 0 32px;
  scrollbar-width: none;
  mask-image: linear-gradient(180deg, transparent, #000 14%, #000 86%, transparent);
  -webkit-mask-image: linear-gradient(180deg, transparent, #000 14%, #000 86%, transparent);
}

.lyric-scroll::-webkit-scrollbar {
  display: none;
}

.lyric-spacer {
  height: 38%;
}

.lyric-line {
  padding: 11px 0;
  max-width: 620px;
  font-size: 15px;
  line-height: 1.6;
  color: rgba(255, 255, 255, 0.46);
  cursor: pointer;
  transition: color 0.3s, transform 0.3s, opacity 0.3s;
  transform-origin: left center;
}

.lyric-line:hover {
  color: rgba(255, 255, 255, 0.75);
}

.lyric-line.passed {
  color: rgba(255, 255, 255, 0.22);
}

.lyric-line.active {
  color: transparent;
  background: linear-gradient(115deg, #a5e5ff, #d8caff 60%, #f9a8d4);
  -webkit-background-clip: text;
  background-clip: text;
  font-weight: 700;
  transform: scale(1.04);
  text-shadow: 0 0 30px rgba(167, 139, 250, 0.35);
}

.lyric-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
  color: var(--text-faint);
  font-size: 13px;
}

.fp-footer {
  position: relative;
  z-index: 3;
  padding: 0 8vw 28px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.fp-progress {
  display: flex;
  align-items: center;
  gap: 14px;
}

.time {
  font-size: 11.5px;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
  width: 40px;
  text-align: center;
}

.fp-bar {
  position: relative;
  flex: 1;
  height: 18px;
  display: flex;
  align-items: center;
  cursor: pointer;
}

.fp-bar-track {
  width: 100%;
  height: 3px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.14);
  overflow: hidden;
  transition: height 0.2s;
}

.fp-bar:hover .fp-bar-track {
  height: 5px;
}

.fp-bar-fill {
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #7dd3fc, #a78bfa 60%, #f472b6);
  box-shadow: 0 0 16px rgba(167, 139, 250, 0.65);
}

.fp-bar-thumb {
  position: absolute;
  top: 50%;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #fff;
  transform: translate(-50%, -50%) scale(0);
  transition: transform 0.2s;
  box-shadow: 0 0 12px rgba(167, 139, 250, 0.95);
}

.fp-bar:hover .fp-bar-thumb {
  transform: translate(-50%, -50%) scale(1);
}

.fp-controls {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 26px;
}

.fp-side {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-dim);
  position: relative;
}

.fp-side:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.07);
}

.fp-side.active {
  color: var(--cyan);
}

.sleep-badge {
  position: absolute;
  top: -4px;
  right: -18px;
  font-size: 9px;
  color: var(--cyan);
}

.fp-prev,
.fp-next {
  width: 46px;
  height: 46px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text);
  transition: background 0.2s, transform 0.2s;
}

.fp-prev:hover,
.fp-next:hover {
  background: rgba(255, 255, 255, 0.08);
  transform: scale(1.05);
}

.fp-play {
  width: 66px;
  height: 66px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #06070d;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
  box-shadow: 0 18px 46px -18px rgba(167, 139, 250, 1);
  transition: transform 0.22s var(--ease), box-shadow 0.22s;
}

.fp-play:hover {
  transform: scale(1.05);
  box-shadow: 0 22px 56px -18px rgba(167, 139, 250, 1);
}

.fp-volume {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.fp-volume .volume {
  width: 110px;
}

.volume {
  appearance: none;
  height: 4px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.16);
  outline: none;
  cursor: pointer;
}

.volume::-webkit-slider-thumb {
  appearance: none;
  width: 11px;
  height: 11px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 10px rgba(167, 139, 250, 0.9);
}

.sleep-wrap {
  position: relative;
}

.sleep-menu {
  position: absolute;
  bottom: 52px;
  left: 50%;
  transform: translateX(-50%);
  width: 180px;
  padding: 8px;
  z-index: 10;
}

.sleep-title {
  font-size: 11px;
  letter-spacing: 0.1em;
  color: var(--text-faint);
  padding: 6px 8px;
}

.sleep-item {
  width: 100%;
  padding: 9px 10px;
  border-radius: 8px;
  font-size: 12.5px;
  color: var(--text-dim);
  text-align: left;
}

.sleep-item:hover {
  background: rgba(255, 255, 255, 0.07);
  color: var(--text);
}

.sleep-item:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.queue-panel {
  position: absolute;
  right: 24px;
  top: 84px;
  bottom: 130px;
  width: 340px;
  z-index: 4;
  display: flex;
  flex-direction: column;
  background: rgba(12, 15, 26, 0.88);
  border-radius: 20px;
  overflow: hidden;
  box-shadow: 0 40px 100px -40px #000;
}

.queue-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  padding: 20px 20px 12px;
}

.queue-head h3 {
  font-size: 15px;
  font-weight: 700;
}

.queue-head p {
  margin-top: 4px;
  font-size: 11.5px;
  color: var(--text-faint);
}

.queue-list {
  flex: 1;
  overflow-y: auto;
  padding: 4px 10px 14px;
}

.queue-row {
  width: 100%;
  display: grid;
  grid-template-columns: 32px 1fr auto;
  align-items: center;
  gap: 10px;
  padding: 9px 10px;
  border-radius: 10px;
  text-align: left;
  transition: background 0.18s;
}

.queue-row:hover {
  background: rgba(255, 255, 255, 0.06);
}

.queue-row.active {
  background: rgba(167, 139, 250, 0.14);
}

.queue-index {
  font-size: 11px;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
}

.queue-row.active .queue-index {
  color: var(--cyan);
}

.queue-meta {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.queue-meta strong {
  font-size: 13px;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.queue-row.active .queue-meta strong {
  color: #d8ccff;
}

.queue-meta em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.queue-time {
  font-size: 11px;
  color: var(--text-faint);
}

.queue-enter-active,
.queue-leave-active {
  transition: transform 0.35s var(--ease), opacity 0.3s;
}

.queue-enter-from,
.queue-leave-to {
  transform: translateX(24px);
  opacity: 0;
}

.drop-enter-active,
.drop-leave-active {
  transition: opacity 0.18s, transform 0.18s;
}

.drop-enter-from,
.drop-leave-to {
  opacity: 0;
  transform: translate(-50%, 6px);
}

@media (max-width: 1000px) {
  .fp-body {
    grid-template-columns: 1fr;
    gap: 26px;
    padding: 0 6vw;
    overflow-y: auto;
    align-items: start;
  }

  .disc-stage {
    width: 200px;
  }

  .fp-info {
    margin-bottom: 10px;
  }

  .fp-lyric {
    height: 44vh;
    width: 100%;
  }

  .fp-footer {
    padding: 0 5vw 22px;
  }

  .fp-volume {
    display: none;
  }
}

/*
 * 矮窗口兜底（如 1440x720、1112x575）：
 * 必须放在所有基础样式之后，否则 .fp-body 的 min-height:0 会覆盖这里，
 * 左侧信息溢出到页脚下方，收藏/歌单/论坛会被 .fp-controls 盖住，表现为「点击没反应」。
 * 让内容按 min-content 撑开 + 整屏可滚动，同时缩小唱片和间距，尽量让操作行留在首屏。
 */
@media (max-height: 760px) {
  .full-player {
    overflow-y: auto;
  }

  .fp-body {
    min-height: min-content;
    padding-bottom: 18px;
  }

  .fp-left {
    gap: 20px;
  }

  .disc-stage {
    width: min(32vw, 280px);
  }

  .fp-info h1 {
    font-size: 26px;
  }

  .fp-ops {
    margin-top: 14px;
  }

  .fp-footer {
    gap: 8px;
    padding-bottom: 14px;
  }
}
</style>
