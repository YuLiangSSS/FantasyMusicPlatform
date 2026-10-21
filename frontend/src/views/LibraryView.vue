<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { libraryApi } from '@/api/library'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { usePlayerStore } from '@/stores/player'
import { useToastStore } from '@/stores/toast'
import { formatCount, greeting } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import SongRow from '@/components/SongRow.vue'
import PlaylistCard from '@/components/PlaylistCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import BaseModal from '@/components/BaseModal.vue'

const router = useRouter()
const userStore = useUserStore()
const library = useLibraryStore()
const player = usePlayerStore()
const toast = useToastStore()

const activeTab = ref('favorites')
const tabs = [
  { key: 'favorites', label: '收藏的单曲' },
  { key: 'playlists', label: '我的歌单' },
  { key: 'recent', label: '最近播放' }
]

const favorites = ref([])
const favoriteTotal = ref(0)
const favoritePage = ref(1)
const favoritesLoading = ref(false)
const recent = ref([])
const recentLoading = ref(false)
const stats = ref({ favoriteCount: 0, playlistCount: 0, playlistSongCount: 0 })

const createOpen = ref(false)
const createForm = ref({ name: '', description: '', isPublic: true })
const creating = ref(false)

const hasMoreFavorites = computed(() => favorites.value.length < favoriteTotal.value)

async function loadFavorites(reset = true) {
  favoritesLoading.value = true
  if (reset) favoritePage.value = 1
  try {
    const data = await libraryApi.favoriteList({ page: favoritePage.value, size: 20 })
    const records = data?.records || []
    favorites.value = reset ? records : [...favorites.value, ...records]
    favoriteTotal.value = data?.total || 0
  } catch (e) {
    toast.error(e.message || '收藏加载失败')
  } finally {
    favoritesLoading.value = false
  }
}

async function loadMoreFavorites() {
  favoritePage.value += 1
  await loadFavorites(false)
}

async function loadRecent() {
  recentLoading.value = true
  try {
    recent.value = (await libraryApi.recentPlays(30)) || []
  } catch {
    recent.value = []
  } finally {
    recentLoading.value = false
  }
}

async function loadStats() {
  try {
    stats.value = (await libraryApi.stats()) || stats.value
  } catch {
    /* ignore */
  }
}

function playFavorites(song) {
  player.playSong(song, favorites.value)
}

function playRecent(song) {
  player.playSong(song, recent.value)
}

async function playPlaylist(playlist) {
  try {
    const songs = await libraryApi.playlistSongs(playlist.id)
    if (!songs?.length) {
      toast.info('这个歌单还没有歌曲')
      return
    }
    player.playQueue(songs, 0)
  } catch (e) {
    toast.error(e.message || '歌单加载失败')
  }
}

function openPlaylist(playlist) {
  router.push(`/playlist/${playlist.id}`)
}

function openCreate() {
  createForm.value = { name: '', description: '', isPublic: true }
  createOpen.value = true
}

async function submitCreate() {
  const name = createForm.value.name.trim()
  if (!name) {
    toast.info('请输入歌单名称')
    return
  }
  creating.value = true
  try {
    const playlist = await library.createPlaylist({
      name,
      description: createForm.value.description.trim(),
      isPublic: createForm.value.isPublic
    })
    toast.success('歌单创建成功')
    createOpen.value = false
    activeTab.value = 'playlists'
    await loadStats()
    router.push(`/playlist/${playlist.id}`)
  } catch (e) {
    toast.error(e.message || '创建失败')
  } finally {
    creating.value = false
  }
}

function removeFavorite(song) {
  library.toggleFavorite(song).then(() => {
    favorites.value = favorites.value.filter((item) => item.id !== song.id)
    favoriteTotal.value = Math.max(0, favoriteTotal.value - 1)
    loadStats()
  })
}

onMounted(async () => {
  await Promise.all([loadFavorites(), loadRecent(), library.loadPlaylists(), loadStats()])
})
</script>

<template>
  <div class="library-page page">
    <div class="container">
      <header class="lib-head">
        <div class="lib-greeting">
          <p class="lib-eyebrow">MY MUSIC · 私人星图</p>
          <h1>{{ greeting() }}，{{ userStore.displayName }}</h1>
          <p class="lib-desc">这里收藏着你听过的宇宙碎片，愿它们在你需要的时候再次亮起。</p>
        </div>
        <div class="lib-actions">
          <button class="btn btn-primary" @click="openCreate">
            <AppIcon name="plus" :size="16" />
            新建歌单
          </button>
        </div>
      </header>

      <div class="stats-row">
        <div class="stat-card">
          <span class="stat-icon cyan"><AppIcon name="heart" :size="18" /></span>
          <div>
            <strong>{{ stats.favoriteCount }}</strong>
            <em>收藏单曲</em>
          </div>
        </div>
        <div class="stat-card">
          <span class="stat-icon violet"><AppIcon name="queue" :size="18" /></span>
          <div>
            <strong>{{ stats.playlistCount }}</strong>
            <em>创建歌单</em>
          </div>
        </div>
        <div class="stat-card">
          <span class="stat-icon pink"><AppIcon name="music" :size="18" /></span>
          <div>
            <strong>{{ stats.playlistSongCount }}</strong>
            <em>歌单收录</em>
          </div>
        </div>
        <div class="stat-card wide">
          <span class="stat-icon"><AppIcon name="clock" :size="18" /></span>
          <div>
            <strong>{{ recent.length }}</strong>
            <em>最近播放</em>
          </div>
          <span class="stat-hint">数据来自播放埋点，为后续「猜你喜欢」蓄力</span>
        </div>
      </div>

      <nav class="tabs">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          class="tab"
          :class="{ active: activeTab === tab.key }"
          @click="activeTab = tab.key"
        >
          {{ tab.label }}
        </button>
      </nav>

      <!-- 收藏 -->
      <section v-if="activeTab === 'favorites'" class="tab-panel">
        <div v-if="favoritesLoading && !favorites.length" class="panel-loading">
          <div v-for="i in 6" :key="i" class="skeleton row-skeleton" />
        </div>
        <template v-else-if="favorites.length">
          <div class="panel-meta">共 {{ favoriteTotal }} 首 · 双击歌手名可进入主页</div>
          <div class="song-list">
            <SongRow
              v-for="(song, index) in favorites"
              :key="song.id"
              :song="song"
              :index="index"
              @play="playFavorites"
              @remove="removeFavorite"
            />
          </div>
          <div v-if="hasMoreFavorites" class="load-more">
            <button class="btn btn-ghost btn-sm" :disabled="favoritesLoading" @click="loadMoreFavorites">
              {{ favoritesLoading ? '加载中…' : '加载更多' }}
            </button>
          </div>
        </template>
        <EmptyState
          v-else
          icon="heart"
          title="还没有收藏任何歌曲"
          description="在任意歌曲上点亮红心，它就会出现在这里，陪你度过每个夜晚。"
        >
          <router-link to="/" class="btn btn-primary btn-sm">去发现音乐</router-link>
        </EmptyState>
      </section>

      <!-- 歌单 -->
      <section v-else-if="activeTab === 'playlists'" class="tab-panel">
        <div class="playlist-grid">
          <PlaylistCard create @open="openCreate" />
          <PlaylistCard
            v-for="playlist in library.playlists"
            :key="playlist.id"
            :playlist="playlist"
            @open="openPlaylist"
            @play="playPlaylist"
          />
        </div>
        <EmptyState
          v-if="!library.playlists.length"
          icon="queue"
          title="还没有创建歌单"
          description="把喜欢的歌分门别类地收藏起来，比如「深夜星海」「通勤地铁」。"
        >
          <button class="btn btn-primary btn-sm" @click="openCreate">创建第一个歌单</button>
        </EmptyState>
      </section>

      <!-- 最近播放 -->
      <section v-else class="tab-panel">
        <div v-if="recentLoading" class="panel-loading">
          <div v-for="i in 5" :key="i" class="skeleton row-skeleton" />
        </div>
        <template v-else-if="recent.length">
          <div class="panel-meta">按最近播放时间排序，最多展示 30 首</div>
          <div class="song-list">
            <SongRow
              v-for="(song, index) in recent"
              :key="song.id"
              :song="song"
              :index="index"
              @play="playRecent"
            />
          </div>
        </template>
        <EmptyState
          v-else
          icon="clock"
          title="还没有播放记录"
          description="播放任意一首歌，这里就会留下你的星际航线。"
        >
          <router-link to="/" class="btn btn-primary btn-sm">去听第一首</router-link>
        </EmptyState>
      </section>
    </div>

    <BaseModal v-model="createOpen" title="新建歌单" subtitle="给这段星海旅程起一个名字" width="440px">
      <div class="create-form">
        <div class="field">
          <label class="field-label">歌单名称</label>
          <input v-model="createForm.name" class="input" maxlength="30" placeholder="例如：深夜星海" @keyup.enter="submitCreate" />
        </div>
        <div class="field">
          <label class="field-label">歌单简介</label>
          <textarea v-model="createForm.description" class="input" rows="3" maxlength="200" placeholder="写点什么，让这个歌单更有故事" />
        </div>
        <label class="switch-row">
          <input v-model="createForm.isPublic" type="checkbox" />
          <span>公开歌单（其他人也可以查看）</span>
        </label>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="createOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="creating" @click="submitCreate">
          {{ creating ? '创建中…' : '创建歌单' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.lib-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  padding: 20px 0 34px;
  border-bottom: 1px solid var(--line);
}

.lib-eyebrow {
  font-size: 10.5px;
  letter-spacing: 0.32em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.lib-greeting h1 {
  margin-top: 14px;
  font-size: clamp(26px, 3.4vw, 38px);
  font-weight: 800;
  letter-spacing: -0.02em;
}

.lib-desc {
  margin-top: 12px;
  font-size: 13px;
  color: var(--text-faint);
  max-width: 540px;
  line-height: 1.8;
}

.stats-row {
  display: grid;
  grid-template-columns: repeat(3, 1fr) 1.6fr;
  gap: 14px;
  margin-top: 28px;
}

.stat-card {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 18px 20px;
  border-radius: 16px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.028);
}

.stat-icon {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: 12px;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.06);
  flex-shrink: 0;
}

.stat-icon.cyan {
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.12);
}

.stat-icon.violet {
  color: var(--violet);
  background: rgba(167, 139, 250, 0.12);
}

.stat-icon.pink {
  color: var(--pink);
  background: rgba(244, 114, 182, 0.12);
}

.stat-card strong {
  display: block;
  font-size: 22px;
  font-weight: 800;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.stat-card em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
}

.stat-hint {
  margin-left: auto;
  font-size: 11px;
  color: var(--text-faint);
}

.tabs {
  display: flex;
  gap: 6px;
  margin-top: 38px;
  border-bottom: 1px solid var(--line);
}

.tab {
  position: relative;
  padding: 12px 22px;
  font-size: 14px;
  color: var(--text-dim);
  transition: color 0.2s, background 0.2s;
  border-radius: 10px 10px 0 0;
}

.tab:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.04);
}

.tab.active {
  color: var(--text);
  font-weight: 600;
}

.tab.active::after {
  content: '';
  position: absolute;
  left: 18px;
  right: 18px;
  bottom: -1px;
  height: 2px;
  border-radius: 2px;
  background: var(--accent-gradient);
}

.tab-panel {
  padding-top: 22px;
}

.panel-meta {
  font-size: 12px;
  color: var(--text-faint);
  padding: 0 8px 12px;
}

.song-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.row-skeleton {
  height: 62px;
  margin-bottom: 8px;
}

.panel-loading {
  padding: 4px 0;
}

.load-more {
  display: flex;
  justify-content: center;
  margin-top: 22px;
}

.playlist-grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 28px 20px;
}

.create-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.switch-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
  color: var(--text-dim);
  cursor: pointer;
}

.switch-row input {
  width: 16px;
  height: 16px;
  accent-color: #a78bfa;
}

@media (max-width: 1200px) {
  .stats-row {
    grid-template-columns: repeat(2, 1fr);
  }

  .playlist-grid {
    grid-template-columns: repeat(4, 1fr);
  }
}

@media (max-width: 820px) {
  .lib-head {
    flex-direction: column;
    align-items: flex-start;
  }

  .playlist-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
