<script setup>
import { computed } from 'vue'
import { usePlayerStore } from '@/stores/player'
import { useLibraryStore } from '@/stores/library'
import { usePreviewStore } from '@/stores/preview'
import { formatTime, formatCount } from '@/utils/format'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  song: { type: Object, required: true },
  showArtist: { type: Boolean, default: true },
  showDislike: { type: Boolean, default: false },
  showPreview: { type: Boolean, default: false }
})

const emit = defineEmits(['play', 'dislike'])
const player = usePlayerStore()
const library = useLibraryStore()
const preview = usePreviewStore()

const isCurrent = computed(() => player.current?.id === props.song.id)
const favorited = computed(() => library.isFavorite(props.song.id))
const isPreviewing = computed(() => preview.songId === props.song.id)
const previewPlaying = computed(() => isPreviewing.value && preview.playing)
const previewPercent = computed(() => (isPreviewing.value ? preview.progress * 100 : 0))
</script>

<template>
  <article class="song-card" :class="{ current: isCurrent }" @click="emit('play', song)">
    <div class="card-cover">
      <img :src="song.coverUrl" :alt="song.title" loading="lazy" />
      <div class="card-shade" />
      <button
        v-if="showDislike"
        class="card-dislike"
        title="不感兴趣"
        aria-label="不感兴趣"
        @click.stop="emit('dislike', song)"
      >
        <AppIcon name="close" :size="14" />
      </button>
      <button
        v-if="showPreview"
        class="card-preview"
        :class="{ playing: previewPlaying }"
        :title="previewPlaying ? '暂停试听' : '试听 30 秒'"
        @click.stop="preview.toggle(song)"
      >
        <AppIcon :name="previewPlaying ? 'pause' : 'headphones'" :size="12" />
        <span>{{ previewPlaying ? '暂停' : '试听' }}</span>
      </button>
      <button class="card-play" :class="{ playing: isCurrent && player.playing }">
        <AppIcon :name="isCurrent && player.playing ? 'pause' : 'play'" :size="18" filled />
      </button>
      <span v-if="song.songLevel === 2" class="card-level is-svip">SVIP</span>
      <span v-else-if="song.songLevel === 1" class="card-level is-vip">VIP</span>
      <span class="card-time">{{ formatTime(song.duration) }}</span>
      <button class="card-heart" :class="{ liked: favorited }" @click.stop="$emit('favorite', song)">
        <AppIcon :name="favorited ? 'heart-filled' : 'heart'" :size="15" />
      </button>
      <span
        v-if="isPreviewing"
        class="card-preview-progress"
        :style="{ width: previewPercent + '%' }"
      />
    </div>
    <div class="card-info">
      <h4 :title="song.title">{{ song.title }}</h4>
      <p v-if="showArtist">{{ song.artistName }}</p>
      <span class="card-meta">{{ formatCount(song.playCount) }} 播放</span>
    </div>
  </article>
</template>

<style scoped>
.song-card {
  cursor: pointer;
  min-width: 0;
}

.card-cover {
  position: relative;
  aspect-ratio: 1;
  border-radius: 16px;
  overflow: hidden;
  background: rgba(255, 255, 255, 0.04);
  box-shadow: 0 20px 40px -26px rgba(0, 0, 0, 0.9);
  transition: transform 0.4s var(--ease), box-shadow 0.4s var(--ease);
}

.song-card:hover .card-cover {
  transform: translateY(-6px);
  box-shadow: 0 34px 60px -30px rgba(0, 0, 0, 1), 0 0 0 1px rgba(167, 139, 250, 0.25);
}

.card-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.6s var(--ease);
}

.song-card:hover .card-cover img {
  transform: scale(1.06);
}

.card-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, transparent 50%, rgba(3, 4, 10, 0.55) 100%);
  opacity: 0.8;
}

.card-preview {
  position: absolute;
  left: 12px;
  bottom: 44px;
  height: 28px;
  padding: 0 10px;
  border-radius: 99px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
  color: #fff;
  background: rgba(6, 8, 16, 0.55);
  border: 1px solid rgba(255, 255, 255, 0.18);
  backdrop-filter: blur(8px);
  opacity: 0.82;
  transition: opacity 0.22s, background 0.22s, border-color 0.22s, color 0.22s;
}

.card-preview:hover {
  opacity: 1;
  background: rgba(6, 8, 16, 0.74);
  border-color: rgba(125, 211, 252, 0.6);
}

.card-preview.playing {
  color: #080a14;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
  border-color: transparent;
  opacity: 1;
}

.card-preview-progress {
  position: absolute;
  left: 0;
  bottom: 0;
  height: 3px;
  border-radius: 0 3px 3px 0;
  background: linear-gradient(90deg, #7dd3fc, #a78bfa 60%, #f472b6);
  box-shadow: 0 0 10px rgba(167, 139, 250, 0.65);
  transition: width 0.2s linear;
  pointer-events: none;
}

.card-dislike {
  position: absolute;
  top: 10px;
  left: 10px;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: rgba(255, 255, 255, 0.82);
  background: rgba(6, 8, 16, 0.5);
  backdrop-filter: blur(8px);
  opacity: 0.7;
  transition: opacity 0.22s, color 0.2s, background 0.2s, transform 0.2s;
}

.card-dislike:hover {
  opacity: 1;
  color: #fff;
  background: rgba(239, 68, 68, 0.62);
  transform: scale(1.06);
}

.song-card:hover .card-dislike {
  opacity: 1;
}

.card-play {
  position: absolute;
  right: 12px;
  bottom: 12px;
  width: 42px;
  height: 42px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #07080f;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
  box-shadow: 0 12px 26px -10px rgba(167, 139, 250, 0.9);
  /* 触屏没有 hover：默认直接显示，否则手机上「看不见但点得着」 */
  opacity: 1;
  transform: translateY(0) scale(1);
  transition: all 0.3s var(--ease);
}

/* 只有真正支持 hover 的设备才做「hover 才显示」的桌面交互 */
@media (hover: hover) and (pointer: fine) {
  .card-play {
    opacity: 0;
    transform: translateY(8px) scale(0.9);
  }

  .song-card:hover .card-play,
  .song-card:focus-within .card-play {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}

.card-play.playing {
  opacity: 1;
  transform: translateY(0) scale(1);
}

.card-time {
  position: absolute;
  left: 12px;
  bottom: 14px;
  font-size: 11px;
  padding: 3px 7px;
  border-radius: 6px;
  color: rgba(255, 255, 255, 0.85);
  background: rgba(6, 8, 16, 0.6);
  backdrop-filter: blur(8px);
  opacity: 1;
  transition: opacity 0.25s;
}

@media (hover: hover) and (pointer: fine) {
  .card-time {
    opacity: 0;
  }

  .song-card:hover .card-time {
    opacity: 1;
  }
}

.card-heart {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: rgba(255, 255, 255, 0.85);
  background: rgba(6, 8, 16, 0.5);
  backdrop-filter: blur(8px);
  opacity: 1;
  transition: opacity 0.25s, color 0.2s, transform 0.2s;
}

@media (hover: hover) and (pointer: fine) {
  .card-heart {
    opacity: 0;
  }

  .song-card:hover .card-heart {
    opacity: 1;
  }
}

.card-heart:hover {
  transform: scale(1.08);
}

.card-heart.liked {
  color: #fb7185;
}

.card-info {
  padding: 12px 4px 0;
  min-width: 0;
}

.card-info h4 {
  font-size: 14px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.song-card.current .card-info h4 {
  color: #d8ccff;
}

.card-info p {
  margin-top: 5px;
  font-size: 12px;
  color: var(--text-dim);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.card-meta {
  display: block;
  margin-top: 4px;
  font-size: 11px;
  color: var(--text-faint);
}

.card-level {
  position: absolute;
  top: 12px;
  left: 46px;
  z-index: 3;
  padding: 2px 7px;
  border-radius: 99px;
  font-size: 9.5px;
  font-weight: 800;
  letter-spacing: 0.05em;
  backdrop-filter: blur(8px);
}

.card-level.is-vip {
  color: #f5d76e;
  background: rgba(20, 16, 4, 0.55);
  border: 1px solid rgba(245, 215, 110, 0.4);
}

.card-level.is-svip {
  color: #f1e3ff;
  background: linear-gradient(120deg, rgba(80, 30, 120, 0.7), rgba(20, 70, 100, 0.65));
  border: 1px solid rgba(216, 167, 255, 0.5);
}
</style>
