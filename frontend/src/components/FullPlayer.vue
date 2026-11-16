<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { usePlayerStore } from '@/stores/player'
import { useLibraryStore } from '@/stores/library'
import { useUiStore } from '@/stores/ui'
import { useVipStore } from '@/stores/vip'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import { activeLyricIndex } from '@/utils/lrc'
import { formatTime, formatCount } from '@/utils/format'
import { formatFileSize } from '@/utils/localMusic'
import AppIcon from './AppIcon.vue'
import AdUnlockDialog from './AdUnlockDialog.vue'
import PreviewUpsellDialog from './PreviewUpsellDialog.vue'

const player = usePlayerStore()
const library = useLibraryStore()
const ui = useUiStore()
const vip = useVipStore()
const userStore = useUserStore()
const toast = useToastStore()
const router = useRouter()
const route = useRoute()

const lyricRef = ref(null)
const barRef = ref(null)
const sleepOpen = ref(false)
const adOpen = ref(false)
const previewPromptOpen = ref(false)

/* --------------------------------------------- PLAY-04 歌词增强 */
/** 三句紧凑模式 */
const lyricCompact = ref(false)
/** 歌词字号：-1 小 / 0 中 / 1 大 */
const lyricScale = ref(0)
/** 歌词偏移（毫秒）：正值让歌词提前显示 */
const lyricOffset = ref(0)
const lyricFontSize = computed(() => {
  const sizes = { '-1': '13px', 0: '15px', 1: '18px' }
  return sizes[lyricScale.value] || '15px'
})
/** 分享歌词卡片 */
const shareOpen = ref(false)

const song = computed(() => player.current)
/** 本地导入歌曲：不显示收藏 / 添加到歌单 / 论坛入口，无歌词 */
const isLocal = computed(() => Boolean(song.value?.isLocal))
/** 当前歌曲是否需要看广告：仅会员歌曲且等级不够（收费单曲只能购买） */
const adAvailable = computed(() => {
  const current = song.value
  if (!current || isLocal.value) return false
  const level = current.songLevel ?? 0
  if (level === 1) return vip.level < 1
  if (level === 2) return vip.level < 2
  return false
})
const favorited = computed(() => (song.value && !isLocal.value ? library.isFavorite(song.value.id) : false))
const activeIndex = computed(() => activeLyricIndex(player.lyric, player.currentTime - lyricOffset.value / 1000))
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
  if (player.fullscreen && player.playing && !lyricCompact.value) scrollToActive()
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

/** 试听结束后点播放：弹出开通会员 / 看广告（收费单曲只提示购买） */
function togglePlay() {
  const current = song.value
  if (current && !isLocal.value && player.previewEnded && player.previewLimit > 0
      && player.currentTime >= player.previewLimit - 0.5 && !player.playing) {
    previewPromptOpen.value = true
    return
  }
  player.toggle()
}

function onKeydown(event) {
  if (!player.fullscreen) return
  const tag = event.target?.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA') return
  if (event.code === 'Space') {
    event.preventDefault()
    togglePlay()
  } else if (event.code === 'Escape') {
    close()
  } else if (event.code === 'ArrowRight') {
    player.seek(player.currentTime + 5)
  } else if (event.code === 'ArrowLeft') {
    player.seek(player.currentTime - 5)
  }
}

/** PLAY-04 三句紧凑模式：仅显示当前句 + 上下各一句 */
const compactLines = computed(() => {
  const lyrics = player.lyric || []
  if (!lyrics.length) return []
  const center = Math.max(0, activeIndex.value)
  const start = Math.max(0, center - 1)
  const end = Math.min(lyrics.length, center + 2)
  const result = []
  for (let i = start; i < end; i++) {
    result.push({ index: i, text: lyrics[i].text, time: lyrics[i].time, rel: i - center })
  }
  return result
})

function adjustOffset(deltaMs) {
  const next = Math.max(-5000, Math.min(5000, lyricOffset.value + deltaMs))
  lyricOffset.value = next
}

function adjustScale(delta) {
  lyricScale.value = Math.max(-1, Math.min(1, lyricScale.value + delta))
}

/** 分享卡片当前歌词：优先当前句，没有则取第一句 */
const shareLyricText = computed(() => {
  const lyrics = player.lyric || []
  if (!lyrics.length) return '♪'
  const idx = activeIndex.value >= 0 ? activeIndex.value : 0
  return lyrics[idx]?.text || '♪'
})

function openShare() {
  shareOpen.value = true
}
function closeShare() {
  shareOpen.value = false
}

onMounted(() => {
  window.addEventListener('keydown', onKeydown)
  if (userStore.isLoggedIn) vip.fetchStatus().catch(() => null)
})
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
              <button v-if="adAvailable" class="fp-op fp-ad-op" @click.stop="adOpen = true">
                <AppIcon name="play" :size="18" /> 看广告免费听
              </button>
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
          <div class="lyric-tools">
            <button
              class="lyric-tool"
              :class="{ active: lyricCompact }"
              title="三句紧凑模式"
              @click="lyricCompact = !lyricCompact"
            >
              {{ lyricCompact ? '三句' : '全屏' }}
            </button>
            <div class="lyric-tool-group" title="歌词字号">
              <button class="lyric-tool" :disabled="lyricScale <= -1" @click="adjustScale(-1)">A−</button>
              <button class="lyric-tool" :disabled="lyricScale >= 1" @click="adjustScale(1)">A+</button>
            </div>
            <div class="lyric-tool-group" title="歌词偏移">
              <button class="lyric-tool" @click="adjustOffset(-500)">−0.5s</button>
              <span class="lyric-offset">{{ (lyricOffset / 1000).toFixed(1) }}s</span>
              <button class="lyric-tool" @click="adjustOffset(500)">+0.5s</button>
            </div>
            <button v-if="player.lyric.length && !isLocal" class="lyric-tool" title="分享歌词" @click="openShare">
              分享
            </button>
          </div>
        </div>

        <!-- 三句紧凑模式 -->
        <div v-if="lyricCompact && player.lyric.length" class="lyric-compact" :style="{ '--lyric-font-size': lyricFontSize }">
          <p
            v-for="line in compactLines"
            :key="line.index"
            class="lyric-line compact-line"
            :class="{ active: line.rel === 0, passed: line.rel < 0 }"
            @click="player.seek(line.time)"
          >
            {{ line.text }}
          </p>
        </div>

        <div
          v-else-if="player.lyric.length"
          ref="lyricRef"
          class="lyric-scroll"
          :class="{ paused: !player.playing }"
          :style="{ '--lyric-font-size': lyricFontSize }"
        >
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
        <button class="fp-play" :title="player.playing ? '暂停' : '播放'" @click="togglePlay">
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

    <AdUnlockDialog v-model="adOpen" :song-id="song?.id" :song-title="song?.title || ''" />
    <PreviewUpsellDialog v-model="previewPromptOpen" :song="song" />

    <!-- PLAY-04 歌词分享卡片（可截图） -->
    <div v-if="shareOpen" class="lyric-share-mask" @click.self="closeShare">
      <div class="lyric-share">
        <div class="lyric-share-card">
          <p class="share-brand">幻乐 · FANTASY MUSIC</p>
          <p class="share-lyric">{{ shareLyricText }}</p>
          <p class="share-song">{{ song?.title }} — {{ song?.artistName }}</p>
          <img v-if="song?.coverUrl" class="share-cover" :src="song.coverUrl" :alt="song?.title" />
        </div>
        <p class="share-tip">长按保存 / 截图分享</p>
        <button class="btn btn-ghost btn-sm share-close" @click="closeShare">关闭</button>
      </div>
    </div>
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
  inset: -12%;
  background-size: cover;
  background-position: center;
  filter: blur(90px) saturate(150%) brightness(0.55);
  transform: scale(1.15);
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

.fp-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(80px);
  z-index: 1;
  opacity: 0.45;
  pointer-events: none;
}

.glow-1 {
  width: 420px;
  height: 420px;
  left: 8%;
  top: 22%;
  background: rgba(125, 211, 252, 0.35);
  animation: pulseGlow 9s ease-in-out infinite;
}

.glow-2 {
  width: 460px;
  height: 460px;
  right: 6%;
  bottom: 6%;
  background: rgba(244, 114, 182, 0.22);
  animation: pulseGlow 11s ease-in-out infinite reverse;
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
  border-radius: 50%;
  background: conic-gradient(from 0deg, rgba(125, 211, 252, 0.5), rgba(167, 139, 250, 0.1), rgba(244, 114, 182, 0.45), rgba(125, 211, 252, 0.5));
  filter: blur(22px);
  opacity: 0.55;
}

.disc-ring.spinning {
  animation: spin 14s linear infinite;
}

.disc {
  position: relative;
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
  align-items: center;
  gap: 8px;
  flex-wrap: nowrap;
  min-width: 0;
}

.fp-op {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 38px;
  padding: 0 12px;
  border-radius: 99px;
  font-size: 12.5px;
  white-space: nowrap;
  flex-shrink: 0;
  font-size: 13px;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--line);
  backdrop-filter: blur(10px);
  transition: all 0.22s var(--ease);
}

.fp-op:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.11);  transform: translateY(-2px);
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
  background: rgba(255, 255, 255, 0.03);
  border-radius: 24px;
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

.lyric-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.lyric-tool-group {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.lyric-tool {
  height: 26px;
  padding: 0 9px;
  border-radius: 8px;
  font-size: 11.5px;
  color: var(--text-dim);
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
  white-space: nowrap;
  transition: color 0.2s, border-color 0.2s, background 0.2s;
}

.lyric-tool:hover:not(:disabled) {
  color: var(--text);
  border-color: rgba(167, 139, 250, 0.4);
  background: rgba(255, 255, 255, 0.08);
}

.lyric-tool.active {
  color: var(--cyan);
  border-color: rgba(125, 211, 252, 0.4);
  background: rgba(125, 211, 252, 0.1);
}

.lyric-tool:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.lyric-offset {
  font-size: 11px;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
  min-width: 34px;
  text-align: center;
}

.lyric-compact {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 0 28px;
  text-align: center;
}

.compact-line {
  max-width: 100%;
  width: 100%;
  padding: 10px 0;
  text-align: center;
  transform-origin: center;
}

.compact-line.passed {
  opacity: 0.6;
}

.compact-line.active {
  transform: scale(1.06);
}

.lyric-share-mask {
  position: fixed;
  inset: 0;
  z-index: 260;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(4, 6, 13, 0.72);
  backdrop-filter: blur(6px);
}

.lyric-share {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14px;
  max-width: 360px;
  width: 100%;
}

.lyric-share-card {
  position: relative;
  width: 100%;
  padding: 34px 28px 30px;
  border-radius: 20px;
  background: linear-gradient(155deg, #1a1f36, #0d1020 70%);
  border: 1px solid rgba(167, 139, 250, 0.28);
  box-shadow: 0 30px 80px -30px #000;
  text-align: center;
  overflow: hidden;
}

.share-brand {
  font-size: 9px;
  letter-spacing: 0.28em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.share-lyric {
  margin-top: 26px;
  font-size: 19px;
  font-weight: 700;
  line-height: 1.7;
  background: linear-gradient(115deg, #a5e5ff, #d8caff 60%, #f9a8d4);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  word-break: break-word;
}

.share-song {
  margin-top: 20px;
  font-size: 12.5px;
  color: var(--text-dim);
}

.share-cover {
  width: 64px;
  height: 64px;
  border-radius: 12px;
  object-fit: cover;
  margin-top: 18px;
  box-shadow: 0 10px 26px -10px #000;
}

.share-tip {
  font-size: 12px;
  color: var(--text-faint);
}

.share-close {
  min-width: 100px;
}

@media (max-width: 640px) {
  .lyric-head {
    flex-wrap: wrap;
    gap: 10px;
    padding: 16px 18px 10px;
  }

  .lyric-tools {
    width: 100%;
    justify-content: flex-start;
  }

  .lyric-tool {
    height: 30px;
    font-size: 11px;
  }

  .lyric-compact {
    padding: 0 18px;
  }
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
  font-size: var(--lyric-font-size, 15px);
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
.fp-ad-op { color: #f5d76e; border-color: rgba(245, 215, 110, 0.35); }
</style>
