<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { usePlayerStore } from '@/stores/player'
import { useLibraryStore } from '@/stores/library'
import { useUiStore } from '@/stores/ui'
import { useToastStore } from '@/stores/toast'
import { formatTime, formatCount } from '@/utils/format'
import { formatFileSize } from '@/utils/localMusic'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  song: { type: Object, required: true },
  index: { type: Number, default: 0 },
  rank: { type: Boolean, default: false },
  showAlbum: { type: Boolean, default: true },
  removable: { type: Boolean, default: false },
  compact: { type: Boolean, default: false },
  /** 本地导入歌曲：隐藏收藏/添加歌单、歌手不做链接、显示「本地」标签 */
  local: { type: Boolean, default: false }
})

const emit = defineEmits(['play', 'remove'])

const player = usePlayerStore()
const library = useLibraryStore()
const ui = useUiStore()
const toast = useToastStore()
const router = useRouter()

const isCurrent = computed(() => player.current?.id === props.song.id)
const isPlaying = computed(() => isCurrent.value && player.playing)
const favorited = computed(() => (props.local ? false : library.isFavorite(props.song.id)))

/** PLAY-01：不可播放时的锁标识文案 */
const songLevelText = computed(() => {
  const level = props.song.songLevel
  if (level === 3) return '已购可听'
  if (level === 2) return '超级会员'
  if (level === 1) return '会员'
  return '不可播放'
})

const rankClass = computed(() => {
  if (!props.rank) return ''
  if (props.index === 0) return 'top-1'
  if (props.index === 1) return 'top-2'
  if (props.index === 2) return 'top-3'
  return ''
})

function play() {
  emit('play', props.song)
}

function onFavorite() {
  if (!localStorage.getItem('fantasy_token')) {
    toast.info('登录后才能收藏喜欢的音乐')
    router.push({ name: 'login', query: { redirect: router.currentRoute.value.fullPath } })
    return
  }
  library.toggleFavorite(props.song)
}

function onAdd() {
  if (!localStorage.getItem('fantasy_token')) {
    toast.info('登录后才能添加到歌单')
    router.push({ name: 'login', query: { redirect: router.currentRoute.value.fullPath } })
    return
  }
  ui.openAddToPlaylist(props.song)
}
</script>

<template>
  <div class="song-row" :class="{ current: isCurrent, compact, removable, local }">
    <div v-if="rank" class="rank" :class="rankClass">{{ String(index + 1).padStart(2, '0') }}</div>
    <button v-else class="row-play" @click="play">
      <span v-if="!isPlaying" class="row-index">{{ String(index + 1).padStart(2, '0') }}</span>
      <span v-else class="eq"><i /><i /><i /></span>
      <AppIcon v-if="!isPlaying" name="play" :size="15" class="row-play-icon" filled />
      <AppIcon v-else name="pause" :size="15" class="row-play-icon" filled />
    </button>

    <div class="row-cover" @click="play">
      <img :src="song.coverUrl" :alt="song.title" loading="lazy" />
      <span class="cover-mask"><AppIcon :name="isPlaying ? 'pause' : 'play'" :size="16" filled /></span>
    </div>

    <div class="row-main" @click="play">
      <div class="row-title">
        <strong>{{ song.title }}</strong>
        <span v-if="local" class="tag local-tag">本地</span>
        <template v-else>
          <span v-if="song.songLevel === 2" class="tag level-tag is-svip">SVIP</span>
          <span v-else-if="song.songLevel === 1" class="tag level-tag is-vip">VIP</span>
          <span v-else-if="song.genre === '轻音乐'" class="tag">纯音乐</span>
          <span v-else-if="song.tags && song.tags[0]" class="tag">{{ song.tags[0] }}</span>
          <!-- PLAY-01：不可直接播放时给出锁标识 -->
          <span v-if="song.playable === false" class="tag lock-tag">
            <AppIcon name="lock" :size="10" />
            {{ songLevelText }}
          </span>
        </template>
      </div>
      <div class="row-sub">
        <template v-if="local">
          <span class="artist-plain">{{ song.artistName }}</span>
          <span class="dot">·</span>
          <span class="faint local-size">{{ formatFileSize(song.size) }}</span>
        </template>
        <template v-else>
          <router-link :to="`/artist/${song.artistId}`" class="artist-link" @click.stop>{{ song.artistName }}</router-link>
          <span class="dot">·</span>
          <span class="faint">{{ formatCount(song.playCount) }} 次播放</span>
        </template>
      </div>
    </div>

    <div v-if="showAlbum" class="row-album faint">{{ song.albumName }}</div>
    <div class="row-duration faint">{{ formatTime(song.duration) }}</div>

    <div class="row-ops">
      <template v-if="local">
        <button class="op danger" title="删除本地歌曲" @click.stop="emit('remove', song)">
          <AppIcon name="trash" :size="16" />
        </button>
      </template>
      <template v-else>
        <button class="op" :class="{ liked: favorited }" :title="favorited ? '取消收藏' : '收藏'" @click.stop="onFavorite">
          <AppIcon :name="favorited ? 'heart-filled' : 'heart'" :size="17" />
        </button>
        <button v-if="!removable" class="op" title="添加到歌单" @click.stop="onAdd">
          <AppIcon name="plus" :size="18" />
        </button>
        <button v-else class="op danger" title="从歌单移出" @click.stop="emit('remove', song)">
          <AppIcon name="trash" :size="16" />
        </button>
      </template>
    </div>
  </div>
</template>

<style scoped>
.song-row {
  display: grid;
  grid-template-columns: 38px 44px minmax(0, 2.2fr) minmax(0, 1fr) 52px 76px;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  border-radius: 12px;
  transition: background 0.22s var(--ease), transform 0.22s var(--ease);
}

.song-row.removable {
  grid-template-columns: 38px 44px minmax(0, 2.4fr) minmax(0, 1fr) 52px 44px;
}

.song-row:hover {
  background: rgba(255, 255, 255, 0.045);
}

.song-row.current {
  background: linear-gradient(90deg, rgba(167, 139, 250, 0.14), rgba(125, 211, 252, 0.03) 70%, transparent);
}

.rank {
  font-size: 17px;
  font-weight: 700;
  font-style: italic;
  color: var(--text-faint);
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.rank.top-1 {
  color: #fda4af;
  text-shadow: 0 0 18px rgba(244, 114, 182, 0.65);
}

.rank.top-2 {
  color: #c4b5fd;
  text-shadow: 0 0 16px rgba(167, 139, 250, 0.55);
}

.rank.top-3 {
  color: #93c5fd;
  text-shadow: 0 0 16px rgba(147, 197, 253, 0.5);
}

.row-play {
  position: relative;
  height: 30px;
  display: grid;
  place-items: center;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
  font-size: 13px;
}

.row-play-icon {
  position: absolute;
  opacity: 0;
  color: var(--text);
  transition: opacity 0.18s;
}

.song-row:hover .row-index {
  opacity: 0;
}

.song-row:hover .row-play-icon {
  opacity: 1;
}

.row-index {
  transition: opacity 0.18s;
}

.eq {
  display: inline-flex;
  align-items: flex-end;
  gap: 2.5px;
  height: 14px;
}

.eq i {
  width: 2.5px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--cyan), var(--violet));
  animation: eq 0.9s ease-in-out infinite;
}

.eq i:nth-child(1) {
  height: 70%;
  animation-delay: -0.2s;
}

.eq i:nth-child(2) {
  height: 100%;
}

.eq i:nth-child(3) {
  height: 55%;
  animation-delay: -0.45s;
}

@keyframes eq {
  0%,
  100% {
    transform: scaleY(0.45);
  }
  50% {
    transform: scaleY(1);
  }
}

.row-cover {
  position: relative;
  width: 44px;
  height: 44px;
  border-radius: 9px;
  overflow: hidden;
  cursor: pointer;
  background: rgba(255, 255, 255, 0.05);
}

.row-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.4s var(--ease);
}

.song-row:hover .row-cover img {
  transform: scale(1.08);
}

.cover-mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgba(4, 6, 14, 0.55);
  opacity: 0;
  transition: opacity 0.2s;
  color: #fff;
}

.song-row:hover .cover-mask {
  opacity: 1;
}

.row-main {
  min-width: 0;
  cursor: pointer;
}

.row-title {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.row-title strong {
  font-size: 14px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color 0.2s;
}

.song-row.current .row-title strong {
  color: #d8ccff;
}

.song-row:hover .row-title strong {
  color: #fff;
}

.tag {
  flex-shrink: 0;
  font-size: 10px;
  padding: 2px 6px;
  border-radius: 4px;
  color: var(--text-faint);
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
}

.row-sub {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-dim);
  min-width: 0;
}

.artist-link {
  color: var(--text-dim);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color 0.2s;
}

.artist-link:hover {
  color: var(--cyan);
}

.dot {
  color: var(--text-faint);
}

.row-album {
  font-size: 12.5px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.row-duration {
  font-size: 12.5px;
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.row-ops {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 2px;
  opacity: 0;
  transition: opacity 0.2s;
}

.song-row:hover .row-ops,
.song-row.current .row-ops {
  opacity: 1;
}

.op {
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-faint);
  transition: color 0.18s, background 0.18s, transform 0.18s;
}

.op:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.08);
}

.op.liked {
  color: #fb7185;
}

.op.liked:hover {
  color: #fda4af;
}

.op.danger:hover {
  color: #fca5a5;
  background: rgba(248, 113, 113, 0.12);
}

/* ------------------------------------------------------------ 本地导入歌曲 */
.song-row.local {
  grid-template-columns: 38px 44px minmax(0, 2.2fr) minmax(0, 1fr) 52px 44px;
}

.song-row.local .row-ops {
  opacity: 1;
}

.local-tag {
  color: var(--cyan);
  border-color: rgba(125, 211, 252, 0.32);
  background: rgba(125, 211, 252, 0.1);
}

.artist-plain {
  color: var(--text-dim);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

@media (max-width: 980px) {
  .song-row,
  .song-row.removable {
    grid-template-columns: 34px 44px minmax(0, 1fr) 52px 78px;
  }

  .song-row.local {
    grid-template-columns: 34px 44px minmax(0, 1fr) 52px 44px;
  }

  .row-album {
    display: none;
  }
}

@media (max-width: 640px) {
  .song-row,
  .song-row.removable {
    grid-template-columns: 28px 40px minmax(0, 1fr) 44px;
    gap: 9px;
    padding: 8px 6px;
  }

  .row-ops {
    display: none;
  }

  .row-sub {
    white-space: nowrap;
    overflow: hidden;
  }

  .row-sub .dot,
  .row-sub .faint {
    display: none;
  }

  .row-cover {
    width: 40px;
    height: 40px;
  }

  .row-duration {
    font-size: 11.5px;
  }

  .song-row.local {
    grid-template-columns: 28px 40px minmax(0, 1fr) 40px;
  }

  .song-row.local .row-duration {
    display: none;
  }

  .song-row.local .row-ops {
    display: flex;
    opacity: 1;
  }

  .song-row.local .op {
    width: 36px;
    height: 36px;
  }
}

.level-tag.is-vip {
  color: #f5d76e;
  border-color: rgba(245, 215, 110, 0.35);
  background: rgba(245, 215, 110, 0.1);
}

.level-tag.is-svip {
  color: #e8cfff;
  border-color: rgba(216, 167, 255, 0.4);
  background: linear-gradient(120deg, rgba(216, 167, 255, 0.16), rgba(133, 230, 255, 0.1));
}

.lock-tag {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: #f5d76e;
  border-color: rgba(245, 215, 110, 0.35);
  background: rgba(245, 215, 110, 0.1);
}
</style>
