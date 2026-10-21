<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { musicApi } from '@/api/music'
import { usePlayerStore } from '@/stores/player'
import { useToastStore } from '@/stores/toast'
import { formatCount, initialOf } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import SongRow from '@/components/SongRow.vue'
import EmptyState from '@/components/EmptyState.vue'

const route = useRoute()
const router = useRouter()
const player = usePlayerStore()
const toast = useToastStore()

const loading = ref(true)
const artist = ref(null)
const hotSongs = ref([])
const albums = ref([])
const albumOpen = ref(null)
const albumSongs = ref([])

const artistId = computed(() => Number(route.params.id))

async function load() {
  loading.value = true
  albumOpen.value = null
  albumSongs.value = []
  try {
    const data = await musicApi.artist(artistId.value)
    artist.value = data.artist
    hotSongs.value = data.hotSongs || []
    albums.value = data.albums || []
  } catch (e) {
    toast.error(e.message || '歌手信息加载失败')
    router.replace('/')
  } finally {
    loading.value = false
  }
}

function playAll(index = 0) {
  if (!hotSongs.value.length) return
  player.playQueue(hotSongs.value, index)
}

function playSong(song) {
  const index = hotSongs.value.findIndex((item) => item.id === song.id)
  player.playQueue(hotSongs.value, Math.max(index, 0))
}

async function openAlbum(album) {
  if (albumOpen.value === album.id) {
    albumOpen.value = null
    return
  }
  try {
    const detail = await musicApi.album(album.id)
    albumSongs.value = detail.songs || []
    albumOpen.value = album.id
  } catch (e) {
    toast.error(e.message || '专辑加载失败')
  }
}

function playAlbum(index = 0) {
  if (!albumSongs.value.length) return
  player.playQueue(albumSongs.value, index)
}

watch(artistId, () => load())
onMounted(load)
</script>

<template>
  <div class="artist-page page">
    <div v-if="loading" class="container loading-block">
      <span class="loader" />
      <p>正在连接这位音乐人的频道…</p>
    </div>

    <template v-else-if="artist">
      <section class="artist-hero">
        <div class="hero-bg" :style="{ backgroundImage: `url(${artist.coverUrl})` }" />
        <div class="hero-veil" />
        <div class="container hero-content">
          <div class="artist-face">
            <img v-if="artist.avatarUrl" :src="artist.avatarUrl" :alt="artist.name" />
            <span v-else>{{ initialOf(artist.name) }}</span>
          </div>
          <div class="artist-info">
            <p class="artist-eyebrow">ARTIST · 音乐人</p>
            <h1>{{ artist.name }}</h1>
            <div class="artist-tags">
              <span class="badge">{{ artist.genre }}</span>
              <span class="muted">{{ artist.region }}</span>
              <span class="dot">·</span>
              <span class="muted">{{ formatCount(artist.followerCount) }} 粉丝</span>
              <span class="dot">·</span>
              <span class="muted">{{ artist.songCount }} 首作品</span>
            </div>
            <p class="artist-bio">{{ artist.bio }}</p>
            <div class="artist-actions">
              <button class="btn btn-primary" @click="playAll(0)">
                <AppIcon name="play" :size="16" filled />
                播放热门
              </button>
              <button class="btn btn-ghost" @click="router.back()">
                <AppIcon name="chevron-left" :size="15" />
                返回
              </button>
            </div>
          </div>
        </div>
      </section>

      <div class="container">
        <section class="section">
          <div class="section-head">
            <div>
              <h2 class="section-title">热门单曲</h2>
              <p class="section-sub">按播放量排序</p>
            </div>
          </div>
          <div v-if="hotSongs.length" class="song-list">
            <SongRow
              v-for="(song, index) in hotSongs"
              :key="song.id"
              :song="song"
              :index="index"
              @play="playSong"
            />
          </div>
          <EmptyState v-else title="暂无作品" description="这位音乐人还没有发布歌曲。" />
        </section>

        <section v-if="albums.length" class="section">
          <div class="section-head">
            <div>
              <h2 class="section-title">专辑</h2>
              <p class="section-sub">点击专辑查看曲目</p>
            </div>
          </div>

          <div class="album-grid">
            <button
              v-for="album in albums"
              :key="album.id"
              class="album-card"
              :class="{ active: albumOpen === album.id }"
              @click="openAlbum(album)"
            >
              <span class="album-cover">
                <img :src="album.coverUrl" :alt="album.title" loading="lazy" />
                <span class="album-play"><AppIcon name="play" :size="15" filled /></span>
              </span>
              <strong>{{ album.title }}</strong>
              <em>{{ album.releaseDate }} · {{ album.songCount }} 首</em>
            </button>
          </div>

          <transition name="fade">
            <div v-if="albumOpen" class="album-songs">
              <div class="album-songs-head">
                <div>
                  <h3>{{ albums.find((a) => a.id === albumOpen)?.title }}</h3>
                  <p>{{ albums.find((a) => a.id === albumOpen)?.description }}</p>
                </div>
                <button class="btn btn-primary btn-sm" @click="playAlbum(0)">
                  <AppIcon name="play" :size="14" filled />
                  播放专辑
                </button>
              </div>
              <SongRow
                v-for="(song, index) in albumSongs"
                :key="song.id"
                :song="song"
                :index="index"
                @play="playAlbum(index)"
              />
            </div>
          </transition>
        </section>
      </div>
    </template>
  </div>
</template>

<style scoped>
.loading-block {
  min-height: 60vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
  color: var(--text-faint);
  font-size: 13px;
}

.loader {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  border: 2px solid rgba(255, 255, 255, 0.1);
  border-top-color: var(--violet);
  animation: spin 0.9s linear infinite;
}

.artist-hero {
  position: relative;
  padding: calc(var(--header-height) + 40px) 0 42px;
  overflow: hidden;
  isolation: isolate;
}

.hero-bg {
  position: absolute;
  inset: -20% 0 -10%;
  background-size: cover;
  background-position: center 30%;
  filter: blur(70px) brightness(0.4) saturate(140%);
  opacity: 0.75;
  z-index: 0;
}

.hero-veil {
  position: absolute;
  inset: 0;
  z-index: 1;
  background: linear-gradient(180deg, rgba(5, 6, 13, 0.35), rgba(5, 6, 13, 0.92) 72%, var(--bg));
}

.hero-content {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 40px;
}

.artist-face {
  width: 176px;
  height: 176px;
  border-radius: 50%;
  overflow: hidden;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  font-size: 56px;
  font-weight: 800;
  color: #fff;
  background: linear-gradient(135deg, rgba(167, 139, 250, 0.7), rgba(56, 189, 248, 0.5));
  box-shadow: 0 0 0 1px rgba(255, 255, 255, 0.14), 0 30px 70px -30px rgba(0, 0, 0, 0.95), 0 0 60px rgba(167, 139, 250, 0.3);
}

.artist-face img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.artist-eyebrow {
  font-size: 10.5px;
  letter-spacing: 0.3em;
  color: var(--text-faint);
}

.artist-info h1 {
  margin-top: 12px;
  font-size: clamp(32px, 4.6vw, 52px);
  font-weight: 800;
  letter-spacing: -0.02em;
}

.artist-tags {
  margin-top: 14px;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
  flex-wrap: wrap;
}

.dot {
  color: var(--text-faint);
}

.artist-bio {
  margin-top: 16px;
  max-width: 620px;
  font-size: 13.5px;
  line-height: 1.85;
  color: var(--text-dim);
}

.artist-actions {
  margin-top: 24px;
  display: flex;
  gap: 12px;
}

.song-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.album-grid {
  display: grid;
  grid-template-columns: repeat(8, 1fr);
  gap: 22px 18px;
}

.album-card {
  text-align: left;
  min-width: 0;
}

.album-cover {
  position: relative;
  display: block;
  aspect-ratio: 1;
  border-radius: 14px;
  overflow: hidden;
  margin-bottom: 10px;
  transition: transform 0.35s var(--ease), box-shadow 0.35s var(--ease);
}

.album-card:hover .album-cover,
.album-card.active .album-cover {
  transform: translateY(-4px);
  box-shadow: 0 24px 44px -26px rgba(0, 0, 0, 1), 0 0 0 1px rgba(167, 139, 250, 0.4);
}

.album-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.album-play {
  position: absolute;
  right: 10px;
  bottom: 10px;
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #07080f;
  background: rgba(255, 255, 255, 0.92);
  opacity: 0;
  transform: scale(0.9);
  transition: all 0.25s;
}

.album-card:hover .album-play,
.album-card.active .album-play {
  opacity: 1;
  transform: scale(1);
}

.album-card strong {
  display: block;
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.album-card em {
  display: block;
  margin-top: 4px;
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.album-songs {
  margin-top: 24px;
  padding: 22px 18px 14px;
  border-radius: 18px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.025);
}

.album-songs-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 14px;
  padding: 0 8px;
}

.album-songs-head h3 {
  font-size: 16px;
  font-weight: 700;
}

.album-songs-head p {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-faint);
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.3s, transform 0.3s;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
  transform: translateY(-8px);
}

@media (max-width: 1100px) {
  .album-grid {
    grid-template-columns: repeat(4, 1fr);
  }
}

@media (max-width: 760px) {
  .hero-content {
    flex-direction: column;
    align-items: flex-start;
  }

  .artist-face {
    width: 128px;
    height: 128px;
  }

  .album-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
