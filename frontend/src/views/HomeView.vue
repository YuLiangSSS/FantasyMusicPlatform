<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { musicApi } from '@/api/music'
import { libraryApi } from '@/api/library'
import { notificationApi } from '@/api/notification'
import { usePlayerStore } from '@/stores/player'
import { useLibraryStore } from '@/stores/library'
import { usePreviewStore } from '@/stores/preview'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import { formatCount, greeting, initialOf, relativeTime } from '@/utils/format'
import StarField from '@/components/StarField.vue'
import SongRow from '@/components/SongRow.vue'
import SongCard from '@/components/SongCard.vue'
import AppIcon from '@/components/AppIcon.vue'
import BaseModal from '@/components/BaseModal.vue'

const router = useRouter()
const player = usePlayerStore()
const library = useLibraryStore()
const preview = usePreviewStore()
const userStore = useUserStore()
const toast = useToastStore()

const loading = ref(true)
const home = ref({
  banners: [],
  hotSongs: [],
  newSongs: [],
  genres: [],
  artists: [],
  albums: [],
  hotKeywords: []
})
const localSongs = ref([])
const totalSongs = ref(0)
const artistTotal = ref(0)
const activeBanner = ref(0)
const hotRef = ref(null)

/** 首页广告与公告（公开，登录/未登录都可见） */
const homeAds = ref([])
const homeNotices = ref([])
const noticesOpen = ref(false)
const activeNotice = ref(null)

const noticeTypeText = {
  system: '公告',
  activity: '活动',
  audit: '审核',
  vip: '会员',
  interact: '互动'
}

const guess = ref({ songs: [], source: 'HOT', genres: [], page: 1, total: 0, hasMore: false, cached: false })
const guessLoading = ref(false)
const guessError = ref('')
const guessScroller = ref(null)
const removingIds = ref([])
/** SVC-10：本轮推荐的曝光批次号，点击回写时带回去 */
const guessBatchId = ref('')

const featured = computed(() => home.value.banners[activeBanner.value] || null)
const guessSubtitle = computed(() => {
  if (guess.value.source === 'GENRE' && guess.value.genres?.length) {
    return `根据你最近的收藏与播放，猜你会喜欢 ${guess.value.genres.join(' · ')}`
  }
  return '先从全站热门开始，多听几首，推荐会越来越懂你'
})

function goHot() {
  hotRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

function playFeatured() {
  if (!featured.value) return
  player.playSong(featured.value, home.value.banners)
}

function playHot(song) {
  player.playSong(song, home.value.hotSongs)
}

function playNew(song) {
  player.playSong(song, home.value.newSongs)
}

function playLocal(song) {
  player.playSong(song, localSongs.value)
}

function playGuess(song) {
  player.playSong(song, guess.value.songs)
  // SVC-10 效果回写：点击/播放上报（失败不影响播放）
  libraryApi
    .clickRecommend({ songId: song.id, scene: 'GUESS', batchId: guessBatchId.value || undefined })
    .catch(() => {})
}

async function loadGuess(page = 1, refresh = false) {
  if (!userStore.isLoggedIn) return
  preview.stop()
  guessLoading.value = true
  guessError.value = ''
  removingIds.value = []
  try {
    const data = await libraryApi.guessLike({ page, size: 8, refresh })
    if (data) {
      guess.value = {
        songs: data.songs || [],
        source: data.source || 'HOT',
        genres: data.genres || [],
        page: data.page || 1,
        total: data.total || 0,
        hasMore: Boolean(data.hasMore),
        cached: Boolean(data.cached)
      }
      if (guessScroller.value) guessScroller.value.scrollTo({ left: 0, behavior: 'smooth' })
      // SVC-10 效果回写：曝光上报，拿到批次号供点击归因
      const ids = (guess.value.songs || []).map((item) => item.id).filter(Boolean)
      if (ids.length) {
        libraryApi
          .exposeRecommend({ songIds: ids, scene: 'GUESS' })
          .then((r) => {
            guessBatchId.value = r?.batchId || ''
          })
          .catch(() => {})
      }
    }
  } catch (e) {
    guessError.value = e.message || '推荐加载失败'
  } finally {
    guessLoading.value = false
  }
}

function nextGuess() {
  if (guessLoading.value) return
  loadGuess((guess.value.page || 1) + 1)
}

/**
 * 不感兴趣：先让卡片淡出移除，再提交后端；
 * 成功后弹 6 秒的「撤销」Toast，撤销时把卡片插回原位置。
 */
async function dislikeGuess(song) {
  const index = guess.value.songs.findIndex((item) => item.id === song.id)
  if (index < 0) return
  if (preview.songId === song.id) preview.stop()
  const scrollLeft = guessScroller.value?.scrollLeft || 0
  removingIds.value = [...removingIds.value, song.id]
  await new Promise((resolve) => setTimeout(resolve, 240))
  guess.value.songs.splice(index, 1)
  guess.value.total = Math.max(0, guess.value.total - 1)
  removingIds.value = removingIds.value.filter((id) => id !== song.id)

  try {
    await libraryApi.dislike(song.id)
    toast.push('已减少此类推荐', 'info', 6000, {
      label: '撤销',
      onClick: async () => {
        try {
          await libraryApi.undoDislike(song.id)
          const insertAt = Math.min(index, guess.value.songs.length)
          guess.value.songs.splice(insertAt, 0, song)
          guess.value.total += 1
          await nextTick()
          // 恢复删除前的滚动位置，保证撤销后能立刻看到卡片回到原位
          guessScroller.value?.scrollTo({ left: scrollLeft, behavior: 'auto' })
          toast.success('已撤销')
        } catch (e) {
          toast.error(e.message || '撤销失败，请稍后再试')
        }
      }
    })
  } catch (e) {
    const insertAt = Math.min(index, guess.value.songs.length)
    guess.value.songs.splice(insertAt, 0, song)
    guess.value.total += 1
    toast.error(e.message || '操作失败，请稍后再试')
  }
}

function toggleFavorite(song) {
  if (!localStorage.getItem('fantasy_token')) {
    toast.info('登录后才能收藏喜欢的音乐')
    router.push({ name: 'login', query: { redirect: '/' } })
    return
  }
  library.toggleFavorite(song)
}

function goGenre(genre) {
  router.push({ name: 'search', query: { keyword: genre, type: 'song' } })
}

const GENRE_EN = {
  电子: 'ELECTRONIC',
  流行: 'POP',
  民谣: 'FOLK',
  古风: 'GUFENG',
  摇滚: 'ROCK',
  'R&B': 'RHYTHM & BLUES',
  说唱: 'HIP-HOP',
  轻音乐: 'AMBIENT'
}

async function load() {
  loading.value = true
  try {
    const [homeData, localResult, allSongs, artists] = await Promise.all([
      musicApi.home(),
      musicApi.search({ keyword: '本地珍藏', type: 'song', page: 1, size: 12 }).catch(() => null),
      musicApi.songs({ page: 1, size: 1 }).catch(() => null),
      musicApi.artists({ page: 1, size: 100 }).catch(() => [])
    ])
    home.value = homeData || home.value
    localSongs.value = localResult?.songs || []
    totalSongs.value = allSongs?.total || 0
    if (Array.isArray(artists) && artists.length) {
      artistTotal.value = artists.length
      home.value.artists = artists.slice(0, 8)
    }
    if (!home.value.artists?.length) home.value.artists = []
  } catch (e) {
    toast.error(e.message || '首页加载失败')
  } finally {
    loading.value = false
  }
}

let bannerTimer = null

/** 加载首页广告与公告（公开接口，失败静默，不阻塞首页） */
async function loadPromos() {
  const [ads, notices] = await Promise.all([
    musicApi.adList().catch(() => []),
    notificationApi.activeNotices().catch(() => [])
  ])
  homeAds.value = Array.isArray(ads) ? ads.slice(0, 6) : []
  homeNotices.value = Array.isArray(notices) ? notices.slice(0, 5) : []
}

function openNotice(notice) {
  activeNotice.value = notice
  noticesOpen.value = true
}

function closeNotice() {
  noticesOpen.value = false
}

function openAd(ad, event) {
  if (!ad?.linkUrl) {
    event?.preventDefault()
    return
  }
  // 有跳转地址时放行 <a> 默认行为打开新窗口；这里只兜底阻止冒泡
}

onMounted(async () => {
  await load()
  loadPromos()
  if (userStore.isLoggedIn) loadGuess()
  await nextTick()
  bannerTimer = setInterval(() => {
    if (home.value.banners.length > 1) {
      activeBanner.value = (activeBanner.value + 1) % home.value.banners.length
    }
  }, 7000)
})

onBeforeUnmount(() => {
  if (bannerTimer) clearInterval(bannerTimer)
})
</script>

<template>
  <div class="home page">
    <section class="hero">
      <StarField :density="0.00019" :drift="0.07" />
      <div class="planet-wrap">
        <div class="planet" />
        <div class="planet-edge" />
      </div>
      <div class="aurora aurora-a" />
      <div class="aurora aurora-b" />
      <div class="hero-fade" />

      <div class="container hero-inner">
        <span class="hero-badge">
          <AppIcon name="sparkles" :size="13" />
          FANTASY MUSIC · 星海计划 2026
        </span>

        <h1 class="hero-title">
          幻乐<span class="hero-title-dot">.</span>
        </h1>
        <p class="hero-en">FANTASY&nbsp;&nbsp;MUSIC</p>

        <p class="hero-slogan">在星海里，听见整个宇宙的声音</p>
        <p class="hero-desc">
          由 Nacos 服务发现与 Spring Cloud 微服务驱动的沉浸式音乐平台<br />
          星选曲库 · 沉浸播放 · 滚动歌词 · 私人歌单
        </p>

        <div class="hero-actions">
          <button class="btn btn-primary hero-btn" @click="playFeatured">
            <AppIcon name="play" :size="16" filled />
            立即聆听
          </button>
          <button class="btn btn-ghost hero-btn" @click="goHot">
            探索曲库
            <AppIcon name="arrow-right" :size="16" />
          </button>
        </div>

        <div class="hero-stats">
          <div class="hero-stat">
            <strong>{{ totalSongs || 69 }}</strong>
            <span>首星选单曲</span>
          </div>
          <i class="stat-line" />
          <div class="hero-stat">
            <strong>{{ artistTotal || 19 }}</strong>
            <span>位音乐人</span>
          </div>
          <i class="stat-line" />
          <div class="hero-stat">
            <strong>{{ home.genres.length || 8 }}</strong>
            <span>种风格流派</span>
          </div>
        </div>
      </div>

      <div class="hero-banner container">
        <div class="banner-track">
          <button
            v-for="(song, index) in home.banners"
            :key="song.id"
            class="banner-card"
            :class="{ active: index === activeBanner }"
            @click="activeBanner = index; player.playSong(song, home.banners)"
          >
            <img :src="song.coverUrl" :alt="song.title" />
            <span class="banner-shade" />
            <span class="banner-meta">
              <em>星选推荐 {{ String(index + 1).padStart(2, '0') }}</em>
              <strong>{{ song.title }}</strong>
              <span>{{ song.artistName }}</span>
            </span>
            <span class="banner-play"><AppIcon name="play" :size="14" filled /></span>
          </button>
        </div>
      </div>
    </section>

    <!-- 平台公告 + 广告位（公开展示） -->
    <div v-if="homeNotices.length || homeAds.length" class="container promo-wrap">
      <section v-if="homeNotices.length" class="notice-bar glass" aria-label="平台公告">
        <span class="notice-bar-label">
          <AppIcon name="bell" :size="15" />
          平台公告
        </span>
        <button class="notice-bar-main" type="button" @click="openNotice(homeNotices[0])">
          <span class="notice-type">{{ noticeTypeText[homeNotices[0].noticeType] || '公告' }}</span>
          <span class="notice-title">{{ homeNotices[0].title }}</span>
          <span class="notice-content">{{ homeNotices[0].content }}</span>
        </button>
        <button
          v-if="homeNotices.length > 1"
          class="notice-bar-more"
          type="button"
          @click="openNotice(homeNotices[0]); noticesOpen = true"
        >
          查看全部 {{ homeNotices.length }} 条
          <AppIcon name="chevron-right" :size="14" />
        </button>
      </section>

      <section v-if="homeAds.length" class="ad-strip" aria-label="推广广告">
        <a
          v-for="ad in homeAds"
          :key="ad.id"
          class="ad-card"
          :href="ad.linkUrl || undefined"
          :target="ad.linkUrl ? '_blank' : undefined"
          :rel="ad.linkUrl ? 'noopener noreferrer' : undefined"
          @click="openAd(ad, $event)"
        >
          <img v-if="ad.coverUrl" :src="ad.coverUrl" :alt="ad.title" />
          <span v-else class="ad-cover-fallback">{{ ad.title }}</span>
          <span class="ad-overlay">
            <span class="ad-tag">广告</span>
            <strong class="ad-title">{{ ad.title }}</strong>
            <span v-if="ad.advertiser" class="ad-advertiser">{{ ad.advertiser }}</span>
          </span>
        </a>
      </section>
    </div>

    <div class="container">
      <section ref="hotRef" class="section fade-up">
        <div class="section-head">
          <div>
            <h2 class="section-title">热门推荐</h2>
            <p class="section-sub">全站播放量最高的星选单曲，{{ greeting() }}，来一首？</p>
          </div>
          <router-link to="/search?keyword=星" class="more-link">
            更多好歌 <AppIcon name="arrow-right" :size="14" />
          </router-link>
        </div>

        <div v-if="loading" class="hot-grid">
          <div v-for="i in 8" :key="i" class="skeleton hot-skeleton" />
        </div>
        <div v-else class="hot-grid">
          <div class="hot-column">
            <SongRow
              v-for="(song, index) in home.hotSongs.slice(0, 5)"
              :key="song.id"
              :song="song"
              :index="index"
              rank
              @play="playHot"
            />
          </div>
          <div class="hot-column">
            <SongRow
              v-for="(song, index) in home.hotSongs.slice(5, 10)"
              :key="song.id"
              :song="song"
              :index="index + 5"
              rank
              @play="playHot"
            />
          </div>
        </div>
      </section>

      <section v-if="userStore.isLoggedIn" class="section guess-section">
        <div class="section-head">
          <div>
            <h2 class="section-title">猜你喜欢</h2>
            <p class="section-sub">{{ guessSubtitle }}</p>
          </div>
          <div class="guess-actions">
            <span v-if="guess.total" class="guess-count">{{ guess.total }} 首候选</span>
            <button class="btn btn-ghost btn-sm" :disabled="guessLoading" @click="nextGuess">
              <AppIcon name="refresh" :size="14" :class="{ 'guess-spin': guessLoading }" />
              {{ guessLoading ? '加载中…' : '换一批' }}
            </button>
          </div>
        </div>

        <p v-if="guessError" class="guess-error">
          {{ guessError }}
          <button class="guess-retry" @click="loadGuess(1, true)">重试</button>
        </p>

        <div v-if="guessLoading && !guess.songs.length" class="guess-scroll">
          <div v-for="i in 5" :key="i" class="guess-item">
            <div class="skeleton guess-skeleton" />
          </div>
        </div>
        <div v-else-if="guess.songs.length" ref="guessScroller" class="guess-scroll">
          <div
            v-for="song in guess.songs"
            :key="song.id"
            class="guess-item"
            :class="{ removing: removingIds.includes(song.id) }"
          >
            <SongCard
              :song="song"
              show-dislike
              show-preview
              @play="playGuess"
              @favorite="toggleFavorite"
              @dislike="dislikeGuess"
            />
          </div>
        </div>
        <p v-else-if="!guessLoading" class="guess-empty">
          暂时没有推荐内容
          <button class="guess-retry" @click="loadGuess(1, true)">重新加载</button>
        </p>
      </section>

      <section class="section">
        <div class="section-head">
          <div>
            <h2 class="section-title">新歌首发</h2>
            <p class="section-sub">刚刚抵达幻乐的声音，抢先听</p>
          </div>
          <button class="more-link" @click="router.push({ name: 'search', query: { keyword: '2026' } })">
            查看全部 <AppIcon name="arrow-right" :size="14" />
          </button>
        </div>

        <div v-if="loading" class="card-grid">
          <div v-for="i in 6" :key="i" class="skeleton card-skeleton" />
        </div>
        <div v-else class="card-grid">
          <SongCard
            v-for="song in home.newSongs.slice(0, 6)"
            :key="song.id"
            :song="song"
            @play="playNew"
            @favorite="toggleFavorite"
          />
        </div>
      </section>

      <section v-if="localSongs.length" class="section">
        <div class="section-head">
          <div>
            <h2 class="section-title">本地珍藏</h2>
            <p class="section-sub">来自本地的真实音频，完整收录，原汁原味</p>
          </div>
          <span class="badge"><AppIcon name="disc" :size="12" /> 真实音频</span>
        </div>

        <div class="card-grid local-grid">
          <SongCard
            v-for="song in localSongs"
            :key="song.id"
            :song="song"
            @play="playLocal"
            @favorite="toggleFavorite"
          />
        </div>
      </section>

      <section class="section">
        <div class="section-head">
          <div>
            <h2 class="section-title">风格流派</h2>
            <p class="section-sub">从电子到古风，总有一种声音属于你</p>
          </div>
        </div>
        <div class="genre-row">
          <button
            v-for="(genre, index) in home.genres"
            :key="genre"
            class="genre-card"
            :style="{ '--i': index }"
            @click="goGenre(genre)"
          >
            <span class="genre-name">{{ genre }}</span>
            <span class="genre-en">{{ GENRE_EN[genre] || 'GENRE' }}</span>
            <AppIcon name="arrow-right" :size="16" class="genre-arrow" />
          </button>
        </div>
      </section>

      <section class="section">
        <div class="section-head">
          <div>
            <h2 class="section-title">音乐人</h2>
            <p class="section-sub">把他们装进耳机，也装进整个夜晚</p>
          </div>
          <router-link to="/artists" class="more-link">
            全部音乐人 <AppIcon name="arrow-right" :size="14" />
          </router-link>
        </div>

        <div class="artist-row">
          <button
            v-for="artist in home.artists"
            :key="artist.id"
            class="artist-card"
            @click="router.push(`/artist/${artist.id}`)"
          >
            <span class="artist-avatar">
              <img v-if="artist.avatarUrl" :src="artist.avatarUrl" :alt="artist.name" loading="lazy" />
              <span v-else class="artist-fallback">{{ initialOf(artist.name) }}</span>
              <i class="artist-ring" />
            </span>
            <strong>{{ artist.name }}</strong>
            <em>{{ formatCount(artist.followerCount) }} 粉丝</em>
          </button>
        </div>
      </section>

      <section class="section">
        <div class="section-head">
          <div>
            <h2 class="section-title">新碟上架</h2>
            <p class="section-sub">用一整张专辑，讲一个完整的故事</p>
          </div>
        </div>

        <div class="album-row">
          <button
            v-for="album in home.albums"
            :key="album.id"
            class="album-card"
            @click="router.push(`/artist/${album.artistId}`)"
          >
            <span class="album-cover">
              <img :src="album.coverUrl" :alt="album.title" loading="lazy" />
              <span class="album-shade" />
            </span>
            <strong>{{ album.title }}</strong>
            <em>{{ album.artistName }}</em>
            <span class="album-date">{{ album.releaseDate }}</span>
          </button>
        </div>
      </section>

      <footer class="site-footer">
        <div class="footer-brand">
          <span class="footer-dot" />
          <strong>幻乐 Fantasy Music</strong>
        </div>
        <p>Nacos · Spring Cloud · Spring Boot 3 · MySQL · Redis · Vue 3</p>
        <p class="faint">音乐是宇宙留给人间的回声 · 课程实践项目</p>
      </footer>
    </div>

    <BaseModal
      :model-value="noticesOpen"
      title="平台公告"
      :subtitle="homeNotices.length ? `共 ${homeNotices.length} 条生效中的公告` : ''"
      width="520px"
      @update:model-value="noticesOpen = $event"
    >
      <div class="notice-modal-list">
        <article
          v-for="notice in homeNotices"
          :key="notice.id"
          class="notice-modal-item"
          :class="{ active: activeNotice && activeNotice.id === notice.id }"
          @click="activeNotice = notice"
        >
          <div class="notice-modal-head">
            <span class="notice-type">{{ noticeTypeText[notice.noticeType] || '公告' }}</span>
            <strong>{{ notice.title }}</strong>
          </div>
          <p class="notice-modal-content">{{ notice.content }}</p>
          <span v-if="notice.publishTime" class="notice-modal-time">{{ relativeTime(notice.publishTime) }}</span>
        </article>
      </div>
    </BaseModal>
  </div>
</template>

<style scoped>
.home {
  padding-top: 0;
}

/* ------------------------------------------------------------ 公告 / 广告（首页公开区） */
.promo-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
  margin-top: -46px;
  margin-bottom: 30px;
  position: relative;
  z-index: 3;
}

.notice-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  border-radius: var(--radius);
  overflow: hidden;
}

.notice-bar-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  font-size: 12.5px;
  font-weight: 700;
  color: var(--cyan);
}

.notice-bar-main {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  text-align: left;
  color: var(--text-dim);
  font-size: 13px;
  overflow: hidden;
}

.notice-bar-main:hover .notice-title {
  color: var(--text);
}

.notice-type {
  flex-shrink: 0;
  padding: 1px 8px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 700;
  color: var(--violet);
  background: rgba(167, 139, 250, 0.12);
  border: 1px solid rgba(167, 139, 250, 0.3);
}

.notice-title {
  flex-shrink: 0;
  max-width: 40%;
  font-weight: 600;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.notice-content {
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  color: var(--text-faint);
}

.notice-bar-more {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 12px;
  color: var(--cyan);
}

.ad-strip {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 14px;
}

.ad-card {
  position: relative;
  display: block;
  aspect-ratio: 16 / 7;
  border-radius: var(--radius);
  overflow: hidden;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  transition: transform 0.25s var(--ease), border-color 0.25s var(--ease);
}

.ad-card:hover {
  transform: translateY(-2px);
  border-color: rgba(125, 211, 252, 0.4);
}

.ad-card img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.ad-cover-fallback {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  padding: 12px;
  text-align: center;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-dim);
}

.ad-overlay {
  position: absolute;
  inset: auto 0 0 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 24px 12px 10px;
  background: linear-gradient(to top, rgba(5, 6, 13, 0.9), transparent);
}

.ad-tag {
  align-self: flex-start;
  padding: 1px 7px;
  border-radius: 4px;
  font-size: 10px;
  font-weight: 700;
  color: #cbd5e1;
  background: rgba(0, 0, 0, 0.5);
  border: 1px solid rgba(255, 255, 255, 0.2);
}

.ad-title {
  font-size: 13.5px;
  color: #fff;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ad-advertiser {
  font-size: 11.5px;
  color: rgba(255, 255, 255, 0.65);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.notice-modal-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-height: 60vh;
  overflow-y: auto;
}

.notice-modal-item {
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  cursor: pointer;
  transition: border-color 0.2s var(--ease);
}

.notice-modal-item.active,
.notice-modal-item:hover {
  border-color: rgba(125, 211, 252, 0.4);
}

.notice-modal-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
}

.notice-modal-content {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-dim);
  white-space: pre-wrap;
}

.notice-modal-time {
  display: inline-block;
  margin-top: 8px;
  font-size: 11.5px;
  color: var(--text-faint);
}

@media (max-width: 760px) {
  .promo-wrap {
    margin-top: -20px;
    gap: 12px;
  }

  .notice-bar {
    flex-wrap: wrap;
  }

  .notice-title {
    max-width: 100%;
  }

  .notice-content {
    display: none;
  }

  .ad-strip {
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
    gap: 10px;
  }
}

/* ------------------------------------------------------------ Hero */
.hero {
  position: relative;
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: calc(var(--header-height) + 40px + var(--safe-top)) 0 60px;
  overflow: hidden;
  isolation: isolate;
}

.planet-wrap {
  position: absolute;
  inset: 0;
  z-index: 0;
  overflow: hidden;
  pointer-events: none;
}

.planet {
  position: absolute;
  left: 50%;
  top: -186vw;
  width: 230vw;
  height: 230vw;
  transform: translateX(-50%);
  border-radius: 50%;
  background:
    radial-gradient(circle at 50% 76%, #16294b 0%, #0e1a30 34%, #080d1a 58%, #05060d 76%);
  box-shadow:
    0 -2px 40px rgba(96, 165, 250, 0.28),
    0 -30px 160px rgba(59, 130, 246, 0.22),
    inset 0 12px 90px rgba(96, 165, 250, 0.18);
}

.planet-edge {
  position: absolute;
  left: 50%;
  top: 6.2%;
  width: 130vw;
  height: 220px;
  transform: translateX(-50%);
  background: radial-gradient(ellipse 60% 50% at 50% 0%, rgba(147, 197, 253, 0.42), rgba(59, 130, 246, 0.16) 46%, transparent 72%);
  filter: blur(26px);
  mix-blend-mode: screen;
}

.aurora {
  position: absolute;
  border-radius: 50%;
  filter: blur(90px);
  z-index: 0;
  pointer-events: none;
  opacity: 0.5;
}

.aurora-a {
  width: 680px;
  height: 420px;
  left: -8%;
  top: 18%;
  background: radial-gradient(circle, rgba(56, 189, 248, 0.5), transparent 68%);
  animation: float 16s ease-in-out infinite;
}

.aurora-b {
  width: 720px;
  height: 460px;
  right: -10%;
  top: 30%;
  background: radial-gradient(circle, rgba(192, 132, 252, 0.44), transparent 68%);
  animation: float 20s ease-in-out infinite reverse;
}

.hero-fade {
  position: absolute;
  inset: auto 0 0 0;
  height: 260px;
  background: linear-gradient(180deg, transparent, var(--bg) 88%);
  z-index: 1;
  pointer-events: none;
}

.hero-inner {
  position: relative;
  z-index: 3;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  animation: fadeUp 0.9s var(--ease) both;
}

.hero-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  padding: 0 16px;
  border-radius: 99px;
  font-size: 11.5px;
  letter-spacing: 0.18em;
  color: rgba(214, 232, 255, 0.86);
  border: 1px solid rgba(147, 197, 253, 0.28);
  background: rgba(30, 58, 95, 0.28);
  backdrop-filter: blur(12px);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.08), 0 0 40px rgba(56, 189, 248, 0.14);
}

.hero-title {
  margin-top: 26px;
  font-size: clamp(72px, 11vw, 148px);
  line-height: 0.96;
  font-weight: 900;
  letter-spacing: 0.04em;
  background: linear-gradient(180deg, #ffffff 6%, #cfe4ff 38%, #a7b8e8 64%, rgba(140, 158, 208, 0.55) 100%);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  filter: drop-shadow(0 18px 60px rgba(59, 130, 246, 0.35));
}

.hero-title-dot {
  background: var(--accent-gradient);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.hero-en {
  margin-top: 16px;
  font-size: clamp(11px, 1.1vw, 15px);
  letter-spacing: 0.62em;
  color: rgba(190, 208, 240, 0.62);
  text-transform: uppercase;
  padding-left: 0.62em;
}

.hero-slogan {
  margin-top: 30px;
  font-size: clamp(19px, 2.1vw, 28px);
  font-weight: 500;
  letter-spacing: 0.06em;
  color: #e8eefc;
}

.hero-desc {
  margin-top: 16px;
  font-size: 13.5px;
  line-height: 2;
  color: rgba(154, 163, 191, 0.92);
  letter-spacing: 0.02em;
}

.hero-actions {
  margin-top: 36px;
  display: flex;
  align-items: center;
  gap: 16px;
}

.hero-btn {
  height: 48px;
  padding: 0 26px;
  font-size: 14px;
}

.hero-stats {
  margin-top: 52px;
  display: flex;
  align-items: center;
  gap: 28px;
  padding: 18px 34px;
  border-radius: 99px;
  border: 1px solid rgba(255, 255, 255, 0.07);
  background: rgba(255, 255, 255, 0.028);
  backdrop-filter: blur(16px);
}

.hero-stat {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.hero-stat strong {
  font-size: 22px;
  font-weight: 800;
  background: var(--accent-gradient);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.hero-stat span {
  font-size: 12px;
  color: var(--text-faint);
}

.stat-line {
  width: 1px;
  height: 18px;
  background: var(--line);
}

.hero-banner {
  position: relative;
  z-index: 3;
  margin-top: 52px;
  animation: fadeUp 1.1s var(--ease) 0.15s both;
}

.banner-track {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14px;
}

.banner-card {
  position: relative;
  height: 118px;
  border-radius: 16px;
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, 0.08);
  text-align: left;
  transition: all 0.4s var(--ease);
}

.banner-card img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0.75;
  transition: transform 0.6s var(--ease), opacity 0.3s;
}

.banner-card:hover img {
  transform: scale(1.08);
  opacity: 0.95;
}

.banner-card.active {
  border-color: rgba(167, 139, 250, 0.5);
  box-shadow: 0 20px 50px -24px rgba(167, 139, 250, 0.8);
}

.banner-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(90deg, rgba(5, 6, 13, 0.86), rgba(5, 6, 13, 0.3) 70%, transparent);
}

.banner-meta {
  position: absolute;
  left: 16px;
  bottom: 14px;
  right: 44px;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.banner-meta em {
  font-style: normal;
  font-size: 9px;
  letter-spacing: 0.22em;
  color: rgba(190, 208, 240, 0.7);
  text-transform: uppercase;
}

.banner-meta strong {
  font-size: 15px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.banner-meta span {
  font-size: 11.5px;
  color: var(--text-faint);
}

.banner-play {
  position: absolute;
  right: 12px;
  top: 12px;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #06070d;
  background: rgba(255, 255, 255, 0.9);
  opacity: 0;
  transform: scale(0.8);
  transition: all 0.3s var(--ease);
}

.banner-card:hover .banner-play,
.banner-card.active .banner-play {
  opacity: 1;
  transform: scale(1);
}

.hero-scroll {
  position: absolute;
  bottom: 26px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 3;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: var(--text-faint);
  cursor: pointer;
}

.hero-scroll span {
  font-size: 9px;
  letter-spacing: 0.4em;
}

.hero-scroll i {
  width: 1px;
  height: 34px;
  background: linear-gradient(180deg, rgba(167, 139, 250, 0.9), transparent);
  animation: scrollLine 2.2s ease-in-out infinite;
}

@keyframes scrollLine {
  0%,
  100% {
    opacity: 0.25;
    transform: scaleY(0.6);
  }
  50% {
    opacity: 1;
    transform: scaleY(1);
  }
}

/* ------------------------------------------------------------ 内容区 */
.hot-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px 26px;
}

.hot-skeleton {
  height: 62px;
  margin: 6px 0;
}

/* ------------------------------------------------------------ 猜你喜欢 */
.guess-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.guess-count {
  font-size: 11.5px;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
}

.guess-scroll {
  display: flex;
  gap: 20px;
  overflow-x: auto;
  scroll-snap-type: x mandatory;
  padding-bottom: 8px;
  scrollbar-width: none;
  /* 移除卡片时不触发浏览器滚动锚定，撤销后卡片仍在原位置可见 */
  overflow-anchor: none;
}

.guess-scroll::-webkit-scrollbar {
  display: none;
}

.guess-item {
  flex: 0 0 176px;
  min-width: 0;
  scroll-snap-align: start;
  transition: opacity 0.24s var(--ease), transform 0.24s var(--ease);
}

.guess-item.removing {
  opacity: 0;
  transform: scale(0.92) translateY(6px);
}

.guess-skeleton {
  aspect-ratio: 0.78;
  border-radius: 16px;
}

.guess-error,
.guess-empty {
  font-size: 12.5px;
  color: var(--text-faint);
  padding: 18px 20px;
  border-radius: 14px;
  border: 1px dashed var(--line);
  background: rgba(255, 255, 255, 0.02);
}

.guess-error {
  color: #fca5a5;
}

.guess-retry {
  margin-left: 8px;
  font-size: 12px;
  color: var(--cyan);
  text-decoration: underline;
}

.guess-spin {
  animation: guessSpin 1s linear infinite;
}

@keyframes guessSpin {
  to {
    transform: rotate(360deg);
  }
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 26px 20px;
}

.card-skeleton {
  aspect-ratio: 0.78;
}

.local-grid {
  grid-template-columns: repeat(5, 1fr);
}

.genre-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.genre-card {
  position: relative;
  height: 104px;
  border-radius: 18px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  justify-content: center;
  gap: 6px;
  padding: 0 22px;
  border: 1px solid var(--line);
  background:
    radial-gradient(120% 140% at 100% 0%, rgba(167, 139, 250, 0.18), transparent 60%),
    radial-gradient(120% 140% at 0% 100%, rgba(125, 211, 252, 0.14), transparent 60%),
    rgba(255, 255, 255, 0.03);
  transition: all 0.35s var(--ease);
}

.genre-card:hover {
  transform: translateY(-4px);
  border-color: rgba(167, 139, 250, 0.4);
  box-shadow: 0 26px 50px -30px rgba(167, 139, 250, 0.6);
}

.genre-name {
  font-size: 20px;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.genre-en {
  font-size: 9px;
  letter-spacing: 0.28em;
  color: var(--text-faint);
}

.genre-arrow {
  position: absolute;
  right: 20px;
  bottom: 20px;
  color: var(--text-faint);
  transition: all 0.3s;
}

.genre-card:hover .genre-arrow {
  color: var(--cyan);
  transform: translateX(4px);
}

.artist-row {
  display: grid;
  grid-template-columns: repeat(8, 1fr);
  gap: 18px;
}

.artist-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 18px 8px;
  border-radius: 18px;
  transition: background 0.3s;
}

.artist-card:hover {
  background: rgba(255, 255, 255, 0.035);
}

.artist-avatar {
  position: relative;
  width: 92px;
  height: 92px;
  border-radius: 50%;
  overflow: visible;
}

.artist-avatar img {
  width: 100%;
  height: 100%;
  border-radius: 50%;
  object-fit: cover;
  transition: transform 0.45s var(--ease);
}

.artist-card:hover .artist-avatar img {
  transform: scale(1.06);
}

.artist-fallback {
  display: grid;
  place-items: center;
  width: 100%;
  height: 100%;
  border-radius: 50%;
  font-size: 30px;
  font-weight: 800;
  color: rgba(255, 255, 255, 0.9);
  background: linear-gradient(135deg, rgba(167, 139, 250, 0.65), rgba(56, 189, 248, 0.5));
}

.artist-ring {
  position: absolute;
  inset: -5px;
  border-radius: 50%;
  border: 1px solid rgba(255, 255, 255, 0.12);
  transition: all 0.4s var(--ease);
}

.artist-card:hover .artist-ring {
  inset: -8px;
  border-color: rgba(167, 139, 250, 0.55);
  box-shadow: 0 0 30px rgba(167, 139, 250, 0.3);
}

.artist-card strong {
  font-size: 13.5px;
  font-weight: 600;
  text-align: center;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.artist-card em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.album-row {
  display: grid;
  grid-template-columns: repeat(8, 1fr);
  gap: 20px;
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
  box-shadow: 0 18px 40px -26px rgba(0, 0, 0, 0.9);
  transition: transform 0.4s var(--ease), box-shadow 0.4s var(--ease);
}

.album-card:hover .album-cover {
  transform: translateY(-5px);
  box-shadow: 0 28px 50px -26px rgba(0, 0, 0, 1), 0 0 0 1px rgba(125, 211, 252, 0.25);
}

.album-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.55s var(--ease);
}

.album-card:hover .album-cover img {
  transform: scale(1.05);
}

.album-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, transparent 60%, rgba(3, 4, 10, 0.5));
}

.album-card strong {
  display: block;
  margin-top: 11px;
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
  font-size: 11.5px;
  color: var(--text-dim);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.album-date {
  display: block;
  margin-top: 3px;
  font-size: 10.5px;
  color: var(--text-faint);
}

.site-footer {
  margin-top: 96px;
  padding: 38px 0 20px;
  border-top: 1px solid var(--line);
  text-align: center;
}

.footer-brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
}

.footer-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--accent-gradient);
  box-shadow: 0 0 14px rgba(167, 139, 250, 0.8);
}

.site-footer p {
  margin-top: 10px;
  font-size: 12px;
  color: var(--text-faint);
  letter-spacing: 0.04em;
}

@media (max-width: 1200px) {
  .card-grid {
    grid-template-columns: repeat(4, 1fr);
  }

  .local-grid {
    grid-template-columns: repeat(4, 1fr);
  }

  .artist-row,
  .album-row {
    grid-template-columns: repeat(4, 1fr);
    gap: 22px;
  }

  .banner-track {
    grid-template-columns: repeat(2, 1fr);
  }

  .genre-row {
    grid-template-columns: repeat(3, 1fr);
  }
}

@media (max-width: 900px) {
  .hot-grid {
    grid-template-columns: 1fr;
  }

  .card-grid,
  .local-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .artist-row,
  .album-row {
    grid-template-columns: repeat(3, 1fr);
  }

  .genre-row {
    grid-template-columns: repeat(2, 1fr);
  }

  .hero-stats {
    gap: 16px;
    padding: 14px 20px;
  }

  .hero-stat strong {
    font-size: 18px;
  }

  .hero-stat span {
    font-size: 11px;
  }
}

@media (max-width: 760px) {
  .hero {
    padding-top: calc(var(--header-height) + 24px + var(--safe-top));
    padding-bottom: 24px;
    justify-content: flex-start;
  }

  .more-link {
    white-space: nowrap;
    flex-shrink: 0;
  }

  .hero-inner {
    margin-top: 18px;
  }

  .hero-badge {
    height: 28px;
    padding: 0 12px;
    font-size: 10px;
    letter-spacing: 0.12em;
  }

  .hero-title {
    margin-top: 22px;
    font-size: clamp(64px, 21vw, 104px);
  }

  .hero-en {
    margin-top: 10px;
    font-size: 10px;
    letter-spacing: 0.42em;
  }

  .hero-slogan {
    margin-top: 24px;
    font-size: 17px;
    letter-spacing: 0.02em;
  }

  .hero-desc {
    margin-top: 12px;
    font-size: 11.5px;
    line-height: 1.95;
    padding: 0 6px;
  }

  .hero-actions {
    margin-top: 26px;
    gap: 10px;
  }

  .hero-btn {
    height: 44px;
    padding: 0 20px;
    font-size: 13px;
  }

  .hero-stats {
    margin-top: 30px;
    gap: 12px;
    padding: 12px 16px;
    width: 100%;
    justify-content: space-between;
  }

  .hero-stat {
    flex-direction: column;
    align-items: center;
    gap: 3px;
  }

  .hero-stat strong {
    font-size: 17px;
  }

  .hero-stat span {
    font-size: 10px;
    white-space: nowrap;
  }

  .stat-line {
    height: 24px;
  }

  .hero-banner {
    margin-top: 30px;
    width: 100%;
  }

  .banner-track {
    display: flex;
    gap: 10px;
    overflow-x: auto;
    scroll-snap-type: x mandatory;
    padding-bottom: 6px;
    scrollbar-width: none;
  }

  .banner-track::-webkit-scrollbar {
    display: none;
  }

  .banner-card {
    flex: 0 0 78%;
    height: 104px;
    scroll-snap-align: start;
  }

  .guess-actions {
    gap: 8px;
  }

  .guess-count {
    display: none;
  }

  .guess-scroll {
    gap: 14px;
  }

  .guess-item {
    flex: 0 0 148px;
  }

  .banner-meta strong {
    font-size: 14px;
  }

  .section-head {
    align-items: flex-start;
    gap: 10px;
  }

  .section-sub {
    line-height: 1.6;
  }

  .genre-card {
    height: 88px;
    padding: 0 16px;
  }

  .genre-name {
    font-size: 17px;
  }

  .artist-row,
  .album-row {
    grid-template-columns: repeat(3, 1fr);
    gap: 14px;
  }

  .artist-avatar {
    width: 74px;
    height: 74px;
  }

  .artist-card {
    padding: 10px 4px;
  }

  .artist-card strong {
    font-size: 12px;
  }

  .album-card strong {
    font-size: 12px;
  }
}
</style>
