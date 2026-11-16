<script setup>
/**
 * 用户主页（/user/:id）。
 *
 * 歌曲评论区点评论人昵称 / 头像进入：资料头部 + 音乐人资料 + 动态时间轴
 * （加入幻乐 / 成为音乐人 / 发布新歌 / 发布动态 / 发表乐评）。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { commentApi } from '@/api/comment'
import { musicApi } from '@/api/music'
import { socialApi } from '@/api/social'
import { userApi } from '@/api/user'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import { formatCount, formatDate, relativeTime } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import EmptyState from '@/components/EmptyState.vue'
import FollowListModal from '@/components/FollowListModal.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import VipBadge from '@/components/VipBadge.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const toast = useToastStore()

const loading = ref(true)
const error = ref('')
const profile = ref(null)
const stats = ref(null)
const feed = ref({ singer: null, songs: [], moments: [] })
const comments = ref([])
const followBusy = ref(false)
/** 时间轴筛选：all / work / moment / comment */
const filter = ref('all')

const userId = computed(() => Number(route.params.id))

const isSelf = computed(() => Number(userStore.userId) === userId.value)

const displayName = computed(() => {
  const data = profile.value
  return data?.nickname || data?.username || (Number.isFinite(userId.value) ? `星友${userId.value}` : '星友')
})

const signature = computed(() => String(profile.value?.signature || '').trim())
const joinedText = computed(() => formatDate(profile.value?.createTime))

const roleTag = computed(() => {
  const role = String(profile.value?.role || '').toUpperCase()
  if (role === 'ADMIN') return '平台管理员'
  if (role === 'ARTIST') return '音乐人'
  return ''
})

/** VIP 铭牌：NORMAL 不展示，到期显示「已过期」 */
const vipBadgeType = computed(() => {
  const type = String(profile.value?.vipType || '').toUpperCase()
  if (!type || type === 'NORMAL') return ''
  if (type === 'EXPERIENCE') return 'EXPERIENCE'
  const expire = profile.value?.vipExpireTime
  if (expire) {
    const time = new Date(String(expire).replace(' ', 'T')).getTime()
    if (Number.isFinite(time) && time < Date.now()) return 'EXPIRED'
  }
  return type === 'SVIP' ? 'SVIP' : 'VIP'
})

/** 头像挂件只给有效期内的 VIP / SVIP */
const pendantType = computed(() =>
  ['VIP', 'SVIP', 'EXPERIENCE'].includes(vipBadgeType.value) ? vipBadgeType.value : ''
)

const following = computed(() => stats.value?.following === true)
const isFriend = computed(() => stats.value?.friend === true)
const followedBy = computed(() => stats.value?.followedBy === true)

/** 该用户关注的歌手数（曲库 cre_singer_follow，和用户关注不是一套表） */
const followedArtistCount = ref(0)
/** 头部「关注」= 关注的人 + 关注的歌手（同一音乐人只算一次，后端 followingTotal 已去重） */
const followingTotal = computed(() => {
  const data = stats.value
  if (!data) return followedArtistCount.value
  if (data.followingTotal != null) return Number(data.followingTotal)
  return Number(data.followingCount ?? 0) + followedArtistCount.value
})

const statItems = computed(() => [
  { key: 'following', label: '关注', value: formatCount(followingTotal.value), clickable: true },
  { key: 'followers', label: '粉丝', value: formatCount(stats.value?.followerCount ?? 0), clickable: true },
  { key: 'friends', label: '好友', value: formatCount(stats.value?.friendCount ?? 0), clickable: false }
])

/* 点「关注」「粉丝」数字查看对应列表 */
const followModal = ref({ open: false, tab: 'following' })

function openFollows(tab) {
  if (!stats.value) return
  followModal.value = { open: true, tab }
}

async function reloadStats() {
  // 关系与歌手关注一起刷新：弹窗里取关歌手后，头部的「关注」数字要跟着减
  await Promise.all([
    socialApi
      .stats(userId.value)
      .then((data) => {
        stats.value = data || null
      })
      .catch(() => {
        // 关系刷新失败不打断页面
      }),
    musicApi
      .followingArtists(userId.value)
      .then((list) => {
        followedArtistCount.value = Array.isArray(list) ? list.length : 0
      })
      .catch(() => {
        followedArtistCount.value = 0
      })
  ])
}

/** 时间轴事件统一结构：{ key, type, icon, time, ... } */
const events = computed(() => {
  const list = []
  if (profile.value?.createTime) {
    list.push({
      key: 'join',
      type: 'JOIN',
      icon: 'sparkles',
      time: profile.value.createTime,
      text: '从这一天开始，星海里多了一位星友。'
    })
  }
  const singer = feed.value.singer
  if (singer?.createTime) {
    list.push({
      key: 'artist-' + singer.id,
      type: 'ARTIST',
      icon: 'crown',
      time: singer.createTime,
      text: [singer.genre, singer.region].filter(Boolean).join(' · ') || '开启了音乐人身份'
    })
  }
  feed.value.songs.forEach((song) => {
    list.push({
      key: 'song-' + song.id,
      type: 'SONG',
      icon: 'music',
      time: song.createTime || song.releaseDate,
      song
    })
  })
  feed.value.moments.forEach((moment) => {
    list.push({
      key: 'moment-' + moment.id,
      type: 'MOMENT',
      icon: 'forum',
      time: moment.createTime,
      moment
    })
  })
  comments.value.forEach((comment) => {
    list.push({
      key: 'comment-' + comment.id,
      type: 'COMMENT',
      icon: 'message',
      time: comment.createTime,
      comment
    })
  })
  return list.sort((a, b) => timeValue(b.time) - timeValue(a.time))
})

const filters = computed(() => [
  { key: 'all', label: '全部', count: events.value.length },
  { key: 'work', label: '作品', count: events.value.filter((e) => e.type === 'SONG').length },
  { key: 'moment', label: '动态', count: events.value.filter((e) => e.type === 'MOMENT').length },
  { key: 'comment', label: '乐评', count: events.value.filter((e) => e.type === 'COMMENT').length }
])

const visibleEvents = computed(() => {
  if (filter.value === 'work') return events.value.filter((e) => e.type === 'SONG')
  if (filter.value === 'moment') return events.value.filter((e) => e.type === 'MOMENT')
  if (filter.value === 'comment') return events.value.filter((e) => e.type === 'COMMENT')
  return events.value
})

function timeValue(value) {
  if (!value) return 0
  const date = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(date.getTime()) ? 0 : date.getTime()
}

function fullTime(value) {
  if (!value) return ''
  return String(value).slice(0, 16)
}

function eventTitle(event) {
  switch (event.type) {
    case 'JOIN':
      return '加入了幻乐'
    case 'ARTIST':
      return '成为了音乐人'
    case 'SONG':
      return `发布了新歌《${event.song.title}》`
    case 'MOMENT':
      return '发布了动态'
    case 'COMMENT':
      return event.comment.rootId
        ? `在《${event.comment.songTitle}》回复了乐评`
        : `在《${event.comment.songTitle}》留下乐评`
    default:
      return ''
  }
}

async function load() {
  const id = userId.value
  if (!Number.isFinite(id) || id <= 0) {
    error.value = '用户信息无效'
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  profile.value = null
  stats.value = null
  followedArtistCount.value = 0
  feed.value = { singer: null, songs: [], moments: [] }
  comments.value = []
  filter.value = 'all'
  try {
    const data = await userApi.profile(id)
    if (!data) {
      error.value = '用户不存在或已注销'
      loading.value = false
      return
    }
    profile.value = data
  } catch (e) {
    error.value = e?.message || '用户资料加载失败'
    loading.value = false
    return
  }
  // 社交计数（含关注的歌手）/ 曲库动态 / 乐评并行加载：单项失败不影响其它区块
  await Promise.all([
    reloadStats(),
    musicApi
      .userActivities(id)
      .then((data) => {
        feed.value = {
          singer: data?.singer || null,
          songs: Array.isArray(data?.songs) ? data.songs : [],
          moments: Array.isArray(data?.moments) ? data.moments : []
        }
      })
      .catch(() => {}),
    commentApi
      .userComments(id, 20)
      .then((data) => {
        comments.value = Array.isArray(data) ? data : []
      })
      .catch(() => {})
  ])
  loading.value = false
}

async function toggleFollow() {
  if (followBusy.value || !stats.value || isSelf.value) return
  followBusy.value = true
  const wasFollowing = following.value
  try {
    const relation = wasFollowing ? await socialApi.unfollow(userId.value) : await socialApi.follow(userId.value)
    const delta = wasFollowing ? -1 : 1
    stats.value = {
      ...stats.value,
      ...(relation || {}),
      followerCount: Math.max(0, Number(stats.value?.followerCount || 0) + delta)
    }
    if (relation?.friend) {
      toast.success('已互相关注，成为好友')
    } else {
      toast.success(wasFollowing ? '已取消关注' : '已关注，等对方回关就是好友')
    }
  } catch (e) {
    toast.error(e?.message || '操作失败')
  } finally {
    followBusy.value = false
  }
}

function openChat() {
  router.push({ name: 'social', query: { peer: String(userId.value) } })
}

function goProfile() {
  router.push({ name: 'profile' })
}

function openArtist() {
  const singer = feed.value.singer
  if (!singer) return
  router.push({ name: 'artist', params: { id: singer.id } })
}

function openSong(songId) {
  const id = Number(songId)
  if (!Number.isFinite(id) || id <= 0) return
  router.push({ name: 'song-forum', params: { id } })
}

function goBack() {
  if (window.history.length > 1) {
    router.back()
    return
  }
  router.push({ name: 'forum' })
}

watch(userId, () => load())
onMounted(load)
</script>

<template>
  <div class="user-page page">
    <div class="container">
      <nav class="user-nav">
        <button class="nav-back" type="button" @click="goBack">
          <AppIcon name="chevron-left" :size="15" />
          返回
        </button>
        <span class="nav-crumb">用户主页</span>
      </nav>

      <div v-if="loading" class="hero-skeleton glass">
        <div class="skeleton sk-avatar" />
        <div class="sk-lines">
          <div class="skeleton sk-line w40" />
          <div class="skeleton sk-line w70" />
          <div class="skeleton sk-line w55" />
        </div>
      </div>

      <section v-else-if="profile" class="user-hero glass">
        <div class="hero-cover" aria-hidden="true" />
        <div class="hero-body">
          <UserAvatar
            :src="profile.avatarUrl"
            :name="displayName"
            :size="96"
            ring
            :vip-type="pendantType"
          />
          <div class="hero-info">
            <div class="hero-name-row">
              <h1>{{ displayName }}</h1>
              <VipBadge v-if="vipBadgeType" :type="vipBadgeType" size="sm" />
              <span v-if="roleTag" class="role-chip">{{ roleTag }}</span>
              <span v-if="isFriend" class="friend-chip">好友</span>
            </div>
            <p class="hero-handle">
              <span v-if="profile.username">@{{ profile.username }}</span>
              <span class="hero-id">ID {{ profile.userNo || '—' }}</span>
              <span v-if="joinedText">加入于 {{ joinedText }}</span>
            </p>
            <p class="hero-sign" :class="{ empty: !signature }">
              {{ signature || '这个人很神秘，还没有留下签名' }}
            </p>
            <div class="hero-stats">
              <template v-for="item in statItems" :key="item.label">
                <button
                  v-if="item.clickable"
                  type="button"
                  class="hero-stat is-clickable"
                  :title="`查看${item.label}列表`"
                  @click="openFollows(item.key)"
                >
                  <strong>{{ item.value }}</strong>
                  <em>{{ item.label }}</em>
                </button>
                <span v-else class="hero-stat">
                  <strong>{{ item.value }}</strong>
                  <em>{{ item.label }}</em>
                </span>
              </template>
            </div>
          </div>
          <div class="hero-actions">
            <template v-if="isSelf">
              <button class="btn btn-primary btn-sm" type="button" @click="goProfile">
                <AppIcon name="edit" :size="14" />
                个人中心
              </button>
            </template>
            <template v-else>
              <button
                class="btn btn-sm"
                :class="following ? 'btn-ghost' : 'btn-primary'"
                type="button"
                :disabled="followBusy || !stats"
                @click="toggleFollow"
              >
                <AppIcon :name="following ? 'check' : 'plus'" :size="14" />
                {{ following ? '已关注' : '关注' }}
              </button>
              <button class="btn btn-ghost btn-sm" type="button" @click="openChat">
                <AppIcon name="message" :size="14" />
                私信
              </button>
            </template>
          </div>
        </div>
        <p v-if="!isSelf && followedBy" class="hero-note">TA 也关注了你</p>
        <p v-if="!stats" class="hero-note faint">社交数据暂时没加载出来，可以稍后刷新</p>
      </section>

      <section v-else class="user-error glass">
        <AppIcon name="user" :size="26" />
        <p>{{ error || '用户资料加载失败' }}</p>
        <button class="btn btn-ghost btn-sm" type="button" @click="load">重试</button>
      </section>

      <!-- 音乐人资料 -->
      <section v-if="profile && feed.singer" class="artist-panel glass">
        <div class="artist-head">
          <div>
            <p class="panel-eyebrow">ARTIST · 音乐人</p>
            <h2>{{ feed.singer.name }}</h2>
            <p class="artist-tags">
              <span v-if="feed.singer.genre" class="tag">{{ feed.singer.genre }}</span>
              <span v-if="feed.singer.region" class="tag ghost">{{ feed.singer.region }}</span>
            </p>
          </div>
          <button class="btn btn-ghost btn-sm" type="button" @click="openArtist">
            <AppIcon name="music" :size="14" />
            进入音乐人主页
          </button>
        </div>
        <p v-if="feed.singer.bio" class="artist-bio">{{ feed.singer.bio }}</p>
        <div class="artist-numbers">
          <span><strong>{{ feed.singer.songCount }}</strong> 首作品</span>
          <span><strong>{{ feed.singer.albumCount }}</strong> 张专辑</span>
          <span><strong>{{ formatCount(feed.singer.followerCount) }}</strong> 粉丝</span>
        </div>
      </section>

      <!-- 动态时间轴 -->
      <section class="feed-panel glass">
        <header class="feed-head">
          <div class="feed-title-block">
            <h2>TA 的动态</h2>
            <p class="feed-sub">发布的作品、动态与乐评都会出现在这里</p>
          </div>
          <div class="feed-filters">
            <button
              v-for="tab in filters"
              :key="tab.key"
              class="feed-filter"
              :class="{ active: filter === tab.key }"
              type="button"
              @click="filter = tab.key"
            >
              {{ tab.label }}
              <span v-if="tab.count" class="filter-count">{{ tab.count }}</span>
            </button>
          </div>
        </header>

        <ol v-if="visibleEvents.length" class="feed-list">
          <li v-for="event in visibleEvents" :key="event.key" class="feed-item">
            <span class="feed-dot" :class="'is-' + event.type.toLowerCase()">
              <AppIcon :name="event.icon" :size="15" />
            </span>
            <div class="feed-main">
              <div class="feed-line">
                <p class="feed-event">{{ eventTitle(event) }}</p>
                <span class="feed-time" :title="fullTime(event.time)">{{ relativeTime(event.time) }}</span>
              </div>

              <template v-if="event.type === 'SONG'">
                <button class="song-card" type="button" @click="openSong(event.song.id)">
                  <span class="song-cover">
                    <img v-if="event.song.coverUrl" :src="event.song.coverUrl" :alt="event.song.title" loading="lazy" />
                    <span v-else class="cover-fallback"><AppIcon name="music" :size="18" /></span>
                  </span>
                  <span class="song-info">
                    <strong>{{ event.song.title }}</strong>
                    <em>
                      {{ event.song.albumName || '单曲' }}
                      <template v-if="event.song.genre"> · {{ event.song.genre }}</template>
                    </em>
                  </span>
                  <span class="song-play">
                    <AppIcon name="play" :size="14" filled />
                    {{ formatCount(event.song.playCount) }}
                  </span>
                </button>
              </template>

              <template v-else-if="event.type === 'MOMENT'">
                <p class="feed-text">{{ event.moment.content }}</p>
                <div v-if="event.moment.images.length" class="moment-images">
                  <a
                    v-for="(image, index) in event.moment.images"
                    :key="event.key + '-img-' + index"
                    :href="image"
                    target="_blank"
                    rel="noopener"
                    class="moment-image"
                  >
                    <img :src="image" alt="动态图片" loading="lazy" />
                  </a>
                </div>
                <button
                  v-if="event.moment.songId"
                  class="linked-song"
                  type="button"
                  @click="openSong(event.moment.songId)"
                >
                  <AppIcon name="music" :size="13" />
                  关联作品《{{ event.moment.songTitle || '查看歌曲' }}》
                </button>
              </template>

              <template v-else-if="event.type === 'COMMENT'">
                <button class="comment-card" type="button" @click="openSong(event.comment.songId)">
                  <span class="comment-text">{{ event.comment.content }}</span>
                  <span class="comment-foot">
                    <span class="comment-song">
                      <AppIcon name="music" :size="12" />
                      {{ event.comment.songTitle }}
                    </span>
                    <span class="comment-likes">
                      <AppIcon name="heart" :size="12" />
                      {{ formatCount(event.comment.likeCount) }}
                    </span>
                  </span>
                </button>
              </template>

              <p v-else-if="event.type === 'ARTIST' && event.text" class="feed-text muted">{{ event.text }}</p>
              <p v-else-if="event.text" class="feed-text muted">{{ event.text }}</p>
            </div>
          </li>
        </ol>

        <EmptyState
          v-else
          icon="sparkles"
          :title="filter === 'all' ? 'TA 还没有公开动态' : '这个分类下还没有内容'"
          description="等 TA 发布新作品或动态，再来看看吧。"
        />
      </section>
    </div>
    <FollowListModal
      v-model="followModal.open"
      :user-id="userId"
      :tab="followModal.tab"
      :following-count="followingTotal"
      :follower-count="Number(stats?.followerCount || 0)"
      @changed="reloadStats"
    />
  </div>
</template>

<style scoped>
.user-nav {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0 18px;
  font-size: 12.5px;
  color: var(--text-faint);
}

.nav-back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 32px;
  padding: 0 12px 0 8px;
  border-radius: 99px;
  color: var(--text-dim);
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  transition: color 0.2s, background 0.2s, border-color 0.2s;
}

.nav-back:hover {
  color: var(--cyan);
  border-color: rgba(125, 211, 252, 0.35);
  background: rgba(125, 211, 252, 0.08);
}

.nav-crumb {
  color: var(--text-faint);
}

/* ------------------------------------------------------------ 资料头部 */
.user-hero {
  position: relative;
  overflow: hidden;
  border-radius: 22px;
  padding: 30px 28px 24px;
}

.hero-cover {
  position: absolute;
  inset: 0 0 auto;
  height: 148px;
  background:
    radial-gradient(circle at 18% 20%, rgba(125, 211, 252, 0.35), transparent 60%),
    radial-gradient(circle at 78% 6%, rgba(167, 139, 250, 0.4), transparent 58%),
    linear-gradient(115deg, #131a33, #1b1533 55%, #0d1326);
  opacity: 0.9;
  pointer-events: none;
}

.hero-cover::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, transparent 30%, rgba(9, 11, 20, 0.92) 100%);
}

.hero-body {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 20px;
  padding-top: 34px;
}

.hero-info {
  flex: 1;
  min-width: 0;
}

.hero-name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.hero-name-row h1 {
  font-size: 24px;
  font-weight: 800;
  letter-spacing: 0.01em;
  overflow-wrap: anywhere;
}

.role-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 6px;
  font-size: 11px;
  color: var(--violet);
  border: 1px solid rgba(167, 139, 250, 0.35);
  background: rgba(167, 139, 250, 0.12);
}

.friend-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 9px;
  border-radius: 99px;
  font-size: 11px;
  color: var(--cyan);
  border: 1px solid rgba(125, 211, 252, 0.32);
  background: rgba(125, 211, 252, 0.12);
}

.hero-handle {
  margin-top: 8px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 12px;
  color: var(--text-faint);
}

.hero-id {
  padding: 1px 8px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
}

.hero-sign {
  margin-top: 12px;
  max-width: 640px;
  font-size: 13.5px;
  line-height: 1.7;
  color: rgba(238, 241, 255, 0.86);
  white-space: pre-wrap;
  word-break: break-word;
}

.hero-sign.empty {
  color: var(--text-faint);
  font-style: italic;
}

.hero-stats {
  margin-top: 14px;
  display: flex;
  align-items: center;
  gap: 26px;
}

.hero-stat {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  font-size: 12px;
  color: var(--text-faint);
}

.hero-stat strong {
  font-size: 17px;
  font-weight: 700;
  color: var(--text);
}

.hero-stat em {
  font-style: normal;
}

/* 关注 / 粉丝可点开列表 */
.hero-stat.is-clickable {
  padding: 4px 10px;
  margin: -4px -10px;
  border-radius: 999px;
  border: 1px solid transparent;
  background: transparent;
  cursor: pointer;
  transition: background 0.2s, border-color 0.2s;
}

.hero-stat.is-clickable:hover {
  background: rgba(125, 211, 252, 0.08);
  border-color: rgba(125, 211, 252, 0.22);
}

.hero-stat.is-clickable:hover em,
.hero-stat.is-clickable:hover strong {
  color: var(--cyan);
}

.hero-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  padding-top: 46px;
  flex-shrink: 0;
}

.hero-note {
  position: relative;
  margin-top: 14px;
  font-size: 11.5px;
  color: var(--violet);
}

.hero-note.faint {
  color: var(--text-faint);
}

/* ------------------------------------------------------------ 骨架 / 错误 */
.hero-skeleton {
  display: flex;
  align-items: center;
  gap: 20px;
  padding: 34px 28px;
  border-radius: 22px;
}

.sk-avatar {
  width: 96px;
  height: 96px;
  border-radius: 50%;
  flex-shrink: 0;
}

.sk-lines {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sk-line {
  height: 14px;
  border-radius: 8px;
}

.sk-line.w40 {
  width: 40%;
}

.sk-line.w70 {
  width: 70%;
}

.sk-line.w55 {
  width: 55%;
}

.user-error {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 42px 24px;
  border-radius: 22px;
  color: var(--text-faint);
  font-size: 13.5px;
}

/* ------------------------------------------------------------ 音乐人资料 */
.artist-panel {
  margin-top: 18px;
  padding: 20px 22px;
  border-radius: 18px;
}

.artist-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.panel-eyebrow {
  font-size: 10.5px;
  letter-spacing: 0.18em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.artist-head h2 {
  margin-top: 6px;
  font-size: 19px;
  font-weight: 700;
}

.artist-tags {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.artist-tags .tag {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 10px;
  border-radius: 99px;
  font-size: 11px;
  color: var(--cyan);
  border: 1px solid rgba(125, 211, 252, 0.28);
  background: rgba(125, 211, 252, 0.1);
}

.artist-tags .tag.ghost {
  color: var(--text-dim);
  border-color: var(--line);
  background: rgba(255, 255, 255, 0.04);
}

.artist-bio {
  margin-top: 14px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--text-dim);
  white-space: pre-wrap;
  word-break: break-word;
}

.artist-numbers {
  margin-top: 14px;
  display: flex;
  align-items: center;
  gap: 24px;
  font-size: 12px;
  color: var(--text-faint);
}

.artist-numbers strong {
  margin-right: 4px;
  font-size: 16px;
  font-weight: 700;
  color: var(--text);
}

/* ------------------------------------------------------------ 动态时间轴 */
.feed-panel {
  margin-top: 18px;
  padding: 22px 22px 26px;
  border-radius: 18px;
}

.feed-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 14px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--line);
}

.feed-head h2 {
  font-size: 17px;
  font-weight: 700;
}

.feed-sub {
  margin-top: 6px;
  font-size: 11.5px;
  color: var(--text-faint);
}

.feed-filters {
  display: inline-flex;
  gap: 4px;
  padding: 4px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
}

.feed-filter {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 14px;
  border-radius: 99px;
  font-size: 12px;
  color: var(--text-dim);
  transition: color 0.2s, background 0.2s;
}

.feed-filter:hover {
  color: var(--text);
}

.feed-filter.active {
  color: #080a14;
  font-weight: 700;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
}

.filter-count {
  font-size: 10.5px;
  opacity: 0.75;
}

.feed-list {
  list-style: none;
  margin: 6px 0 0;
  padding: 0;
}

.feed-item {
  position: relative;
  display: flex;
  gap: 14px;
  padding: 18px 0 6px;
}

.feed-item:not(:last-child)::after {
  content: '';
  position: absolute;
  left: 15px;
  top: 48px;
  bottom: -14px;
  width: 1px;
  background: linear-gradient(180deg, rgba(167, 139, 250, 0.28), rgba(255, 255, 255, 0.05));
}

.feed-dot {
  position: relative;
  z-index: 1;
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  flex-shrink: 0;
  color: var(--cyan);
  border: 1px solid rgba(125, 211, 252, 0.3);
  background: rgba(125, 211, 252, 0.1);
}

.feed-dot.is-song {
  color: #f5d76e;
  border-color: rgba(245, 215, 110, 0.35);
  background: rgba(245, 215, 110, 0.1);
}

.feed-dot.is-moment {
  color: var(--violet);
  border-color: rgba(167, 139, 250, 0.35);
  background: rgba(167, 139, 250, 0.12);
}

.feed-dot.is-comment {
  color: #f9a8d4;
  border-color: rgba(249, 168, 212, 0.32);
  background: rgba(249, 168, 212, 0.1);
}

.feed-main {
  flex: 1;
  min-width: 0;
}

.feed-line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.feed-event {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text);
  overflow-wrap: anywhere;
}

.feed-time {
  flex-shrink: 0;
  font-size: 11px;
  color: var(--text-faint);
  white-space: nowrap;
}

.feed-text {
  margin-top: 8px;
  font-size: 13px;
  line-height: 1.75;
  color: rgba(238, 241, 255, 0.86);
  white-space: pre-wrap;
  word-break: break-word;
}

.feed-text.muted {
  color: var(--text-dim);
}

/* 作品卡片 */
.song-card {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  max-width: 520px;
  padding: 10px 14px 10px 10px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  text-align: left;
  transition: border-color 0.2s, background 0.2s, transform 0.2s;
}

.song-card:hover {
  border-color: rgba(125, 211, 252, 0.32);
  background: rgba(125, 211, 252, 0.06);
  transform: translateY(-1px);
}

.song-cover {
  width: 46px;
  height: 46px;
  border-radius: 10px;
  overflow: hidden;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  background: linear-gradient(140deg, rgba(167, 139, 250, 0.32), rgba(125, 211, 252, 0.25));
}

.song-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cover-fallback {
  color: rgba(8, 10, 20, 0.75);
}

.song-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.song-info strong {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.song-info em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.song-play {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex-shrink: 0;
  font-size: 11.5px;
  color: var(--text-faint);
}

/* 动态图片 */
.moment-images {
  margin-top: 10px;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(88px, 1fr));
  gap: 8px;
  max-width: 520px;
}

.moment-image {
  display: block;
  aspect-ratio: 1;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--line);
}

.moment-image img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.3s var(--ease);
}

.moment-image:hover img {
  transform: scale(1.05);
}

.linked-song {
  margin-top: 10px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 12px;
  border-radius: 99px;
  font-size: 11.5px;
  color: var(--cyan);
  border: 1px solid rgba(125, 211, 252, 0.3);
  background: rgba(125, 211, 252, 0.08);
}

.linked-song:hover {
  background: rgba(125, 211, 252, 0.16);
}

/* 乐评卡片 */
.comment-card {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
  max-width: 560px;
  padding: 12px 14px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  text-align: left;
  transition: border-color 0.2s, background 0.2s;
}

.comment-card:hover {
  border-color: rgba(249, 168, 212, 0.32);
  background: rgba(249, 168, 212, 0.06);
}

.comment-text {
  font-size: 13px;
  line-height: 1.7;
  color: rgba(238, 241, 255, 0.88);
  word-break: break-word;
}

.comment-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 11px;
  color: var(--text-faint);
}

.comment-song,
.comment-likes {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.comment-song {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ------------------------------------------------------------ 移动端 */
@media (max-width: 720px) {
  .user-hero {
    padding: 22px 18px 20px;
    border-radius: 18px;
  }

  .hero-cover {
    height: 118px;
  }

  .hero-body {
    flex-direction: column;
    align-items: flex-start;
    padding-top: 20px;
    gap: 14px;
  }

  .hero-name-row h1 {
    font-size: 20px;
  }

  .hero-stats {
    gap: 18px;
  }

  .hero-actions {
    width: 100%;
    padding-top: 0;
    flex-wrap: wrap;
  }

  .hero-actions .btn {
    flex: 1;
    min-width: 120px;
  }

  .artist-head {
    flex-direction: column;
  }

  .feed-panel {
    padding: 18px 16px 22px;
    border-radius: 18px;
  }

  .feed-head {
    align-items: flex-start;
  }

  .feed-filters {
    width: 100%;
    overflow-x: auto;
    scrollbar-width: none;
  }

  .feed-filter {
    padding: 0 12px;
    white-space: nowrap;
  }

  .feed-item {
    gap: 10px;
  }

  .feed-item:not(:last-child)::after {
    left: 14px;
  }

  .feed-dot {
    width: 30px;
    height: 30px;
  }

  .song-card {
    max-width: 100%;
  }

  .comment-card {
    max-width: 100%;
  }

  .artist-numbers {
    gap: 16px;
    flex-wrap: wrap;
  }
}
</style>
