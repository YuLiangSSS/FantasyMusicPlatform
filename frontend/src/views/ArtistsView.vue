<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { musicApi } from '@/api/music'
import { useToastStore } from '@/stores/toast'
import { initialOf } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import EmptyState from '@/components/EmptyState.vue'

const router = useRouter()
const toast = useToastStore()

const PAGE_SIZE = 12

const loading = ref(true)
const artists = ref([])
const genres = ref([])
const activeGenre = ref('')
const page = ref(1)

const filtered = computed(() =>
  activeGenre.value ? artists.value.filter((item) => item.genre === activeGenre.value) : artists.value
)

const totalPages = computed(() => Math.max(1, Math.ceil(filtered.value.length / PAGE_SIZE)))

const pageItems = computed(() => {
  const start = (page.value - 1) * PAGE_SIZE
  return filtered.value.slice(start, start + PAGE_SIZE)
})

async function load() {
  loading.value = true
  try {
    const [list, genreList] = await Promise.all([
      // 后端暂未返回总数，曲库规模不大，一次取回调前端分页；接口本身支持 page/size
      musicApi.artists({ page: 1, size: 200 }),
      musicApi.genres().catch(() => [])
    ])
    artists.value = Array.isArray(list) ? list : []
    genres.value = Array.isArray(genreList) ? genreList : []
  } catch (e) {
    artists.value = []
    toast.error(e.message || '音乐人加载失败')
  } finally {
    loading.value = false
  }
}

function selectGenre(genre) {
  activeGenre.value = genre
  page.value = 1
}

function goPage(next) {
  if (next < 1 || next > totalPages.value) return
  page.value = next
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function openArtist(artist) {
  router.push(`/artist/${artist.id}`)
}

function formatFollowers(count) {
  const value = Number(count || 0)
  if (value >= 10000) return `${(value / 10000).toFixed(1)} 万`
  return String(value)
}

onMounted(load)
</script>

<template>
  <div class="container artists-page">
    <header class="page-head">
      <div>
        <p class="eyebrow">ARTISTS</p>
        <h1>音乐人</h1>
        <p class="faint">共 {{ artists.length }} 位音乐人，点开任意一位进入歌手主页</p>
      </div>
      <div class="head-icon">
        <AppIcon name="star" :size="22" />
      </div>
    </header>

    <div v-if="genres.length" class="genre-row">
      <button class="genre-chip" :class="{ active: activeGenre === '' }" @click="selectGenre('')">全部</button>
      <button
        v-for="genre in genres"
        :key="genre"
        class="genre-chip"
        :class="{ active: activeGenre === genre }"
        @click="selectGenre(genre)"
      >
        {{ genre }}
      </button>
    </div>

    <div v-if="loading" class="artist-grid">
      <div v-for="i in 8" :key="i" class="artist-card skeleton" />
    </div>

    <template v-else-if="pageItems.length">
      <div class="artist-grid">
        <button v-for="artist in pageItems" :key="artist.id" class="artist-card" @click="openArtist(artist)">
          <div class="avatar-wrap">
            <img v-if="artist.avatarUrl" :src="artist.avatarUrl" :alt="artist.name" />
            <span v-else class="avatar-fallback">{{ initialOf(artist.name) }}</span>
          </div>
          <div class="artist-name">{{ artist.name }}</div>
          <div class="artist-meta faint">
            <span v-if="artist.genre">{{ artist.genre }}</span>
            <span v-if="artist.region">· {{ artist.region }}</span>
          </div>
          <div class="artist-stats">
            <span><AppIcon name="user" :size="12" /> {{ formatFollowers(artist.followerCount) }} 粉丝</span>
            <span>{{ artist.songCount || 0 }} 首作品</span>
          </div>
        </button>
      </div>

      <div v-if="totalPages > 1" class="pager">
        <button class="btn btn-ghost btn-sm" :disabled="page <= 1" @click="goPage(page - 1)">上一页</button>
        <span class="faint">第 {{ page }} / {{ totalPages }} 页</span>
        <button class="btn btn-ghost btn-sm" :disabled="page >= totalPages" @click="goPage(page + 1)">下一页</button>
      </div>
    </template>

    <EmptyState
      v-else
      icon="star"
      title="还没有音乐人"
      description="曲库还没有收录歌手，或当前曲风下没有匹配的音乐人。"
    >
      <button v-if="activeGenre" class="btn btn-ghost btn-sm" @click="selectGenre('')">查看全部音乐人</button>
    </EmptyState>
  </div>
</template>

<style scoped>
.artists-page {
  padding: 28px 0 60px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.eyebrow {
  font-size: 11px;
  letter-spacing: 0.18em;
  color: var(--text-dim);
  margin-bottom: 6px;
}

.page-head h1 {
  font-size: 28px;
  font-weight: 800;
  margin-bottom: 6px;
}

.head-icon {
  width: 44px;
  height: 44px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--accent-gradient);
  color: #fff;
  flex-shrink: 0;
}

.genre-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 20px;
}

.genre-chip {
  padding: 6px 14px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
  color: var(--text-dim);
  font-size: 12.5px;
  cursor: pointer;
  transition: all 0.2s var(--ease);
}

.genre-chip:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.08);
}

.genre-chip.active {
  color: var(--text);
  background: var(--accent-gradient);
  border-color: transparent;
  font-weight: 700;
}

.artist-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 16px;
}

.artist-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 20px 14px 16px;
  border-radius: 18px;
  border: 1px solid var(--line);
  background: var(--surface);
  color: var(--text);
  cursor: pointer;
  text-align: center;
  transition: transform 0.2s var(--ease), border-color 0.2s var(--ease);
}

.artist-card:hover {
  transform: translateY(-3px);
  border-color: var(--accent);
}

.avatar-wrap {
  width: 82px;
  height: 82px;
  border-radius: 50%;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--accent-gradient);
  color: #fff;
  font-size: 28px;
  font-weight: 800;
}

.avatar-wrap img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.artist-name {
  font-size: 15px;
  font-weight: 700;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.artist-meta {
  font-size: 12px;
  min-height: 16px;
}

.artist-stats {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 11.5px;
  color: var(--text-dim);
}

.artist-stats span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  justify-content: center;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin-top: 24px;
  font-size: 12.5px;
}

@media (max-width: 640px) {
  .artist-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 12px;
  }

  .page-head h1 {
    font-size: 24px;
  }
}
</style>
