<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { musicApi } from '@/api/music'
import { usePlayerStore } from '@/stores/player'
import { useLibraryStore } from '@/stores/library'
import { useToastStore } from '@/stores/toast'
import { formatCount, initialOf } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import SongRow from '@/components/SongRow.vue'
import EmptyState from '@/components/EmptyState.vue'

const route = useRoute()
const router = useRouter()
const player = usePlayerStore()
const library = useLibraryStore()
const toast = useToastStore()

const keyword = ref(String(route.query.keyword || ''))
const type = ref(String(route.query.type || 'all'))
const page = ref(1)
const size = 20
const loading = ref(false)
const result = ref({ songs: [], artists: [], albums: [], total: 0 })
const hotKeywords = ref([])
const history = ref(JSON.parse(localStorage.getItem('fantasy_search_history') || '[]'))

// PLAY-01：检索筛选（语种 / 曲目级别 / 排序）
const language = ref('')
const songLevel = ref('')
const sortType = ref('')
const LANGUAGE_OPTIONS = [
  { value: '', label: '全部语种' },
  { value: '国语', label: '国语' },
  { value: '粤语', label: '粤语' },
  { value: '英语', label: '英语' },
  { value: '日语', label: '日语' },
  { value: '韩语', label: '韩语' },
  { value: '纯音乐', label: '纯音乐' }
]
const LEVEL_OPTIONS = [
  { value: '', label: '全部级别' },
  { value: '0', label: '免费' },
  { value: '1', label: '会员' },
  { value: '2', label: '超级会员' },
  { value: '3', label: '收费单曲' }
]
const SORT_OPTIONS = [
  { value: '', label: '默认排序' },
  { value: 'hot', label: '最热' },
  { value: 'new', label: '最新' }
]
const hasFilter = computed(() => Boolean(language.value || songLevel.value || sortType.value))

const tabs = [
  { key: 'all', label: '综合' },
  { key: 'song', label: '单曲' },
  { key: 'artist', label: '歌手' },
  { key: 'album', label: '专辑' }
]

const hasKeyword = computed(() => keyword.value.trim().length > 0)
const totalSongs = computed(() => result.value.total || 0)
const showEmpty = computed(() => !loading.value && hasKeyword.value && !result.value.songs.length && !result.value.artists.length && !result.value.albums.length)

/**
 * 搜索请求序号：弱网下先发后到的旧响应会覆盖新关键词的结果，
 * 每次请求自增序号，回来时只认最后一次（与 SongForumView 的做法一致）。
 */
let searchSeq = 0

async function runSearch(reset = true) {
  if (!hasKeyword.value) {
    result.value = { songs: [], artists: [], albums: [], total: 0 }
    return
  }
  const seq = ++searchSeq
  const keywordAtRequest = keyword.value.trim()
  loading.value = true
  if (reset) page.value = 1
  try {
    const data = await musicApi.search({
      keyword: keywordAtRequest,
      type: type.value,
      page: page.value,
      size,
      ...(language.value ? { language: language.value } : {}),
      ...(songLevel.value !== '' ? { songLevel: Number(songLevel.value) } : {}),
      ...(sortType.value ? { sortType: sortType.value } : {})
    })
    if (seq !== searchSeq) return
    if (reset) {
      result.value = data
    } else {
      result.value = {
        ...data,
        songs: [...result.value.songs, ...(data.songs || [])],
        artists: [...result.value.artists, ...(data.artists || [])],
        albums: [...result.value.albums, ...(data.albums || [])]
      }
    }
  } catch (e) {
    if (seq !== searchSeq) return
    toast.error(e.message || '搜索失败')
  } finally {
    if (seq === searchSeq) loading.value = false
  }
}

function applyRoute() {
  keyword.value = String(route.query.keyword || '')
  type.value = String(route.query.type || 'all')
  if (hasKeyword.value) runSearch(true)
}

function submit(text) {
  const word = (text ?? keyword.value).trim()
  if (!word) return
  keyword.value = word
  const list = [word, ...history.value.filter((item) => item !== word)].slice(0, 8)
  history.value = list
  localStorage.setItem('fantasy_search_history', JSON.stringify(list))
  router.replace({ name: 'search', query: { keyword: word, type: type.value } })
}

function changeTab(key) {
  type.value = key
  router.replace({ name: 'search', query: { ...route.query, type: key } })
}

function loadMore() {
  page.value += 1
  runSearch(false)
}

/** 筛选变化：重置到第 1 页重新检索 */
function onFilterChange() {
  if (hasKeyword.value) runSearch(true)
}

function resetFilters() {
  language.value = ''
  songLevel.value = ''
  sortType.value = ''
  onFilterChange()
}

function playSong(song) {
  player.playSong(song, result.value.songs)
}

function toggleFavorite(song) {
  if (!localStorage.getItem('fantasy_token')) {
    toast.info('登录后才能收藏喜欢的音乐')
    router.push({ name: 'login', query: { redirect: route.fullPath } })
    return
  }
  library.toggleFavorite(song)
}

function playArtist(artist) {
  const songs = result.value.songs.filter((s) => s.artistId === artist.id)
  if (songs.length) player.playQueue(songs, 0)
  else router.push(`/artist/${artist.id}`)
}

watch(
  () => route.query,
  () => applyRoute()
)

onMounted(async () => {
  try {
    hotKeywords.value = (await musicApi.hotKeywords()) || []
  } catch {
    hotKeywords.value = []
  }
  if (hasKeyword.value) runSearch(true)
})
</script>

<template>
  <div class="search-page page">
    <div class="container">
      <header class="search-head">
        <p class="search-eyebrow">SEARCH · 星海检索</p>
        <h1 class="search-title">
          <template v-if="hasKeyword">「{{ keyword }}」的搜索结果</template>
          <template v-else>想听点什么？</template>
        </h1>
        <p class="search-desc">
          支持中文、拼音与首字母搜索，共 {{ totalSongs ? formatCount(totalSongs) : '—' }} 条结果
        </p>

        <div class="search-box">
          <AppIcon name="search" :size="19" />
          <input
            v-model="keyword"
            class="search-box-input"
            placeholder="搜索歌曲 / 歌手 / 专辑，支持拼音"
            @keyup.enter="submit()"
          />
          <button class="btn btn-primary btn-sm" @click="submit()">搜索</button>
        </div>

        <div v-if="!hasKeyword" class="search-discovery">
          <div class="discovery-block">
            <p class="discovery-label">热门搜索</p>
            <div class="discovery-tags">
              <button v-for="item in hotKeywords" :key="item" class="chip" @click="submit(item)">{{ item }}</button>
            </div>
          </div>
          <div v-if="history.length" class="discovery-block">
            <p class="discovery-label">最近搜索</p>
            <div class="discovery-tags">
              <button v-for="item in history" :key="item" class="chip" @click="submit(item)">{{ item }}</button>
            </div>
          </div>
        </div>

        <nav v-if="hasKeyword" class="tabs">
          <button
            v-for="tab in tabs"
            :key="tab.key"
            class="tab"
            :class="{ active: type === tab.key }"
            @click="changeTab(tab.key)"
          >
            {{ tab.label }}
          </button>
        </nav>

        <div v-if="hasKeyword" class="filter-bar">
          <label class="filter-item">
            <span>语种</span>
            <select v-model="language" class="filter-select" @change="onFilterChange">
              <option v-for="opt in LANGUAGE_OPTIONS" :key="opt.value" :value="opt.value">{{ opt.label }}</option>
            </select>
          </label>
          <label class="filter-item">
            <span>级别</span>
            <select v-model="songLevel" class="filter-select" @change="onFilterChange">
              <option v-for="opt in LEVEL_OPTIONS" :key="opt.value" :value="opt.value">{{ opt.label }}</option>
            </select>
          </label>
          <label class="filter-item">
            <span>排序</span>
            <select v-model="sortType" class="filter-select" @change="onFilterChange">
              <option v-for="opt in SORT_OPTIONS" :key="opt.value" :value="opt.value">{{ opt.label }}</option>
            </select>
          </label>
          <button v-if="hasFilter" class="btn btn-ghost btn-sm filter-reset" @click="resetFilters">重置</button>
        </div>
      </header>

      <div v-if="loading && !result.songs.length" class="loading-block">
        <span class="loader" />
        <p>正在星海中检索…</p>
      </div>

      <template v-else-if="hasKeyword">
        <section v-if="result.songs.length" class="result-section">
          <div class="result-head">
            <h2>单曲 <em>{{ result.songs.length }}</em></h2>
          </div>
          <div class="song-list">
            <SongRow
              v-for="(song, index) in result.songs"
              :key="song.id"
              :song="song"
              :index="index"
              @play="playSong"
            />
          </div>
          <div v-if="type === 'song' && result.songs.length < totalSongs" class="load-more">
            <button class="btn btn-ghost btn-sm" :disabled="loading" @click="loadMore">
              {{ loading ? '加载中…' : '加载更多' }}
            </button>
          </div>
        </section>

        <section v-if="result.artists.length" class="result-section">
          <div class="result-head">
            <h2>歌手 <em>{{ result.artists.length }}</em></h2>
          </div>
          <div class="artist-grid">
            <button
              v-for="artist in result.artists"
              :key="artist.id"
              class="artist-item"
              @click="router.push(`/artist/${artist.id}`)"
            >
              <span class="artist-face">
                <img v-if="artist.avatarUrl" :src="artist.avatarUrl" :alt="artist.name" loading="lazy" />
                <span v-else>{{ initialOf(artist.name) }}</span>
              </span>
              <span class="artist-meta">
                <strong>{{ artist.name }}</strong>
                <em>{{ artist.genre }} · {{ formatCount(artist.followerCount) }} 粉丝</em>
              </span>
              <span class="artist-play" @click.stop="playArtist(artist)">
                <AppIcon name="play" :size="14" filled />
              </span>
            </button>
          </div>
        </section>

        <section v-if="result.albums.length" class="result-section">
          <div class="result-head">
            <h2>专辑 <em>{{ result.albums.length }}</em></h2>
          </div>
          <div class="album-grid">
            <button
              v-for="album in result.albums"
              :key="album.id"
              class="album-item"
              @click="router.push(`/artist/${album.artistId}`)"
            >
              <span class="album-face">
                <img :src="album.coverUrl" :alt="album.title" loading="lazy" />
              </span>
              <strong>{{ album.title }}</strong>
              <em>{{ album.artistName }} · {{ album.songCount }} 首</em>
            </button>
          </div>
        </section>

        <EmptyState
          v-if="showEmpty"
          icon="search"
          title="没有找到相关结果"
          :description="`换个关键词试试，比如「星海」「晚风」，或者搜索拼音 xinghai`"
        >
          <button class="btn btn-primary btn-sm" @click="submit('星海')">试试「星海」</button>
        </EmptyState>
      </template>

      <EmptyState
        v-else
        icon="sparkles"
        title="开始你的星海检索"
        description="输入歌名、歌手或专辑，支持拼音与首字母；也可以直接点击上方的热门搜索。"
      />
    </div>
  </div>
</template>

<style scoped>
.search-page {
  min-height: 100vh;
}

.search-head {
  padding: 24px 0 8px;
}

.search-eyebrow {
  font-size: 10.5px;
  letter-spacing: 0.32em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.search-title {
  margin-top: 16px;
  font-size: clamp(30px, 4vw, 46px);
  font-weight: 800;
  letter-spacing: -0.02em;
  line-height: 1.2;
}

.search-desc {
  margin-top: 12px;
  font-size: 13px;
  color: var(--text-faint);
}

.search-box {
  margin-top: 26px;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 8px 8px 20px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
  color: var(--text-faint);
  max-width: 720px;
  transition: border-color 0.25s, background 0.25s;
}

.search-box:focus-within {
  border-color: rgba(167, 139, 250, 0.5);
  background: rgba(255, 255, 255, 0.06);
}

.search-box-input {
  flex: 1;
  height: 40px;
  background: transparent;
  border: none;
  outline: none;
  color: var(--text);
  font-size: 15px;
}

.search-box-input::placeholder {
  color: var(--text-faint);
}

.search-discovery {
  margin-top: 44px;
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.discovery-label {
  font-size: 11px;
  letter-spacing: 0.2em;
  color: var(--text-faint);
  margin-bottom: 12px;
  text-transform: uppercase;
}

.discovery-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.tabs {
  margin-top: 34px;
  display: flex;
  gap: 6px;
  border-bottom: 1px solid var(--line);
  padding-bottom: 2px;
}

.tab {
  position: relative;
  padding: 10px 20px;
  font-size: 14px;
  color: var(--text-dim);
  border-radius: 10px 10px 0 0;
  transition: color 0.2s, background 0.2s;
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
  left: 16px;
  right: 16px;
  bottom: -2px;
  height: 2px;
  border-radius: 2px;
  background: var(--accent-gradient);
}

.filter-bar {
  margin-top: 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.filter-item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  color: var(--text-faint);
}

.filter-select {
  height: 34px;
  padding: 0 30px 0 12px;
  border-radius: 10px;
  border: 1px solid var(--line);
  background-color: rgba(255, 255, 255, 0.04);
  color: var(--text);
  font-size: 12.5px;
  appearance: none;
  background-image: linear-gradient(45deg, transparent 50%, rgba(255, 255, 255, 0.45) 50%),
    linear-gradient(135deg, rgba(255, 255, 255, 0.45) 50%, transparent 50%);
  background-position: calc(100% - 16px) 50%, calc(100% - 11px) 50%;
  background-size: 5px 5px, 5px 5px;
  background-repeat: no-repeat;
  cursor: pointer;
}

.filter-select:focus {
  border-color: rgba(167, 139, 250, 0.5);
  outline: none;
}

.filter-reset {
  height: 34px;
}

.loading-block {
  padding: 90px 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 18px;
  color: var(--text-faint);
  font-size: 13px;
}

.loader {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: 2px solid rgba(255, 255, 255, 0.1);
  border-top-color: var(--violet);
  animation: spin 0.9s linear infinite;
}

.result-section {
  margin-top: 42px;
}

.result-head h2 {
  font-size: 17px;
  font-weight: 700;
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 14px;
}

.result-head em {
  font-style: normal;
  font-size: 12px;
  color: var(--text-faint);
  font-weight: 500;
}

.song-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.load-more {
  display: flex;
  justify-content: center;
  margin-top: 20px;
}

.artist-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
}

.artist-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 12px 16px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.025);
  text-align: left;
  transition: all 0.25s var(--ease);
}

.artist-item:hover {
  background: rgba(255, 255, 255, 0.06);
  border-color: rgba(167, 139, 250, 0.35);
  transform: translateY(-2px);
}

.artist-face {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  overflow: hidden;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  font-size: 20px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(135deg, rgba(167, 139, 250, 0.7), rgba(56, 189, 248, 0.5));
}

.artist-face img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.artist-meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.artist-meta strong {
  font-size: 14px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.artist-meta em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
}

.artist-play {
  position: absolute;
  right: 14px;
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #07080f;
  background: rgba(255, 255, 255, 0.9);
  opacity: 0;
  transform: scale(0.9);
  transition: all 0.25s;
}

.artist-item:hover .artist-play {
  opacity: 1;
  transform: scale(1);
}

.album-grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 20px;
}

.album-item {
  text-align: left;
  min-width: 0;
}

.album-face {
  display: block;
  aspect-ratio: 1;
  border-radius: 14px;
  overflow: hidden;
  margin-bottom: 10px;
  transition: transform 0.35s var(--ease);
}

.album-item:hover .album-face {
  transform: translateY(-4px);
}

.album-face img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.album-item strong {
  display: block;
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.album-item em {
  display: block;
  margin-top: 4px;
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

@media (max-width: 1100px) {
  .artist-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .album-grid {
    grid-template-columns: repeat(4, 1fr);
  }
}

@media (max-width: 700px) {
  .artist-grid {
    grid-template-columns: 1fr;
  }

  .album-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .filter-bar {
    gap: 8px;
  }

  .filter-item {
    flex: 1 1 30%;
    flex-direction: column;
    align-items: stretch;
    gap: 5px;
    min-width: 0;
  }

  .filter-select {
    width: 100%;
    font-size: 16px;
  }
}
</style>
