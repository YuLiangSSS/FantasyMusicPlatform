<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { usePlayerStore } from '@/stores/player'
import { useLibraryStore } from '@/stores/library'
import { useTogetherStore } from '@/stores/together'
import { useToastStore } from '@/stores/toast'
import { formatTime } from '@/utils/format'
import AppIcon from './AppIcon.vue'
import PreviewUpsellDialog from './PreviewUpsellDialog.vue'

const player = usePlayerStore()
const library = useLibraryStore()
const together = useTogetherStore()
const toast = useToastStore()
const router = useRouter()

const sleepOpen = ref(false)
const sleepRef = ref(null)
const barRef = ref(null)

const song = computed(() => player.current)
const favorited = computed(() => (song.value ? library.isFavorite(song.value.id) : false))
const modeIcon = computed(() =>
  player.playMode === 'single' ? 'repeat-one' : player.playMode === 'shuffle' ? 'shuffle' : 'repeat'
)
const modeLabel = computed(() =>
  player.playMode === 'single' ? '单曲循环' : player.playMode === 'shuffle' ? '随机播放' : '列表循环'
)
const playLabel = computed(() => {
  if (!song.value) return '播放星选推荐'
  return player.playing ? '暂停' : '播放'
})

/** 没有正在播放的歌时，点播放先放一首星选推荐；试听结束后提示开通会员/看广告 */
const previewPromptOpen = ref(false)
async function toggleOrStart() {
  if (song.value) {
    if (player.previewEnded && player.previewLimit > 0
        && player.currentTime >= player.previewLimit - 0.5 && !player.playing) {
      previewPromptOpen.value = true
      return
    }
    player.toggle()
    return
  }
  await player.playRecommendFirst()
}
const sleepLabel = computed(() => {
  if (!player.sleepRemaining) return '定时关闭'
  const m = Math.floor(player.sleepRemaining / 60)
  const s = player.sleepRemaining % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
})

function seek(event) {
  const rect = barRef.value.getBoundingClientRect()
  const ratio = (event.clientX - rect.left) / rect.width
  player.seekByRatio(ratio)
}

function toggleFavorite() {
  if (!localStorage.getItem('fantasy_token')) {
    toast.info('登录后才能收藏喜欢的音乐')
    router.push({ name: 'login', query: { redirect: router.currentRoute.value.fullPath } })
    return
  }
  if (song.value) library.toggleFavorite(song.value)
}

function openFull(showQueue = false) {
  player.showQueue = showQueue
  player.openFull()
}

function setSleep(minutes) {
  player.setSleep(minutes)
  sleepOpen.value = false
  toast.info(minutes > 0 ? `将在 ${minutes} 分钟后暂停播放` : '已取消定时关闭')
}

function onDocumentClick(event) {
  if (sleepRef.value && !sleepRef.value.contains(event.target)) sleepOpen.value = false
}

onMounted(() => document.addEventListener('click', onDocumentClick))
onBeforeUnmount(() => document.removeEventListener('click', onDocumentClick))
</script>

<template>
  <transition name="mini">
    <!-- 没有正在播放的歌曲时也保留播放条：播放按钮始终可见，点一下自动放一首星选推荐 -->
    <div class="mini-player" :class="{ 'is-empty': !song }">
      <div class="mini-inner">
        <div class="mini-now">
          <button class="mini-cover" :disabled="!song" @click="song && openFull()">
            <img v-if="song" :src="song.coverUrl" :alt="song.title" :class="{ spin: player.playing }" />
            <AppIcon v-else name="music" :size="22" class="mini-cover-empty" />
            <span v-if="song" class="mini-cover-mask"><AppIcon name="expand" :size="16" /></span>
          </button>
          <div class="mini-meta">
            <div class="mini-title">
              <strong>{{ song ? song.title : '还没有在播放的歌' }}</strong>
              <span v-if="player.loading" class="mini-loading">缓冲中</span>
              <span v-if="player.audioFailed" class="mini-audio-error" title="服务器上找不到音频文件或编码不支持，请重新上传">
                音频不可用
              </span>
              <button
                v-if="together.active"
                class="mini-together"
                :title="together.isOwner ? '你是房主，换歌会同步给房间' : '房间由房主控制播放'"
                @click="router.push('/together')"
              >
                <AppIcon name="headphones" :size="12" />
                一起听 {{ together.roomNo }} · {{ together.memberCount }}/{{ together.memberLimit }}
              </button>
            </div>
            <span class="mini-artist">
              {{ song ? song.artistName : (together.active ? '房间还没选歌，点播放让房主挑一首' : '点播放，先来一首星选推荐') }}
            </span>
          </div>
          <button class="mini-fav" :class="{ liked: favorited }" :disabled="!song" @click="song && toggleFavorite()">
            <AppIcon :name="favorited ? 'heart-filled' : 'heart'" :size="17" />
          </button>
        </div>

        <div class="mini-center">
          <div class="mini-controls">
            <button class="mini-ctrl mode mini-mode" :title="modeLabel" @click="player.togglePlayMode()">
              <AppIcon :name="modeIcon" :size="17" />
            </button>
            <button class="mini-ctrl mini-prev" title="上一首" :disabled="!song" @click="player.prev()">
              <AppIcon name="prev" :size="19" />
            </button>
            <button class="mini-play" :title="playLabel" @click="toggleOrStart()">
              <AppIcon :name="player.playing ? 'pause' : 'play'" :size="19" filled />
            </button>
            <button class="mini-ctrl mini-next" title="下一首" :disabled="!song" @click="player.next()">
              <AppIcon name="next" :size="19" />
            </button>
            <button class="mini-ctrl mini-expand-mobile" title="歌词 / 全屏" :disabled="!song" @click="song && openFull()">
              <AppIcon name="expand" :size="16" />
            </button>
            <div ref="sleepRef" class="sleep-wrap mini-sleep">
              <button
                class="mini-ctrl sleep"
                :class="{ active: player.sleepActive }"
                :title="sleepLabel"
                @click.stop="sleepOpen = !sleepOpen"
              >
                <AppIcon name="clock" :size="17" />
                <span v-if="player.sleepActive" class="sleep-time">{{ sleepLabel }}</span>
              </button>
              <transition name="drop">
                <div v-if="sleepOpen" class="sleep-menu glass" @click.stop>
                  <p class="sleep-title">定时关闭</p>
                  <button v-for="m in [15, 30, 60]" :key="m" class="sleep-item" @click="setSleep(m)">
                    {{ m }} 分钟后暂停
                  </button>
                  <button class="sleep-item" :disabled="!player.sleepActive" @click="setSleep(0)">
                    取消定时
                  </button>
                </div>
              </transition>
            </div>
          </div>

          <div class="mini-progress" :class="{ disabled: !song }">
            <span class="time">{{ formatTime(player.currentTime) }}</span>
            <div ref="barRef" class="bar" @click="song && seek($event)">
              <div class="bar-track">
                <div class="bar-fill" :style="{ width: player.progress * 100 + '%' }" />
              </div>
              <span class="bar-thumb" :style="{ left: player.progress * 100 + '%' }" />
            </div>
            <span class="time">{{ formatTime(player.duration) }}</span>
          </div>
        </div>

        <div class="mini-right">
          <button class="mini-ctrl mini-volume" :title="player.muted ? '取消静音' : '静音'" @click="player.toggleMute()">
            <AppIcon :name="player.muted || player.volume === 0 ? 'volume-mute' : 'volume'" :size="18" />
          </button>
          <input
            class="volume"
            type="range"
            min="0"
            max="1"
            step="0.01"
            :value="player.volume"
            aria-label="音量"
            @input="player.setVolume($event.target.value)"
          />
          <button class="mini-ctrl mini-queue" title="播放队列" @click="openFull(true)">
            <AppIcon name="queue" :size="18" />
          </button>
          <button class="mini-ctrl mini-expand" title="歌词 / 全屏" @click="openFull()">
            <AppIcon name="expand" :size="17" />
          </button>
        </div>
      </div>
    </div>
  </transition>

  <PreviewUpsellDialog v-model="previewPromptOpen" :song="song" />
</template>

<style scoped>
.mini-player {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 120;
  height: var(--player-height);
  background: rgba(9, 11, 20, 0.86);
  backdrop-filter: blur(26px) saturate(150%);
  -webkit-backdrop-filter: blur(26px) saturate(150%);
  border-top: 1px solid var(--line);
}

.mini-player::before {
  content: '';
  position: absolute;
  inset: 0 0 auto 0;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(125, 211, 252, 0.55), rgba(244, 114, 182, 0.5), transparent);
  opacity: 0.6;
}

.mini-inner {
  height: 100%;
  max-width: 1440px;
  margin: 0 auto;
  padding: 0 28px;
  display: grid;
  grid-template-columns: minmax(220px, 1fr) minmax(360px, 620px) minmax(220px, 1fr);
  align-items: center;
  gap: 28px;
}

.mini-now {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.mini-cover {
  position: relative;
  width: 56px;
  height: 56px;
  border-radius: 50%;
  overflow: hidden;
  flex-shrink: 0;
  box-shadow: 0 0 0 1px rgba(255, 255, 255, 0.12), 0 8px 24px -10px rgba(0, 0, 0, 0.9);
  background: #0b0e19;
}

.mini-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.mini-cover img.spin {
  animation: spin 22s linear infinite;
}

/* 没有在播放时的空位：显示音符占位，播放按钮依然可点 */
.mini-cover-empty {
  position: absolute;
  inset: 0;
  margin: auto;
  color: rgba(240, 200, 120, 0.75);
}

.mini-player.is-empty .mini-cover::after {
  display: none;
}

.mini-player.is-empty .mini-title strong {
  color: rgba(255, 255, 255, 0.72);
  font-weight: 500;
}

.mini-player.is-empty .mini-artist {
  opacity: 0.5;
}

.mini-player.is-empty .mini-progress.disabled {
  opacity: 0.45;
  pointer-events: none;
}

.mini-ctrl:disabled,
.mini-fav:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.mini-cover::after {
  content: '';
  position: absolute;
  inset: 36%;
  border-radius: 50%;
  background: #06070d;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.15);
}

.mini-cover-mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgba(4, 6, 14, 0.6);
  color: #fff;
  opacity: 0;
  transition: opacity 0.2s;
  z-index: 2;
}

.mini-cover:hover .mini-cover-mask {
  opacity: 1;
}

.mini-meta {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.mini-title {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.mini-title strong {
  font-size: 14px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mini-together {
  display: inline-flex; align-items: center; gap: 4px; margin-left: 8px; padding: 2px 8px;
  border-radius: 999px; border: 1px solid rgba(240, 200, 120, 0.45); background: rgba(240, 200, 120, 0.12);
  color: #f0c878; font-size: 11px; line-height: 1.6; cursor: pointer; font-family: inherit; flex-shrink: 0;
}
.mini-together:hover { background: rgba(240, 200, 120, 0.2); }.mini-loading {
  font-size: 10px;
  color: var(--cyan);
  opacity: 0.8;
  flex-shrink: 0;
}

.mini-audio-error {
  padding: 1px 7px;
  border-radius: 99px;
  font-size: 10px;
  font-weight: 700;
  color: #ffb4b4;
  background: rgba(255, 107, 107, 0.14);
  border: 1px solid rgba(255, 107, 107, 0.3);
  flex-shrink: 0;
}

.mini-artist {
  font-size: 12px;
  color: var(--text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mini-fav {
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-faint);
  flex-shrink: 0;
  transition: color 0.2s, background 0.2s;
}

.mini-fav:hover {
  background: rgba(255, 255, 255, 0.07);
  color: var(--text);
}

.mini-fav.liked {
  color: #fb7185;
}

.mini-center {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}

.mini-controls {
  display: flex;
  align-items: center;
  gap: 10px;
}

.mini-ctrl {
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-dim);
  transition: color 0.2s, background 0.2s, transform 0.2s;
}

.mini-ctrl:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.08);
}

.mini-ctrl:active {
  transform: scale(0.92);
}

.mini-ctrl.mode {
  color: var(--text-faint);
}

.mini-expand-mobile {
  display: none;
}

.mini-play {
  width: 42px;
  height: 42px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #07080f;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
  box-shadow: 0 10px 26px -12px rgba(167, 139, 250, 0.95);
  transition: transform 0.2s var(--ease), box-shadow 0.2s;
}

.mini-play:hover {
  transform: scale(1.06);
  box-shadow: 0 14px 32px -12px rgba(167, 139, 250, 1);
}

.sleep-wrap {
  position: relative;
}

.sleep {
  width: auto;
  padding: 0 9px;
  gap: 6px;
  display: inline-flex;
  align-items: center;
}

.sleep.active {
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.1);
}

.sleep-time {
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}

.sleep-menu {
  position: absolute;
  bottom: 46px;
  left: 50%;
  transform: translateX(-50%);
  width: 170px;
  padding: 8px;
  z-index: 130;
  box-shadow: 0 24px 60px -24px rgba(0, 0, 0, 0.95);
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

.mini-progress {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 10px;
}

.time {
  font-size: 11px;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
  width: 38px;
  text-align: center;
  flex-shrink: 0;
}

.bar {
  position: relative;
  flex: 1;
  height: 16px;
  display: flex;
  align-items: center;
  cursor: pointer;
}

.bar-track {
  width: 100%;
  height: 3px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.12);
  overflow: hidden;
  transition: height 0.2s;
}

.bar:hover .bar-track {
  height: 5px;
}

.bar-fill {
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #7dd3fc, #a78bfa 60%, #f472b6);
  box-shadow: 0 0 14px rgba(167, 139, 250, 0.6);
}

.bar-thumb {
  position: absolute;
  top: 50%;
  width: 11px;
  height: 11px;
  border-radius: 50%;
  background: #fff;
  transform: translate(-50%, -50%) scale(0);
  transition: transform 0.2s;
  box-shadow: 0 0 10px rgba(167, 139, 250, 0.9);
}

.bar:hover .bar-thumb {
  transform: translate(-50%, -50%) scale(1);
}

.mini-right {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.volume {
  width: 84px;
  height: 4px;
  appearance: none;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.14);
  outline: none;
  cursor: pointer;
}

.volume::-webkit-slider-thumb {
  appearance: none;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 8px rgba(167, 139, 250, 0.8);
}

.volume::-moz-range-thumb {
  width: 10px;
  height: 10px;
  border: none;
  border-radius: 50%;
  background: #fff;
}

.mini-enter-active,
.mini-leave-active {
  transition: transform 0.4s var(--ease), opacity 0.3s;
}

.mini-enter-from,
.mini-leave-to {
  transform: translateY(100%);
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

@media (max-width: 1100px) {
  .mini-inner {
    grid-template-columns: minmax(180px, 1fr) minmax(300px, 520px) auto;
    gap: 16px;
  }

  .volume {
    display: none;
  }
}

@media (max-width: 820px) {
  .mini-player {
    height: calc(var(--player-height) + var(--safe-bottom));
    padding-bottom: var(--safe-bottom);
  }

  .mini-inner {
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 8px;
    padding: 0 12px;
    position: relative;
  }

  .mini-now {
    gap: 10px;
    overflow: hidden;
  }

  .mini-cover {
    width: 46px;
    height: 46px;
  }

  .mini-meta {
    max-width: 52vw;
  }

  .mini-title strong {
    font-size: 13px;
  }

  .mini-artist {
    font-size: 11px;
  }

  .mini-center {
    flex-direction: row;
    align-items: center;
    gap: 0;
  }

  .mini-controls {
    gap: 2px;
  }

  .mini-mode,
  .mini-prev,
  .mini-next,
  .mini-sleep,
  .mini-queue {
    display: none;
  }

  .mini-expand {
    width: 32px;
    height: 32px;
  }

  .mini-expand-mobile {
    display: grid;
  }

  .mini-play {
    width: 40px;
    height: 40px;
  }

  .mini-progress {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    width: 100%;
    gap: 0;
    padding: 0 12px;
  }

  .mini-progress .time {
    display: none;
  }

  .mini-progress .bar {
    height: 12px;
  }

  .mini-progress .bar-track {
    height: 2px;
    border-radius: 0;
  }

  .mini-right,
  .mini-fav {
    display: none;
  }
}
</style>
