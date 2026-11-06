<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { musicApi } from '@/api/music'
import { momentApi } from '@/api/moments'
import { usePlayerStore } from '@/stores/player'
import { useToastStore } from '@/stores/toast'
import { formatCount, initialOf } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import SongRow from '@/components/SongRow.vue'
import EmptyState from '@/components/EmptyState.vue'
import BaseModal from '@/components/BaseModal.vue'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const userStore = useUserStore()

/** 打赏歌手（SRS SET-01） */
const tipOpen = ref(false)
const tipPresets = [10, 50, 100, 520]
const tipCoins = ref(50)
const tipCustom = ref('')
const tipRemark = ref('')
const tipping = ref(false)
const tipSummary = ref({ totalCoins: 0, count: 0 })

const tipAmount = computed(() => {
  const custom = Number(tipCustom.value)
  if (custom > 0) return Math.floor(custom)
  return tipCoins.value
})

async function loadTipSummary() {
  try {
    tipSummary.value = (await musicApi.tipSummary(artistId.value)) || { totalCoins: 0, count: 0 }
  } catch {
    tipSummary.value = { totalCoins: 0, count: 0 }
  }
}

function openTip() {
  if (!userStore.isLoggedIn) {
    toast.info('登录后即可打赏歌手')
    return
  }
  tipCoins.value = 50
  tipCustom.value = ''
  tipRemark.value = ''
  tipOpen.value = true
}

async function submitTip() {
  if (!artist.value) return
  if (!tipAmount.value || tipAmount.value <= 0) {
    toast.info('请选择或填写打赏金额')
    return
  }
  tipping.value = true
  try {
    const data = await musicApi.tip({
      singerId: artist.value.id,
      coins: tipAmount.value,
      remark: tipRemark.value.trim() || null
    })
    toast.success(`打赏成功，感谢支持 ${artist.value.name}${data?.balance != null ? '，余额 ' + data.balance + ' 星币' : ''}`)
    tipOpen.value = false
    await loadTipSummary()
  } catch (e) {
    toast.error(e?.message || '打赏失败，请稍后再试')
  } finally {
    tipping.value = false
  }
}
const router = useRouter()
const player = usePlayerStore()
const toast = useToastStore()

const loading = ref(true)
const artist = ref(null)
const hotSongs = ref([])
const albums = ref([])
const albumOpen = ref(null)
const albumSongs = ref([])
const moments = ref([])

const artistId = computed(() => Number(route.params.id))

async function load() {
  loading.value = true
  albumOpen.value = null
  albumSongs.value = []
  moments.value = []
  try {
    const data = await musicApi.artist(artistId.value)
    artist.value = data.artist
    loadTipSummary()
    hotSongs.value = data.hotSongs || []
    albums.value = data.albums || []
    loadMoments()
  } catch (e) {
    toast.error(e.message || '歌手信息加载失败')
    router.replace('/')
  } finally {
    loading.value = false
  }
}

/** 歌手动态（SRS CRE-05）：公开接口，失败静默降级 */
async function loadMoments() {
  try {
    const data = await momentApi.bySinger({ singerId: artistId.value, page: 1, size: 6 })
    moments.value = (data?.records || []).map((m) => ({ ...m }))
  } catch {
    moments.value = []
  }
}

function momentImages(moment) {
  return (moment.images || '').split(',').map((s) => s.trim()).filter(Boolean)
}

async function playLinkedSong(moment) {
  if (!moment.songId) return
  try {
    const song = await musicApi.song(moment.songId)
    if (song) player.playQueue([song], 0)
  } catch (e) {
    toast.error(e?.message || '歌曲播放失败')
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
              <template v-if="tipSummary.totalCoins > 0">
                <span class="dot">·</span>
                <span class="muted">收到 {{ formatCount(tipSummary.totalCoins) }} 星币打赏</span>
              </template>
            </div>
            <p class="artist-bio">{{ artist.bio }}</p>
            <div class="artist-actions">
              <button class="btn btn-primary" @click="playAll(0)">
                <AppIcon name="play" :size="16" filled />
                播放热门
              </button>
              <button class="btn btn-ghost" @click="openTip">
                <AppIcon name="gem" :size="15" />
                打赏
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

        <!-- 歌手动态（SRS CRE-05） -->
        <section v-if="moments.length" class="section">
          <div class="section-head">
            <div>
              <h2 class="section-title">动态</h2>
              <p class="section-sub">歌手发布的最新图文</p>
            </div>
          </div>
          <div class="moment-list">
            <article v-for="item in moments" :key="item.id" class="moment-card glass">
              <header class="moment-head">
                <span class="moment-name">{{ item.singerName || artist.name }}</span>
                <span class="faint">{{ (item.createTime || '').replace('T', ' ').slice(0, 16) }}</span>
              </header>
              <p class="moment-content">{{ item.content }}</p>
              <div v-if="momentImages(item).length" class="moment-images">
                <img v-for="(src, i) in momentImages(item)" :key="i" :src="src" :alt="`动态图片 ${i + 1}`" loading="lazy" />
              </div>
              <button v-if="item.songId" class="moment-song" @click="playLinkedSong(item)">
                <AppIcon name="music" :size="13" />
                {{ item.songTitle || '关联歌曲' }}
              </button>
            </article>
          </div>
        </section>
      </div>
    </template>

    <BaseModal
      v-model="tipOpen"
      :title="`打赏 ${artist?.name || ''}`"
      subtitle="用星币支持喜欢的音乐人，打赏会全额计入歌手收益"
      width="520px"
    >
      <div class="tip-form">
        <p class="tip-label">选择金额（星币）</p>
        <div class="tip-presets">
          <button
            v-for="item in tipPresets"
            :key="item"
            type="button"
            class="tip-chip"
            :class="{ active: !tipCustom && tipCoins === item }"
            @click="tipCoins = item; tipCustom = ''"
          >
            {{ item }}
          </button>
        </div>
        <label class="tip-custom">
          <span class="tip-label">自定义金额</span>
          <input v-model="tipCustom" class="input" type="number" min="1" step="1" placeholder="例如：88" />
        </label>
        <p class="tip-label">留言（选填）</p>
        <textarea
          v-model="tipRemark"
          class="input tip-remark"
          rows="3"
          maxlength="200"
          placeholder="说点什么支持一下"
        />
        <p class="tip-total">
          本次打赏 <strong>{{ tipAmount || 0 }}</strong> 星币
        </p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="tipOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="tipping" @click="submitTip">
          {{ tipping ? '打赏中…' : '确认打赏' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
/* 歌手动态（SRS CRE-05） */
.moment-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.moment-card {
  border-radius: 18px;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.moment-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  font-size: 12px;
}

.moment-name {
  font-size: 13px;
  font-weight: 600;
}

.moment-content {
  font-size: 13.5px;
  line-height: 1.75;
  color: var(--text-dim);
  white-space: pre-wrap;
}

.moment-images {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
  gap: 8px;
}

.moment-images img {
  width: 100%;
  aspect-ratio: 1 / 1;
  object-fit: cover;
  border-radius: 12px;
  border: 1px solid var(--line);
}

.moment-song {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px;
  border-radius: 99px;
  font-size: 12px;
  color: var(--text-dim);
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
  transition: all 0.2s;
}

.moment-song:hover {
  color: var(--text);
  border-color: var(--line-strong);
}

/* 打赏弹窗（SRS SET-01） */
.tip-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.tip-label {
  font-size: 12.5px;
  color: var(--text-dim);
}

.tip-presets {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.tip-chip {
  min-width: 62px;
  padding: 8px 14px;
  border-radius: 12px;
  font-size: 13px;
  color: var(--text-dim);
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  transition: all 0.2s;
}

.tip-chip:hover {
  color: var(--text);
  border-color: var(--line-strong);
}

.tip-chip.active {
  color: #2a1c02;
  font-weight: 700;
  border-color: transparent;
  background: linear-gradient(135deg, #fde68a 0%, #f5d76e 46%, #fbbf24 100%);
}

.tip-custom {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.tip-remark {
  resize: vertical;
  min-height: 72px;
}

.tip-total {
  align-self: flex-end;
  font-size: 12.5px;
  color: var(--text-faint);
}

.tip-total strong {
  color: #f5d76e;
  font-size: 15px;
}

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
