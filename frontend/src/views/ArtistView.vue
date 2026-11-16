<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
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

/** 打赏歌手（SRS SET-01：礼物目录 + 数量，歌手 50% 分成） */
const tipOpen = ref(false)
const gifts = ref([])
const selectedGiftId = ref(null)
const giftQty = ref(1)
const tipRemark = ref('')
const tipping = ref(false)
const tipSummary = ref({ totalCoins: 0, count: 0 })

const selectedGift = computed(() => gifts.value.find((g) => g.id === selectedGiftId.value) || null)
const tipAmount = computed(() => (selectedGift.value ? selectedGift.value.priceCoin * giftQty.value : 0))

async function loadGifts() {
  if (gifts.value.length) return
  try {
    gifts.value = (await musicApi.gifts()) || []
    if (!selectedGiftId.value && gifts.value.length) {
      selectedGiftId.value = gifts.value[0].id
    }
  } catch {
    gifts.value = []
  }
}

async function loadTipSummary() {
  try {
    tipSummary.value = (await musicApi.tipSummary(artistId.value)) || { totalCoins: 0, count: 0 }
  } catch {
    tipSummary.value = { totalCoins: 0, count: 0 }
  }
}

async function openTip() {
  if (!userStore.isLoggedIn) {
    toast.info('登录后即可打赏歌手')
    return
  }
  await loadGifts()
  giftQty.value = 1
  tipRemark.value = ''
  tipOpen.value = true
}

async function submitTip() {
  if (!artist.value) return
  if (!selectedGift.value) {
    toast.info('请选择要赠送的礼物')
    return
  }
  if (!giftQty.value || giftQty.value < 1 || giftQty.value > 99) {
    toast.info('礼物数量只能是 1~99')
    return
  }
  tipping.value = true
  try {
    const data = await musicApi.tip({
      singerId: artist.value.id,
      giftId: selectedGift.value.id,
      quantity: Number(giftQty.value),
      remark: tipRemark.value.trim() || null
    })
    toast.success(`已赠送 ${selectedGift.value.name} ×${giftQty.value}，感谢支持 ${artist.value.name}${data?.balance != null ? '，余额 ' + data.balance + ' 星币' : ''}`)
    tipOpen.value = false
    await loadTipSummary()
    await loadGiftFeed()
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
/** 是否已关注该歌手（登录后由详情接口带回，切换后以接口返回为准） */
const following = ref(false)
const followBusy = ref(false)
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
    following.value = Boolean(data.following)
    loadTipSummary()
    hotSongs.value = data.hotSongs || []
    albums.value = data.albums || []
    loadMoments()
    loadGiftFeed()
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

/** 送礼播报（SRS SET-01）：最近打赏公开可见，只有歌手本人能回复感谢（接口用 canReply 控制） */
const giftFeed = ref([])
/** 送礼榜：按当前播报聚合送礼人星币，取前 3 名 */
const weeklyTopGifters = computed(() => {
  const map = new Map()
  for (const item of giftFeed.value) {
    const name = item.fromUserName || '匿名用户'
    const row = map.get(name) || { name, coins: 0, count: 0 }
    row.coins += Number(item.coins) || 0
    row.count += 1
    map.set(name, row)
  }
  return [...map.values()].sort((a, b) => b.coins - a.coins).slice(0, 3)
})
const giftFeedLoading = ref(false)
const replyOpen = ref(false)
const replyTarget = ref(null)
const replyContent = ref('')
const replySaving = ref(false)
const replyError = ref('')
let giftTimer = null

async function loadGiftFeed() {
  giftFeedLoading.value = true
  try {
    const data = await musicApi.giftFeed({ singerId: artistId.value, limit: 12 })
    giftFeed.value = Array.isArray(data) ? data : []
  } catch {
    giftFeed.value = []
  } finally {
    giftFeedLoading.value = false
  }
}

/** 默认感谢文案：感谢某某老板送来的某某礼物，祝老板… */
function defaultThankText(item) {
  const gift = item.giftName ? `${item.giftName} ×${item.quantity || 1}` : `${item.coins || 0} 星币`
  return `感谢${item.fromUserName}老板送来的${gift}，祝老板听歌愉快、天天开心！`
}

function openReply(item) {
  replyTarget.value = item
  replyContent.value = item.replyContent || defaultThankText(item)
  replyError.value = ''
  replyOpen.value = true
}

async function submitReply() {
  if (!replyTarget.value || replySaving.value) return
  const text = replyContent.value.trim()
  if (!text) {
    replyError.value = '请填写感谢内容'
    return
  }
  if (text.length > 500) {
    replyError.value = '感谢内容最多 500 字'
    return
  }
  replySaving.value = true
  replyError.value = ''
  try {
    await musicApi.replyTip(replyTarget.value.id, text)
    toast.success('感谢已发送')
    replyOpen.value = false
    replyTarget.value = null
    await loadGiftFeed()
  } catch (e) {
    replyError.value = e.message || '回复失败'
  } finally {
    replySaving.value = false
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

/** 关注 / 取关歌手：幂等，粉丝数以接口返回值回填，避免本地加减出现并发误差 */
async function toggleFollow() {
  if (!artist.value || followBusy.value) return
  if (!userStore.isLoggedIn) {
    toast.info('登录后才能关注歌手')
    return
  }
  followBusy.value = true
  try {
    const data = following.value
      ? await musicApi.unfollowArtist(artist.value.id)
      : await musicApi.followArtist(artist.value.id)
    following.value = Boolean(data?.following)
    if (data && data.followerCount != null) {
      artist.value.followerCount = data.followerCount
    }
    toast.success(following.value ? `已关注 ${artist.value.name}` : `已取消关注 ${artist.value.name}`)
  } catch (e) {
    toast.error(e?.message || '操作失败，请稍后再试')
  } finally {
    followBusy.value = false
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
onMounted(() => {
  load()
  loadGiftFeed()
  // 送礼播报 10 秒轮询一次，模拟直播间的实时播报
  giftTimer = setInterval(() => {
    if (!document.hidden) loadGiftFeed()
  }, 10000)
})
onBeforeUnmount(() => {
  if (giftTimer) clearInterval(giftTimer)
})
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
              <button
                class="btn follow-btn"
                :class="{ 'is-following': following }"
                :disabled="followBusy"
                :title="following ? '点击取消关注' : '关注该歌手，第一时间收到新歌'"
                @click="toggleFollow"
              >
                <AppIcon :name="following ? 'check' : 'heart'" :size="15" :filled="following" />
                {{ followBusy ? '处理中…' : following ? '已关注' : '关注' }}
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
              <p class="section-sub">歌手发布的最新图文 / 视频</p>
            </div>
          </div>
          <div class="moment-list">
            <article v-for="item in moments" :key="item.id" class="moment-card glass">
              <header class="moment-head">
                <span class="moment-name">{{ item.singerName || artist.name }}</span>
                <span class="faint">{{ (item.createTime || '').replace('T', ' ').slice(0, 16) }}</span>
              </header>
              <p class="moment-content">{{ item.content }}</p>
              <video
                v-if="item.mediaType === 'VIDEO' && item.videoUrl"
                :src="item.videoUrl"
                class="moment-video"
                controls
                preload="metadata"
              />
              <div v-else-if="momentImages(item).length" class="moment-images">
                <img v-for="(src, i) in momentImages(item)" :key="i" :src="src" :alt="`动态图片 ${i + 1}`" loading="lazy" />
              </div>
              <button v-if="item.songId" class="moment-song" @click="playLinkedSong(item)">
                <AppIcon name="music" :size="13" />
                {{ item.songTitle || '关联歌曲' }}
              </button>
            </article>
          </div>
        </section>

        <!-- 送礼播报（SRS SET-01）：公开可见，只有歌手本人能回复感谢 -->
        <section v-if="giftFeed.length" class="section gift-feed-section">
          <div class="section-head">
            <div>
              <h2 class="section-title">送礼播报</h2>
              <p class="section-sub">最新打赏与歌手的感谢回复（每 10 秒自动刷新）</p>
            </div>
          </div>
          <div v-if="weeklyTopGifters.length" class="gift-rank">
            <span class="gift-rank-title">送礼榜</span>
            <span v-for="(g, i) in weeklyTopGifters" :key="g.name" class="gift-rank-item">
              <em>{{ ['🥇', '🥈', '🥉'][i] }}</em>
              {{ g.name }}
              <b>{{ formatCount(g.coins) }}</b>
            </span>
          </div>
          <ul class="gift-feed-list">
            <li v-for="item in giftFeed" :key="item.id" class="gift-feed-item glass">
              <div class="gift-feed-line">
                <span class="gift-sender">{{ item.fromUserName }}</span>
                <span class="faint">送给</span>
                <span class="gift-singer">{{ item.singerName || artist.name }}</span>
                <strong class="gift-badge">{{ item.giftName || '打赏' }} ×{{ item.quantity || 1 }}</strong>
                <span class="faint">{{ formatCount(item.coins) }} 星币</span>
                <span class="faint gift-feed-time">{{ (item.createTime || '').replace('T', ' ').slice(0, 16) }}</span>
              </div>
              <p v-if="item.remark" class="gift-feed-remark">“{{ item.remark }}”</p>
              <div v-if="item.replyContent" class="gift-feed-reply">
                <span class="gift-reply-name">{{ item.replyByName || item.singerName }}：</span>
                {{ item.replyContent }}
              </div>
              <button
                v-if="item.canReply"
                class="btn btn-ghost btn-xs gift-reply-btn"
                @click="openReply(item)"
              >
                {{ item.replyContent ? '修改感谢' : '回复感谢' }}
              </button>
            </li>
          </ul>
        </section>
      </div>
    </template>

    <BaseModal
      v-model="tipOpen"
      :title="`打赏 ${artist?.name || ''}`"
      subtitle="选择礼物支持喜欢的音乐人（每份礼物按标价扣星币，歌手获得 50% 分成）"
      width="560px"
    >
      <div class="tip-form">
        <p class="tip-label">选择礼物</p>
        <div v-if="gifts.length" class="gift-grid">
          <button
            v-for="gift in gifts"
            :key="gift.id"
            type="button"
            class="gift-item"
            :class="{ active: selectedGiftId === gift.id }"
            @click="selectedGiftId = gift.id"
          >
            <span class="gift-icon">{{ gift.icon || '🎁' }}</span>
            <strong>{{ gift.name }}</strong>
            <em>{{ gift.priceCoin }} 星币</em>
          </button>
        </div>
        <p v-else class="tip-empty">礼物目录加载失败，请稍后重试</p>
        <label class="tip-custom">
          <span class="tip-label">数量（1~99）</span>
          <input v-model.number="giftQty" class="input gift-qty" type="number" min="1" max="99" step="1" />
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
          本次打赏 <strong>{{ tipAmount }}</strong> 星币
          <span v-if="selectedGift" class="faint">（{{ selectedGift.name }} ×{{ giftQty }}）</span>
        </p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="tipOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="tipping || !selectedGift" @click="submitTip">
          {{ tipping ? '打赏中…' : '确认打赏' }}
        </button>
      </template>
    </BaseModal>

    <!-- 回复感谢（SRS SET-01 送礼播报） -->
    <BaseModal
      v-model="replyOpen"
      title="回复感谢"
      :subtitle="replyTarget ? `${replyTarget.fromUserName} 送出 ${replyTarget.giftName || '打赏'} ×${replyTarget.quantity || 1}` : ''"
      width="520px"
    >
      <div class="reply-form">
        <label class="field-label">感谢内容（1~500 字，公开显示在送礼播报）</label>
        <textarea
          v-model="replyContent"
          class="input textarea reply-textarea"
          rows="5"
          maxlength="500"
          placeholder="感谢某某老板送来的某某礼物，祝老板…"
        />
        <span class="faint">{{ replyContent.length }} / 500</span>
        <p v-if="replyError" class="reply-error">{{ replyError }}</p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="replyOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="replySaving" @click="submitReply">
          {{ replySaving ? '发送中…' : '发送感谢' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
/* 歌手动态（SRS CRE-05） */
/* 送礼播报（SRS SET-01） */
.gift-feed-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.gift-feed-item {
  padding: 12px 14px;
  border-radius: 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  animation: gift-in 0.45s var(--ease, ease) both;
}

@keyframes gift-in {
  from {
    opacity: 0;
    transform: translateY(-10px) scale(0.98);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}

.gift-rank {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  padding: 8px 12px;
  border-radius: 12px;
  background: rgba(240, 200, 120, 0.08);
  border: 1px solid rgba(240, 200, 120, 0.18);
  font-size: 12.5px;
}

.gift-rank-title {
  color: #f0c878;
  font-weight: 700;
}

.gift-rank-item {
  color: var(--text-dim);
}

.gift-rank-item em {
  font-style: normal;
}

.gift-rank-item b {
  color: #f0c878;
  margin-left: 2px;
}

.gift-feed-line {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 13px;
}

.gift-sender {
  color: #a5e5ff;
  font-weight: 600;
}

.gift-singer {
  color: var(--text);
}

.gift-badge {
  padding: 1px 8px;
  border-radius: 99px;
  font-size: 12px;
  background: rgba(240, 200, 120, 0.15);
  color: #f0c878;
}

.gift-feed-time {
  margin-left: auto;
  font-size: 11.5px;
}

.gift-feed-remark {
  font-size: 12.5px;
  color: var(--text-dim);
}

.gift-feed-reply {
  font-size: 12.5px;
  line-height: 1.7;
  padding: 8px 10px;
  border-radius: 10px;
  background: rgba(165, 229, 255, 0.08);
  border-left: 2px solid rgba(165, 229, 255, 0.6);
}

.gift-reply-name {
  color: #a5e5ff;
  font-weight: 600;
}

.gift-reply-btn {
  align-self: flex-start;
}

.reply-form {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.reply-textarea {
  resize: vertical;
  min-height: 120px;
}

.reply-error {
  font-size: 12.5px;
  color: #ff9aa8;
}

.moment-list {  display: flex;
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

.moment-video {
  width: 100%;
  max-width: 520px;
  max-height: 420px;
  border-radius: 12px;
  background: #000;
  border: 1px solid var(--line);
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

.gift-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(96px, 1fr));
  gap: 8px;
}

.gift-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 10px 6px;
  border-radius: 12px;
  color: var(--text-dim);
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  transition: border-color 0.2s, background 0.2s, transform 0.2s;
}

.gift-item:hover {
  border-color: rgba(167, 139, 250, 0.4);
  transform: translateY(-1px);
}

.gift-item.active {
  color: var(--text);
  border-color: rgba(167, 139, 250, 0.75);
  background: rgba(167, 139, 250, 0.14);
}

.gift-icon {
  font-size: 24px;
  line-height: 1;
}

.gift-item strong {
  font-size: 12.5px;
}

.gift-item em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.gift-qty {
  width: 120px;
}

.tip-empty {
  font-size: 12.5px;
  color: var(--text-faint);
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
  flex-wrap: wrap;
  gap: 12px;
}

/* 关注按钮：未关注时粉色描边强调，已关注后收敛成中性样式，避免和「播放热门」抢焦点 */
.follow-btn {
  color: #fbcfe8;
  background: rgba(244, 114, 182, 0.12);
  border: 1px solid rgba(244, 114, 182, 0.45);
}

.follow-btn:hover {
  color: #fff;
  background: rgba(244, 114, 182, 0.22);
  border-color: rgba(244, 114, 182, 0.8);
  transform: translateY(-2px);
}

.follow-btn.is-following {
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.05);
  border-color: var(--line);
}

.follow-btn.is-following:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.1);
  border-color: var(--line-strong);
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
