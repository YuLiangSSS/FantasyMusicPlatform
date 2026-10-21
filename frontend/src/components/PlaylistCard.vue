<script setup>
import { computed } from 'vue'
import { initialOf } from '@/utils/format'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  playlist: { type: Object, required: true },
  create: { type: Boolean, default: false }
})

const emit = defineEmits(['open', 'play'])

const seed = computed(() => {
  const text = props.playlist.name || '幻乐'
  let hash = 0
  for (let i = 0; i < text.length; i++) hash = (hash * 37 + text.charCodeAt(i)) % 360
  return hash
})
</script>

<template>
  <article v-if="create" class="playlist-card create" @click="emit('open')">
    <div class="create-cover">
      <span class="plus"><AppIcon name="plus" :size="26" /></span>
      <span>新建歌单</span>
    </div>
  </article>
  <article v-else class="playlist-card" @click="emit('open', playlist)">
    <div class="pl-cover">
      <img v-if="playlist.coverUrl" :src="playlist.coverUrl" :alt="playlist.name" loading="lazy" />
      <div v-else class="pl-fallback" :style="{ '--seed': seed + 'deg' }">
        <span>{{ initialOf(playlist.name) }}</span>
        <i class="glow" />
      </div>
      <div class="pl-shade" />
      <button class="pl-play" @click.stop="emit('play', playlist)">
        <AppIcon name="play" :size="17" filled />
      </button>
      <span class="pl-count"><AppIcon name="music" :size="12" /> {{ playlist.songCount ?? 0 }}</span>
    </div>
    <div class="pl-info">
      <h4>{{ playlist.name }}</h4>
      <p>{{ playlist.description || '还没有写简介' }}</p>
    </div>
  </article>
</template>

<style scoped>
.playlist-card {
  cursor: pointer;
  min-width: 0;
}

.pl-cover {
  position: relative;
  aspect-ratio: 1;
  border-radius: 18px;
  overflow: hidden;
  background: rgba(255, 255, 255, 0.04);
  transition: transform 0.4s var(--ease), box-shadow 0.4s var(--ease);
}

.playlist-card:hover .pl-cover {
  transform: translateY(-6px);
  box-shadow: 0 34px 60px -30px rgba(0, 0, 0, 1), 0 0 0 1px rgba(125, 211, 252, 0.25);
}

.pl-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.pl-fallback {
  position: relative;
  width: 100%;
  height: 100%;
  display: grid;
  place-items: center;
  background:
    radial-gradient(circle at 30% 25%, rgba(255, 255, 255, 0.18), transparent 55%),
    linear-gradient(var(--seed), rgba(76, 60, 122, 0.9), rgba(20, 34, 56, 0.95));
}

.pl-fallback span {
  position: relative;
  z-index: 1;
  font-size: 44px;
  font-weight: 800;
  color: rgba(255, 255, 255, 0.85);
  text-shadow: 0 8px 30px rgba(0, 0, 0, 0.5);
}

.pl-fallback .glow {
  position: absolute;
  width: 60%;
  height: 60%;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(167, 139, 250, 0.55), transparent 70%);
  filter: blur(18px);
}

.pl-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, transparent 55%, rgba(3, 4, 10, 0.5));
}

.pl-play {
  position: absolute;
  right: 12px;
  bottom: 12px;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #07080f;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
  box-shadow: 0 12px 26px -10px rgba(167, 139, 250, 0.9);
  opacity: 0;
  transform: translateY(8px);
  transition: all 0.3s var(--ease);
}

.playlist-card:hover .pl-play {
  opacity: 1;
  transform: translateY(0);
}

.pl-count {
  position: absolute;
  left: 12px;
  bottom: 14px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  padding: 3px 8px;
  border-radius: 99px;
  color: rgba(255, 255, 255, 0.88);
  background: rgba(6, 8, 16, 0.55);
  backdrop-filter: blur(8px);
}

.pl-info {
  padding: 12px 4px 0;
  min-width: 0;
}

.pl-info h4 {
  font-size: 14px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.pl-info p {
  margin-top: 5px;
  font-size: 12px;
  color: var(--text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.playlist-card.create .create-cover {
  aspect-ratio: 1;
  border-radius: 18px;
  border: 1px dashed rgba(255, 255, 255, 0.18);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--text-faint);
  font-size: 13px;
  background: rgba(255, 255, 255, 0.02);
  transition: all 0.3s var(--ease);
}

.playlist-card.create:hover .create-cover {
  color: var(--text);
  border-color: rgba(167, 139, 250, 0.45);
  background: rgba(167, 139, 250, 0.06);
}

.plus {
  width: 46px;
  height: 46px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
}
</style>
