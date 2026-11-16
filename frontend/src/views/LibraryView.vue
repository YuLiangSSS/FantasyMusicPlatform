<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { libraryApi } from '@/api/library'
import http from '@/api/http'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { usePlayerStore } from '@/stores/player'
import { useLocalMusicStore } from '@/stores/localMusic'
import { useToastStore } from '@/stores/toast'
import { greeting } from '@/utils/format'
import { formatFileSize } from '@/utils/localMusic'
import AppIcon from '@/components/AppIcon.vue'
import SongRow from '@/components/SongRow.vue'
import PlaylistCard from '@/components/PlaylistCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import BaseModal from '@/components/BaseModal.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import ImageUploadInput from '@/components/ImageUploadInput.vue'

const router = useRouter()
const userStore = useUserStore()
const library = useLibraryStore()
const player = usePlayerStore()
const localStore = useLocalMusicStore()
const toast = useToastStore()

const activeTab = ref('favorites')
const tabs = [
  { key: 'favorites', label: '收藏的单曲' },
  { key: 'playlists', label: '我的歌单' },
  // SVC-04：歌单收藏
  { key: 'favoritePlaylists', label: '收藏的歌单' },
  { key: 'discover', label: '发现歌单' },
  { key: 'purchased', label: '已购单曲' },
  { key: 'recent', label: '最近播放' },
  { key: 'blocked', label: '屏蔽管理' },
  { key: 'downloads', label: '我的下载' },
  { key: 'local', label: '本地音乐' }
]

const favorites = ref([])
const favoriteTotal = ref(0)
const favoritePage = ref(1)
const favoritesLoading = ref(false)
const recent = ref([])
const recentLoading = ref(false)
const stats = ref({ favoriteCount: 0, playlistCount: 0, playlistSongCount: 0 })

/* ------------------------------------------------------------ 播放历史管理（PLAY-06） */
const historyItems = ref([])
const historyTotal = ref(0)
const historyPage = ref(1)
const historySize = 20
const historyLoading = ref(false)
const historyFilters = ref({ fromDate: '', toDate: '' })
const historyDeletingId = ref(null)
const historyClearing = ref(false)

/* ------------------------------------------------------------ 屏蔽管理（PL-01/02） */
const blockedList = ref([])
const blockedLoading = ref(false)
const blockedLoaded = ref(false)

/* ------------------------------------------------------------ 我的下载（离线有效期） */
const downloads = ref([])
const downloadsLoading = ref(false)
const downloadsLoaded = ref(false)
/** 下载音质档位（SRS VIP-04：标准免费 / 高品 VIP / 无损 SVIP） */
const downloadQuality = ref('STANDARD')
const qualityOptions = [
  { value: 'STANDARD', label: '标准音质', need: '' },
  { value: 'HQ', label: '高品音质', need: 'VIP' },
  { value: 'LOSSLESS', label: '无损音质', need: 'SVIP' }
]

function formatExpire(item) {
  if (item.permanent) return '永久有效'
  if (item.expired) return '已过期'
  return `剩余 ${item.remainingDays} 天`
}

function qualityLabel(value) {
  return qualityOptions.find((q) => q.value === value)?.label || '标准音质'
}

// SVC-04：我收藏的歌单
const favoritePlaylists = ref([])
const favoritePlaylistsLoading = ref(false)

// SVC-04：公开歌单发现（收藏别人的歌单）
const discoverPlaylists = ref([])
const discoverLoading = ref(false)
const discoverTotal = ref(0)

/* ------------------------------------------------------------ 已购单曲（SRS VIP-03） */
const purchased = ref([])
const purchasedLoading = ref(false)
const purchasedLoaded = ref(false)

async function loadPurchased() {
  purchasedLoading.value = true
  try {
    purchased.value = (await musicApi.purchaseMine()) || []
    purchasedLoaded.value = true
  } catch (e) {
    toast.error(e.message || '已购单曲加载失败')
  } finally {
    purchasedLoading.value = false
  }
}

/** 播放已购单曲：把列表整体塞进播放器，保证能连续听 */
function playPurchased(item) {
  const songs = purchased.value.map((it) => ({
    id: it.songId,
    title: it.title,
    artistName: it.artistName,
    coverUrl: it.coverUrl,
    audioUrl: it.audioUrl,
    duration: it.duration,
    genre: it.genre
  }))
  const index = purchased.value.findIndex((it) => it.songId === item.songId)
  player.playQueue(songs, Math.max(index, 0))
}
function selectTab(key) {
  activeTab.value = key
  if (key === 'purchased' && !purchasedLoaded.value && !purchasedLoading.value) {
    loadPurchased()
  }
  if (key === 'favoritePlaylists' && !favoritePlaylists.value.length && !favoritePlaylistsLoading.value) {
    loadFavoritePlaylists()
  }
  if (key === 'discover' && !discoverPlaylists.value.length && !discoverLoading.value) {
    loadDiscover()
  }
  if (key === 'recent' && !historyItems.value.length && !historyLoading.value) {
    loadHistory(true)
  }
  if (key === 'blocked' && !blockedLoaded.value && !blockedLoading.value) {
    loadBlocked()
  }
}

async function loadDiscover() {
  discoverLoading.value = true
  try {
    const data = await libraryApi.publicPlaylists({ page: 1, size: 24 })
    discoverPlaylists.value = data?.records || []
    discoverTotal.value = data?.total || 0
  } catch (e) {
    discoverPlaylists.value = []
    toast.error(e.message || '公开歌单加载失败')
  } finally {
    discoverLoading.value = false
  }
}

async function loadFavoritePlaylists() {
  favoritePlaylistsLoading.value = true
  try {
    favoritePlaylists.value = (await libraryApi.favoritePlaylists()) || []
  } catch (e) {
    favoritePlaylists.value = []
    toast.error(e.message || '收藏的歌单加载失败')
  } finally {
    favoritePlaylistsLoading.value = false
  }
}

const createOpen = ref(false)
const createForm = ref({ name: '', description: '', isPublic: true, coverUrl: '', tagsText: '' })
const creating = ref(false)

const fileInput = ref(null)
const deleteOpen = ref(false)
const deleteTarget = ref(null)
const deleting = ref(false)

const deleteMessage = computed(() =>
  deleteTarget.value
    ? `确定删除「${deleteTarget.value.title}」吗？删除后需要重新从本机导入。`
    : ''
)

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

/** 播放历史分页加载（PLAY-06）：支持时间范围筛选 */
async function loadHistory(reset = true) {
  historyLoading.value = true
  if (reset) historyPage.value = 1
  const { fromDate, toDate } = historyFilters.value
  try {
    const data = await libraryApi.getHistory({
      page: historyPage.value,
      size: historySize,
      ...(fromDate ? { fromDate } : {}),
      ...(toDate ? { toDate } : {})
    })
    const records = data?.records || []
    historyItems.value = reset ? records : [...historyItems.value, ...records]
    historyTotal.value = data?.total || 0
  } catch (e) {
    if (reset) historyItems.value = []
    toast.error(e.message || '播放历史加载失败')
  } finally {
    historyLoading.value = false
  }
}

async function loadMoreHistory() {
  historyPage.value += 1
  await loadHistory(false)
}

async function deleteHistoryItem(item) {
  if (historyDeletingId.value) return
  historyDeletingId.value = item.id
  try {
    await libraryApi.deleteHistory(item.id)
    historyItems.value = historyItems.value.filter((it) => it.id !== item.id)
    historyTotal.value = Math.max(0, historyTotal.value - 1)
    toast.success('已删除播放记录')
  } catch (e) {
    toast.error(e.message || '删除失败')
  } finally {
    historyDeletingId.value = null
  }
}

async function clearAllHistory() {
  if (historyClearing.value) return
  historyClearing.value = true
  try {
    await libraryApi.clearHistory()
    historyItems.value = []
    historyTotal.value = 0
    toast.success('播放历史已清空')
  } catch (e) {
    toast.error(e.message || '清空失败')
  } finally {
    historyClearing.value = false
  }
}

function playHistoryItem(item) {
  player.playQueue(
    historyItems.value.map((it) => ({
      id: it.songId,
      title: it.title,
      artistName: it.artistName,
      coverUrl: it.coverUrl
    })),
    Math.max(historyItems.value.findIndex((it) => it.id === item.id), 0)
  )
}

/** 屏蔽列表加载（PL-02） */
async function loadBlocked() {
  blockedLoading.value = true
  try {
    blockedList.value = (await libraryApi.blockedDislikes()) || []
    blockedLoaded.value = true
  } catch (e) {
    blockedList.value = []
    toast.error(e.message || '屏蔽列表加载失败')
  } finally {
    blockedLoading.value = false
  }
}

async function restoreBlocked(item) {
  const songId = item.songId || item.id
  try {
    await libraryApi.undoDislike(songId)
    blockedList.value = blockedList.value.filter((it) => (it.songId || it.id) !== songId)
    toast.success('已恢复该歌曲')
  } catch (e) {
    toast.error(e.message || '恢复失败')
  }
}

async function loadDownloads() {
  downloadsLoading.value = true
  try {
    downloads.value = (await libraryApi.downloads()) || []
    downloadsLoaded.value = true
  } catch (e) {
    toast.error(e.message || '下载列表加载失败')
  } finally {
    downloadsLoading.value = false
  }
}

/** 记录下载（VIP 专属歌校验 + 刷新离线有效期），随后把音频保存到本机 */
async function doDownload(item) {
  const song = item.song
  try {
    await libraryApi.download(song.id, downloadQuality.value)
    triggerSaveAudio(song)
    toast.success(`已开始保存《${song.title}》，离线有效期已刷新`)
    await loadDownloads()
  } catch (e) {
    toast.error(e.message || '下载失败')
  }
}


/* ---------------- 加密下载（SRS VIP-04） ---------------- */
const encryptedBusyId = ref(null)

function base64ToBuffer(text) {
  const binary = atob(text.replace(/-/g, '+').replace(/_/g, '/'))
  const bytes = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i)
  return bytes
}

/** 拉取 AES-GCM 密文 → WebCrypto 解密 → 存进本地音乐库 */
async function downloadEncrypted(item) {
  const song = item.song
  if (encryptedBusyId.value) return
  encryptedBusyId.value = song.id
  try {
    const token = localStorage.getItem('fantasy_token') || ''
    const base = http.defaults.baseURL || '/api'
    const fileUrl = base + '/library/downloads/' + song.id + '/file?quality=' + downloadQuality.value
    const res = await fetch(fileUrl, {
      headers: token ? { Authorization: 'Bearer ' + token } : {}
    })
    if (!res.ok) {
      let message = '加密下载失败'
      try {
        const data = await res.json()
        message = data?.message || message
      } catch {
        /* 响应不是 JSON */
      }
      throw new Error(message)
    }
    const keyText = res.headers.get('X-Fantasy-Key')
    const ivText = res.headers.get('X-Fantasy-Iv')
    if (!keyText || !ivText) throw new Error('缺少解密参数，请刷新后重试')
    const cipher = await res.arrayBuffer()
    const cryptoKey = await crypto.subtle.importKey('raw', base64ToBuffer(keyText), 'AES-GCM', false, ['decrypt'])
    const plain = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: base64ToBuffer(ivText), tagLength: 128 },
      cryptoKey,
      cipher
    )
    const file = new File([plain], (song.title || 'song') + '.mp3', { type: 'audio/mpeg' })
    await localStore.importFiles([file])
    toast.success('《' + song.title + '》已加密下载并解密保存到本地音乐')
  } catch (e) {
    toast.error(e.message || '加密下载失败')
  } finally {
    encryptedBusyId.value = null
  }
}
function triggerSaveAudio(song) {
  const link = document.createElement('a')
  link.href = song.audioUrl
  link.download = `${song.artistName} - ${song.title}`.replace(/[\\/:*?"<>|]/g, '_')
  document.body.appendChild(link)
  link.click()
  link.remove()
}

function playDownload(item) {
  player.playSong(item.song, downloads.value.map((d) => d.song))
}

async function removeDownload(item) {
  try {
    await libraryApi.removeDownload(item.song.id)
    downloads.value = downloads.value.filter((d) => d.song.id !== item.song.id)
    toast.success('已删除下载记录')
  } catch (e) {
    toast.error(e.message || '删除失败')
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
    // 播放数上报（失败不影响播放）
    libraryApi.recordPlaylistPlay(playlist.id).catch(() => {})
  } catch (e) {
    toast.error(e.message || '歌单加载失败')
  }
}

function openPlaylist(playlist) {
  router.push(`/playlist/${playlist.id}`)
}

function openCreate() {
  createForm.value = { name: '', description: '', isPublic: true, coverUrl: '', tagsText: '' }
  createOpen.value = true
}

/** 标签输入解析：逗号 / 顿号 / 回车分隔，最多 3 个（PL-03） */
function parseTags(text) {
  return String(text || '')
    .split(/[,，、\n]/)
    .map((t) => t.trim())
    .filter(Boolean)
    .slice(0, 3)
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
      isPublic: createForm.value.isPublic,
      coverUrl: createForm.value.coverUrl || '',
      tags: parseTags(createForm.value.tagsText)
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

/* ------------------------------------------------------------ 本地音乐 */
function openLocalPicker() {
  if (!localStore.supported) {
    toast.error('当前环境不支持本地音乐存储（需要浏览器支持 IndexedDB）')
    return
  }
  if (localStore.importing) return
  fileInput.value?.click()
}

async function onLocalFiles(event) {
  const files = event.target?.files
  if (!files || !files.length) return
  try {
    const result = await localStore.importFiles(files)
    if (result.imported.length) {
      toast.success(`已导入 ${result.imported.length} 首本地歌曲，仅保存在本机`)
    }
    if (result.failed.length) {
      const first = result.failed[0]
      toast.error(`${result.failed.length} 个文件导入失败：${first.fileName}（${first.message}）`)
    }
    if (!result.imported.length && !result.failed.length) {
      toast.info('没有选择到可导入的音频文件')
    }
  } catch (e) {
    toast.error(e?.message || '本地歌曲导入失败')
  } finally {
    // 允许再次选择同一文件
    event.target.value = ''
  }
}

function playLocal(song) {
  player.playSong(song, localStore.songs)
}

function askRemoveLocal(song) {
  deleteTarget.value = song
  deleteOpen.value = true
}

async function confirmRemoveLocal() {
  if (!deleteTarget.value) return
  deleting.value = true
  try {
    const target = deleteTarget.value
    // 正在播放这首歌时先停止，避免删除后仍在播放一首已不存在的本地歌曲
    if (player.current?.id === target.id) {
      player.pause()
      player.clearQueue()
    }
    await localStore.remove(target.id)
    toast.success('已删除本地歌曲')
    deleteOpen.value = false
    deleteTarget.value = null
  } catch (e) {
    toast.error(e?.message || '删除失败')
  } finally {
    deleting.value = false
  }
}

onMounted(async () => {
  await Promise.all([loadFavorites(), loadRecent(), library.loadPlaylists(), loadStats(), localStore.load()])
})

// 首次切到「我的下载」Tab 时再拉取，之后每次切换都刷新有效期状态
watch(activeTab, (tab) => {
  if (tab === 'downloads') loadDownloads()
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
          @click="selectTab(tab.key)"
        >
          {{ tab.label }}
          <span v-if="tab.key === 'local' && localStore.count" class="tab-count">{{ localStore.count }}</span>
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

      <!-- SVC-04 我收藏的歌单 -->
      <section v-else-if="activeTab === 'favoritePlaylists'" class="tab-panel">
        <div v-if="favoritePlaylistsLoading" class="panel-loading">
          <div v-for="i in 4" :key="i" class="skeleton row-skeleton" />
        </div>
        <template v-else-if="favoritePlaylists.length">
          <div class="panel-meta">按收藏时间排序，共 {{ favoritePlaylists.length }} 个歌单</div>
          <div class="playlist-grid">
            <PlaylistCard
              v-for="item in favoritePlaylists"
              :key="item.id"
              :playlist="item"
              @open="openPlaylist"
              @play="playPlaylist"
            />
          </div>
        </template>
        <EmptyState
          v-else
          icon="queue"
          title="还没有收藏别人的歌单"
          description="在歌单详情页点「收藏歌单」，就能在这里快速找到它们。"
        />
      </section>

      <!-- SVC-04 发现歌单（公开歌单） -->
      <section v-else-if="activeTab === 'discover'" class="tab-panel">
        <div v-if="discoverLoading" class="panel-loading">
          <div v-for="i in 6" :key="i" class="skeleton row-skeleton" />
        </div>
        <template v-else-if="discoverPlaylists.length">
          <div class="panel-meta">社区公开歌单，共 {{ discoverTotal }} 个 · 点开可收藏</div>
          <div class="playlist-grid">
            <PlaylistCard
              v-for="item in discoverPlaylists"
              :key="item.id"
              :playlist="item"
              @open="openPlaylist"
              @play="playPlaylist"
            />
          </div>
        </template>
        <EmptyState
          v-else
          icon="queue"
          title="还没有公开歌单"
          description="把自己的歌单设为「公开」，就能出现在这里被其他人收藏。"
        />
      </section>

      <!-- 最近播放（PLAY-06 播放历史管理） -->
      <section v-else-if="activeTab === 'recent'" class="tab-panel">
        <div class="history-toolbar">
          <div class="history-filters">
            <label class="history-filter">
              <span>从</span>
              <input v-model="historyFilters.fromDate" type="date" class="input history-date" @change="loadHistory(true)" />
            </label>
            <label class="history-filter">
              <span>到</span>
              <input v-model="historyFilters.toDate" type="date" class="input history-date" @change="loadHistory(true)" />
            </label>
            <button class="btn btn-ghost btn-sm" @click="loadHistory(true)">刷新</button>
          </div>
          <button class="btn btn-ghost btn-sm history-clear" :disabled="historyClearing || !historyItems.length" @click="clearAllHistory">
            <AppIcon name="trash" :size="14" />
            {{ historyClearing ? '清空中…' : '清空全部' }}
          </button>
        </div>

        <div v-if="historyLoading && !historyItems.length" class="panel-loading">
          <div v-for="i in 5" :key="i" class="skeleton row-skeleton" />
        </div>
        <template v-else-if="historyItems.length">
          <div class="panel-meta">共 {{ historyTotal }} 条播放记录</div>
          <div class="song-list">
            <div v-for="item in historyItems" :key="item.id" class="history-row">
              <button class="history-play" :aria-label="`播放 ${item.title}`" @click="playHistoryItem(item)">
                <img v-if="item.coverUrl" :src="item.coverUrl" :alt="item.title" loading="lazy" />
                <span class="dl-play"><AppIcon name="play" :size="14" /></span>
              </button>
              <div class="history-info" @click="playHistoryItem(item)">
                <strong>{{ item.title }}</strong>
                <em>
                  {{ item.artistName || '未知歌手' }}
                  <span v-if="item.completed" class="history-done">已听完</span>
                  <span v-else-if="item.playDuration">已听 {{ item.playDuration }}s</span>
                  <span class="history-time">{{ (item.createTime || '').replace('T', ' ').slice(5, 16) }}</span>
                </em>
              </div>
              <button
                class="btn btn-ghost btn-sm history-del"
                :disabled="historyDeletingId === item.id"
                @click="deleteHistoryItem(item)"
              >
                <AppIcon name="trash" :size="14" />
                删除
              </button>
            </div>
          </div>
          <div v-if="historyItems.length < historyTotal" class="load-more">
            <button class="btn btn-ghost btn-sm" :disabled="historyLoading" @click="loadMoreHistory">
              {{ historyLoading ? '加载中…' : '加载更多' }}
            </button>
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

      <!-- 屏蔽管理（PL-01/02） -->
      <section v-else-if="activeTab === 'blocked'" class="tab-panel">
        <div v-if="blockedLoading" class="panel-loading">
          <div v-for="i in 4" :key="i" class="skeleton row-skeleton" />
        </div>
        <template v-else-if="blockedList.length">
          <div class="panel-meta">共 {{ blockedList.length }} 首被屏蔽的歌曲 · 恢复后重新出现在推荐与搜索中</div>
          <div class="song-list">
            <div v-for="item in blockedList" :key="item.songId || item.id" class="history-row">
              <div class="history-play static">
                <img v-if="item.coverUrl" :src="item.coverUrl" :alt="item.title" loading="lazy" />
              </div>
              <div class="history-info">
                <strong>{{ item.title || '歌曲 ' + (item.songId || item.id) }}</strong>
                <em>{{ item.artistName || '未知歌手' }}</em>
              </div>
              <button class="btn btn-ghost btn-sm" @click="restoreBlocked(item)">恢复</button>
            </div>
          </div>
        </template>
        <EmptyState
          v-else
          icon="shield"
          title="没有被屏蔽的歌曲"
          description="在推荐或歌曲页点「不感兴趣」，被屏蔽的歌曲会出现在这里，可随时恢复。"
        />
      </section>

      <!-- 已购单曲（SRS VIP-03）：付费单曲买过就永久拥有 -->
      <section v-else-if="activeTab === 'purchased'" class="tab-panel">
        <div v-if="purchasedLoading && !purchased.length" class="panel-loading">
          <div v-for="i in 4" :key="i" class="skeleton row-skeleton" />
        </div>
        <template v-else-if="purchased.length">
          <div class="panel-meta">共 {{ purchased.length }} 首已购单曲 · 购买后永久拥有，会员到期也不会失效</div>
          <div class="song-list">
            <div v-for="item in purchased" :key="item.songId" class="download-row">
              <button class="dl-cover" :aria-label="播放 " @click="playPurchased(item)">
                <img v-if="item.coverUrl" :src="item.coverUrl" :alt="item.title" loading="lazy" />
                <span class="dl-play"><AppIcon name="play" :size="14" /></span>
              </button>
              <div class="dl-info" @click="playPurchased(item)">
                <strong>{{ item.title }}</strong>
                <em>{{ item.artistName || '未知歌手' }}{{ item.genre ? ' · ' + item.genre : '' }}</em>
              </div>
              <span class="dl-expire">
                <AppIcon name="gem" :size="13" />
                {{ item.priceCoin }} 星币
              </span>
              <span class="dl-expire">{{ (item.purchaseTime || '').slice(0, 10) }}</span>
            </div>
          </div>
        </template>
        <EmptyState
          v-else
          icon="disc"
          title="还没有购买付费单曲"
          description="付费单曲买一次就永久拥有；在歌曲页点「购买」后，会出现在这里。"
        >
          <router-link to="/" class="btn btn-primary btn-sm">去逛逛曲库</router-link>
        </EmptyState>
      </section>
      <!-- 我的下载：离线有效期管理 -->
      <section v-else-if="activeTab === 'downloads'" class="tab-panel">
        <div v-if="downloadsLoading && !downloads.length" class="panel-loading">
          <div v-for="i in 4" :key="i" class="skeleton row-skeleton" />
        </div>
        <template v-else-if="downloads.length">
          <div class="panel-meta dl-meta">
            <span>共 {{ downloads.length }} 首 · VIP 30 天 / SVIP 90 天 / 普通 7 天，已购单曲永久有效</span>
            <label class="dl-quality">
              音质
              <select v-model="downloadQuality" class="tg-limit-select">
                <option v-for="q in qualityOptions" :key="q.value" :value="q.value">
                  {{ q.label }}{{ q.need ? '（' + q.need + '）' : '（免费）' }}
                </option>
              </select>
            </label>
          </div>
          <div class="song-list">
            <div v-for="item in downloads" :key="item.song.id" class="download-row" :class="{ expired: item.expired }">
              <button class="dl-cover" :aria-label="`播放 ${item.song.title}`" @click="playDownload(item)">
                <img :src="item.song.coverUrl" :alt="item.song.title" loading="lazy" />
                <span class="dl-play"><AppIcon name="play" :size="14" /></span>
              </button>
              <div class="dl-info" @click="playDownload(item)">
                <strong>{{ item.song.title }}</strong>
                <em>{{ item.song.artistName }} · {{ item.song.genre }} · {{ qualityLabel(item.quality) }}</em>
              </div>
              <span class="dl-expire" :class="{ bad: item.expired }">
                <AppIcon name="clock" :size="13" />
                {{ formatExpire(item) }}
              </span>
              <div class="dl-actions">
                <button class="btn btn-ghost btn-sm" @click="doDownload(item)">
                  <AppIcon name="download" :size="14" />
                  {{ item.expired ? '重新下载' : '保存到本机' }}
                </button>
                <button
                  class="btn btn-ghost btn-sm"
                  :disabled="encryptedBusyId === item.song.id"
                  @click="downloadEncrypted(item)"
                >
                  <AppIcon name="lock" :size="14" />
                  {{ encryptedBusyId === item.song.id ? '解密中…' : '加密下载' }}
                </button>
                <button class="btn btn-ghost btn-sm dl-remove" @click="removeDownload(item)">
                  <AppIcon name="trash" :size="14" />
                  删除
                </button>
              </div>
            </div>
          </div>
        </template>
        <EmptyState
          v-else
          icon="download"
          title="还没有下载歌曲"
          description="在「我的下载」把喜欢的歌存进离线星图，有效期内在无网环境也能安心听。"
        >
          <router-link to="/" class="btn btn-primary btn-sm">去挑几首下载</router-link>
        </EmptyState>
      </section>

      <!-- 本地音乐：纯前端 IndexedDB 存储，不上传服务器 -->
      <section v-else class="tab-panel">
        <div class="local-head glass">
          <div class="local-intro">
            <h3><AppIcon name="disc" :size="18" /> 本地音乐</h3>
            <p>仅保存在本机浏览器 / App 内，不会上传服务器；本地歌曲没有论坛。</p>
            <p class="local-hint faint">
              文件名建议使用「歌手 - 歌名」格式，支持 mp3 / wav / flac / m4a / ogg 等浏览器可播放的音频格式。
            </p>
          </div>
          <div class="local-actions">
            <button class="btn btn-primary" :disabled="localStore.importing" @click="openLocalPicker">
              <AppIcon name="upload" :size="16" />
              {{ localStore.importing ? '导入中…' : '导入本地歌曲' }}
            </button>
            <input
              ref="fileInput"
              class="local-file-input"
              type="file"
              accept="audio/*"
              multiple
              @change="onLocalFiles"
            />
          </div>
        </div>

        <div v-if="localStore.importing" class="local-progress">
          <div class="local-progress-head">
            <span>{{ localStore.progressText || '正在解析音频…' }}</span>
            <span class="faint">{{ localStore.progress }}%</span>
          </div>
          <div class="local-progress-track">
            <div class="local-progress-fill" :style="{ width: localStore.progress + '%' }" />
          </div>
        </div>

        <div v-if="!localStore.supported || localStore.loadError" class="local-warn">
          <AppIcon name="lock" :size="16" />
          <span>{{ localStore.loadError || '当前环境不支持本地音乐存储（需要浏览器支持 IndexedDB）' }}</span>
        </div>

        <div v-if="localStore.loading && !localStore.songs.length" class="panel-loading">
          <div v-for="i in 4" :key="i" class="skeleton row-skeleton" />
        </div>

        <template v-else-if="localStore.songs.length">
          <div class="panel-meta">
            共 {{ localStore.count }} 首 · 占用 {{ formatFileSize(localStore.totalSize) }} · 仅保存在本机
          </div>
          <div class="song-list">
            <SongRow
              v-for="(song, index) in localStore.songs"
              :key="song.id"
              :song="song"
              :index="index"
              local
              removable
              @play="playLocal"
              @remove="askRemoveLocal"
            />
          </div>
        </template>

        <EmptyState
          v-else-if="localStore.supported"
          icon="disc"
          title="还没有导入本地歌曲"
          description="把喜欢的本地音频导进幻乐吧：仅保存在本机浏览器，不会上传服务器；本地歌曲没有论坛。"
        >
          <button class="btn btn-primary btn-sm" @click="openLocalPicker">导入本地歌曲</button>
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
        <div class="field">
          <label class="field-label">歌单封面</label>
          <ImageUploadInput v-model="createForm.coverUrl" kind="playlist" />
        </div>
        <div class="field">
          <label class="field-label">标签（最多 3 个，逗号或回车分隔）</label>
          <input v-model="createForm.tagsText" class="input" maxlength="60" placeholder="例如：深夜, 治愈, 星海" />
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

    <ConfirmDialog
      v-model="deleteOpen"
      title="删除本地歌曲"
      :message="deleteMessage"
      confirm-text="删除"
      danger
      :loading="deleting"
      @confirm="confirmRemoveLocal"
    />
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
  overflow-x: auto;
  scrollbar-width: none;
}

.tabs::-webkit-scrollbar {
  display: none;
}

.tab {
  position: relative;
  padding: 12px 22px;
  font-size: 14px;
  color: var(--text-dim);
  transition: color 0.2s, background 0.2s;
  border-radius: 10px 10px 0 0;
  white-space: nowrap;
  flex-shrink: 0;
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

.tab-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  margin-left: 6px;
  padding: 0 5px;
  border-radius: 99px;
  font-size: 10.5px;
  font-weight: 600;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.14);
  border: 1px solid rgba(125, 211, 252, 0.28);
}

/* ------------------------------------------------------------ 本地音乐 */
.local-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding: 22px 24px;
  margin-bottom: 16px;
}

.local-intro h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 700;
}

.local-intro p {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-dim);
  line-height: 1.7;
}

.local-intro .local-hint {
  margin-top: 6px;
  font-size: 11.5px;
}

.local-actions {
  flex-shrink: 0;
}

.local-file-input {
  display: none;
}

.local-progress {
  padding: 0 8px 16px;
}

.local-progress-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--text-dim);
}

.local-progress-track {
  height: 6px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.local-progress-fill {
  height: 100%;
  border-radius: 99px;
  background: var(--accent-gradient);
  transition: width 0.25s var(--ease);
}

.local-warn {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
  padding: 14px 16px;
  border-radius: 12px;
  font-size: 12.5px;
  color: #fca5a5;
  border: 1px solid rgba(248, 113, 113, 0.25);
  background: rgba(248, 113, 113, 0.08);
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

/* ------------------------------------------------------------ 我的下载 */
.download-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 10px 12px;
  border-radius: 14px;
  transition: background 0.2s ease;
}

.download-row:hover {
  background: var(--surface-glass);
}

.download-row.expired {
  opacity: 0.62;
}

.dl-cover {
  position: relative;
  width: 48px;
  height: 48px;
  flex-shrink: 0;
  border: none;
  border-radius: 10px;
  padding: 0;
  overflow: hidden;
  cursor: pointer;
  background: var(--surface-glass);
}

.dl-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.dl-play {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: rgba(10, 12, 24, 0.38);
  opacity: 0;
  transition: opacity 0.2s ease;
}

.dl-cover:hover .dl-play {
  opacity: 1;
}

.dl-info {
  flex: 1;
  min-width: 0;
  cursor: pointer;
}

.dl-info strong {
  display: block;
  font-size: 14px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.dl-info em {
  font-style: normal;
  font-size: 12px;
  color: var(--text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.dl-expire {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex-shrink: 0;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  color: var(--text-dim);
  background: var(--surface-glass);
}

.dl-expire.bad {
  color: var(--danger, #ff6b81);
}

.dl-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

.dl-remove {
  color: var(--text-faint);
}

@media (max-width: 720px) {
  .download-row {
    flex-wrap: wrap;
    gap: 10px;
  }

  .dl-expire {
    order: 3;
  }

  .dl-actions {
    width: 100%;
    order: 4;
  }

  .dl-actions .btn {
    flex: 1;
  }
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

  .local-head {
    flex-direction: column;
    align-items: stretch;
    gap: 16px;
  }
}

@media (max-width: 640px) {
  .stats-row {
    grid-template-columns: repeat(2, 1fr);
    gap: 10px;
    margin-top: 20px;
  }

  .stat-card {
    padding: 14px 14px;
    gap: 10px;
    border-radius: 14px;
  }

  .stat-card.wide {
    grid-column: 1 / -1;
  }

  .stat-icon {
    width: 34px;
    height: 34px;
    border-radius: 10px;
  }

  .stat-card strong {
    font-size: 19px;
  }

  .stat-hint {
    display: none;
  }

  .tabs {
    margin-top: 26px;
    padding-bottom: 1px;
  }

  .tab {
    padding: 11px 16px;
    font-size: 13.5px;
  }

  .tab.active::after {
    left: 12px;
    right: 12px;
  }

  .local-head {
    padding: 18px 16px;
  }

  .local-intro h3 {
    font-size: 15px;
  }

  .local-intro p {
    font-size: 12.5px;
  }

  .local-intro .local-hint {
    font-size: 11px;
  }

  .local-actions .btn {
    width: 100%;
    height: 42px;
  }

  .local-progress-head {
    font-size: 11.5px;
  }

  .local-warn {
    font-size: 11.5px;
    padding: 12px 14px;
  }

  .panel-meta {
    padding: 0 4px 10px;
    font-size: 11.5px;
  }
}

.dl-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.dl-quality {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  opacity: 0.85;
}

/* ------------------------------------------------------------ 播放历史 / 屏蔽 */
.history-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 0 8px 14px;
}

.history-filters {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.history-filter {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-faint);
}

.history-date {
  height: 34px;
  padding: 0 10px;
  width: 150px;
}

.history-clear {
  color: #fca5a5;
}

.history-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 10px 12px;
  border-radius: 14px;
  transition: background 0.2s ease;
}

.history-row:hover {
  background: var(--surface-glass);
}

.history-play {
  position: relative;
  width: 46px;
  height: 46px;
  flex-shrink: 0;
  border: none;
  border-radius: 10px;
  padding: 0;
  overflow: hidden;
  cursor: pointer;
  background: var(--surface-glass);
}

.history-play.static {
  cursor: default;
}

.history-play img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.history-info {
  flex: 1;
  min-width: 0;
  cursor: pointer;
}

.history-play.static + .history-info {
  cursor: default;
}

.history-info strong {
  display: block;
  font-size: 14px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.history-info em {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-style: normal;
  font-size: 12px;
  color: var(--text-faint);
  margin-top: 3px;
}

.history-done {
  color: var(--green);
}

.history-time {
  color: var(--text-faint);
}

.history-del {
  flex-shrink: 0;
  color: var(--text-faint);
}

@media (max-width: 640px) {
  .history-filter {
    flex: 1 1 40%;
  }

  .history-date {
    width: 100%;
  }

  .history-row {
    gap: 10px;
  }

  .history-del {
    padding: 0 8px;
  }
}</style>
