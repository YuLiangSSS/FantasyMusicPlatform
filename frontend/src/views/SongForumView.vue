<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { commentApi } from '@/api/comment'
import { musicApi } from '@/api/music'
import { userApi } from '@/api/user'
import { usePlayerStore } from '@/stores/player'
import { useToastStore } from '@/stores/toast'
import { useUserStore } from '@/stores/user'
import { useVipStore } from '@/stores/vip'
import { formatTime, formatCount } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import EmptyState from '@/components/EmptyState.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import ReportDialog from '@/components/ReportDialog.vue'
import AdUnlockDialog from '@/components/AdUnlockDialog.vue'

const route = useRoute()
const router = useRouter()
const player = usePlayerStore()
const toast = useToastStore()
const userStore = useUserStore()
const vip = useVipStore()
const purchased = ref(false)
/** 看广告解锁（SRS VIP-05 / ADM-05：付费单曲与会员歌曲都支持） */
const adOpen = ref(false)
const adUnlocked = ref(false)

/** 是否展示「看广告免费听」：付费单曲未购买，或会员歌曲当前会员等级不够 */
const adAvailable = computed(() => {
  const level = song.value?.songLevel ?? 0
  if (adUnlocked.value) return false
  if (level === 3) return !purchased.value
  if (level === 1) return vip.level < 1
  if (level === 2) return vip.level < 2
  return false
})

const MAX_LEN = 200
const PAGE_SIZE = 10

const songId = computed(() => Number(route.params.id))
const song = ref(null)
const songLoading = ref(true)
const songError = ref('')

const sort = ref('latest')
const comments = ref([])
const total = ref(0)
const page = ref(1)
const pages = ref(0)
const lastBatchCount = ref(0)
const loading = ref(true)
const loadingMore = ref(false)
const listError = ref('')
const listTopRef = ref(null)

const draft = ref('')
const submitting = ref(false)
const draftLength = computed(() => draft.value.length)
const canSubmit = computed(
  () => !submitting.value && draft.value.trim().length > 0 && draft.value.length <= MAX_LEN
)

/** 当前正在回复的目标：{ commentId, rootId, replyToUserId, nickname } */
const replyTarget = ref(null)
const replyDraft = ref('')
const replySubmitting = ref(false)
const replyInputRef = ref(null)

const likingIds = ref([])
/** 用户信息缓存：userId -> UserVO | null（失败为 null，显示「星友{id}」） */
const userCache = reactive(new Map())

const deleteOpen = ref(false)
const deleteTarget = ref(null)
const deleting = ref(false)

/** 用户主页：点评论人昵称 / 头像跳转到 TA 的主页（资料 + 作品 + 动态时间轴） */
function openUserProfile(userId) {
  const id = Number(userId)
  if (!Number.isFinite(id) || id <= 0) return
  router.push({ name: 'user-home', params: { id } })
}

/** 举报（歌曲 / 评论）：SRS SOC-05 */
const reportOpen = ref(false)
const reportTarget = ref({ targetType: 'SONG', targetId: null, targetTitle: '' })

function askReportSong() {
  reportTarget.value = {
    targetType: 'SONG',
    targetId: song.value?.id ?? songId.value,
    targetTitle: song.value?.title || ''
  }
  reportOpen.value = true
}

function askReportComment(comment) {
  const text = String(comment.content || '')
  reportTarget.value = {
    targetType: 'COMMENT',
    targetId: comment.id,
    targetTitle: text.length > 20 ? text.slice(0, 20) + '…' : text
  }
  reportOpen.value = true
}

const deleteMessage = computed(() => {
  const target = deleteTarget.value
  if (!target) return ''
  if (!target.rootId && target.replies && target.replies.length) {
    return `确定删除这条评论吗？它下面的 ${target.replies.length} 条回复也会一起删除。`
  }
  return '确定删除这条评论吗？删除后不可恢复。'
})

const replyPlaceholder = computed(() =>
  replyTarget.value ? `回复 @${replyTarget.value.nickname}` : ''
)

const isPlayingSong = computed(() => player.current?.id === songId.value && player.playing)
/**
 * 是否还有更多根评论：
 * 后端 pages 按「全部评论（含回复）」计算，而 records 只分页根评论，
 * 因此再结合「上一批是否满页」判断，避免出现空的「加载更多」。
 */
const hasMore = computed(() => page.value < pages.value && lastBatchCount.value >= PAGE_SIZE)

/* ------------------------------------------------------------ 用户昵称/头像 */
function displayName(userId) {
  if (userId === null || userId === undefined) return '星友'
  const user = userCache.get(Number(userId))
  if (user?.nickname) return user.nickname
  if (user?.username) return user.username
  return `星友${userId}`
}

function avatarOf(userId) {
  if (userId === null || userId === undefined) return ''
  return userCache.get(Number(userId))?.avatarUrl || ''
}

function vipTypeOf(userId) {
  if (userId === null || userId === undefined) return ''
  return userCache.get(Number(userId))?.vipType || ''
}

/** 批量补全评论者/被回复者的昵称与头像（Map 缓存，失败降级为「星友{id}」） */
async function ensureUsers(records) {
  const ids = new Set()
  const collect = (comment) => {
    if (!comment) return
    if (comment.userId !== null && comment.userId !== undefined) ids.add(Number(comment.userId))
    if (comment.replyToUserId !== null && comment.replyToUserId !== undefined) {
      ids.add(Number(comment.replyToUserId))
    }
    if (Array.isArray(comment.replies)) comment.replies.forEach(collect)
  }
  records.forEach(collect)
  const missing = [...ids].filter((id) => !userCache.has(id))
  if (!missing.length) return
  const chunkSize = 5
  for (let i = 0; i < missing.length; i += chunkSize) {
    const chunk = missing.slice(i, i + chunkSize)
    await Promise.all(
      chunk.map(async (id) => {
        try {
          const user = await userApi.profile(id)
          userCache.set(id, user || null)
        } catch {
          userCache.set(id, null)
        }
      })
    )
  }
}

/* ------------------------------------------------------------ 时间展示 */
function toDate(value) {
  if (!value) return null
  const date = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(date.getTime()) ? null : date
}

function two(n) {
  return String(n).padStart(2, '0')
}

function relativeTime(value) {
  const date = toDate(value)
  if (!date) return value ? String(value).slice(0, 16) : ''
  const diff = Date.now() - date.getTime()
  if (diff < 0) return `${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())}`
  if (diff < 60 * 1000) return '刚刚'
  if (diff < 60 * 60 * 1000) return `${Math.floor(diff / 60000)} 分钟前`
  if (diff < 24 * 60 * 60 * 1000) return `${Math.floor(diff / 3600000)} 小时前`
  if (diff < 7 * 24 * 60 * 60 * 1000) return `${Math.floor(diff / 86400000)} 天前`
  return `${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())}`
}

function fullTime(value) {
  const date = toDate(value)
  if (!date) return value || ''
  return `${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())} ${two(date.getHours())}:${two(date.getMinutes())}`
}

/* ------------------------------------------------------------ 歌曲信息 */
async function loadSong() {
  const id = songId.value
  if (!Number.isFinite(id) || id <= 0) {
    songError.value = '歌曲参数无效'
    songLoading.value = false
    return
  }
  songLoading.value = true
  songError.value = ''
  try {
    song.value = await musicApi.song(id)
    if (!song.value) songError.value = '歌曲不存在或已下架'
    await refreshOwned()
  } catch (e) {
    song.value = null
    songError.value = e?.message || '歌曲加载失败'
  } finally {
    songLoading.value = false
  }
}

/** 收费单曲：查询当前用户是否已购买 / 是否用广告解锁，决定显示哪个入口 */
async function refreshOwned() {
  purchased.value = false
  adUnlocked.value = false
  const level = song.value?.songLevel ?? 0
  if (![1, 2, 3].includes(level) || !userStore.isLoggedIn) return
  try {
    if (level === 3) {
      const ids = await musicApi.purchasedIds([song.value.id])
      purchased.value = Array.isArray(ids) && ids.map(Number).includes(Number(song.value.id))
      if (purchased.value) return
    } else {
      // 会员歌曲：先刷新会员等级，等级足够则不需要广告
      await vip.fetchStatus().catch(() => null)
      if (level === 1 && vip.level >= 1) return
      if (level === 2 && vip.level >= 2) return
    }
    const info = await musicApi.adUnlockInfo(song.value.id).catch(() => null)
    adUnlocked.value = !!info?.unlocked
  } catch {
    purchased.value = false
    adUnlocked.value = false
  }
}

const buying = ref(false)

/** 购买收费单曲（星币扣费由后端曲库服务调用钱包完成） */
async function buySong() {
  if (!song.value || buying.value) return
  if (!userStore.isLoggedIn) {
    toast.info('请先登录后再购买')
    return
  }
  buying.value = true
  try {
    const data = await musicApi.purchase(song.value.id)
    purchased.value = true
    toast.success(`购买成功，已解锁《${song.value.title}》${data?.balance != null ? '，余额 ' + data.balance + ' 星币' : ''}`)
  } catch (e) {
    toast.error(e?.message || '购买失败，请稍后再试')
  } finally {
    buying.value = false
  }
}

function togglePlay() {
  if (!song.value) return
  if (player.current?.id === song.value.id) {
    player.toggle()
    return
  }
  player.playSong(song.value)
}

/* ------------------------------------------------------------ 评论列表 */
/** 请求序号：快速切换排序/加载更多时丢弃过期响应 */
let listSeq = 0

async function loadComments(reset = true) {
  const id = songId.value
  if (!Number.isFinite(id) || id <= 0) return
  const seq = ++listSeq
  if (reset) {
    page.value = 1
    loading.value = true
  } else {
    loadingMore.value = true
  }
  listError.value = ''
  try {
    const data = await commentApi.list({
      songId: id,
      page: page.value,
      size: PAGE_SIZE,
      sort: sort.value
    })
    if (seq !== listSeq) return
    const records = Array.isArray(data?.records) ? data.records : []
    lastBatchCount.value = records.length
    comments.value = reset ? records : [...comments.value, ...records]
    total.value = Number(data?.total) || 0
    pages.value = Number(data?.pages) || 0
    await ensureUsers(comments.value)
  } catch (e) {
    if (seq !== listSeq) return
    listError.value = e?.message || '评论加载失败'
    if (reset) {
      comments.value = []
      total.value = 0
      pages.value = 0
      lastBatchCount.value = 0
    }
  } finally {
    if (seq === listSeq) {
      loading.value = false
      loadingMore.value = false
    }
  }
}

async function loadMore() {
  if (loading.value || loadingMore.value || !hasMore.value) return
  page.value += 1
  await loadComments(false)
}

function changeSort(value) {
  if (sort.value === value) return
  sort.value = value
  loadComments(true)
}

/* ------------------------------------------------------------ 发布乐评 */
async function publish() {
  if (submitting.value) return
  const content = draft.value.trim()
  if (!content) {
    toast.info('先写点什么再发布吧')
    return
  }
  if (content.length > MAX_LEN) {
    toast.info(`乐评最多 ${MAX_LEN} 字`)
    return
  }
  if (!song.value) return
  submitting.value = true
  try {
    await commentApi.create({ songId: song.value.id, content, rootId: null, replyToUserId: null })
    draft.value = ''
    toast.success('乐评已发布')
    await loadComments(true)
    await nextTick()
    listTopRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  } catch (e) {
    toast.error(e?.message || '乐评发布失败')
  } finally {
    submitting.value = false
  }
}

/* ------------------------------------------------------------ 回复 */
function isReplyingTo(comment) {
  return Boolean(replyTarget.value && replyTarget.value.commentId === comment.id)
}

function setReplyInput(el) {
  if (el) replyInputRef.value = el
}

function openReply(comment) {
  if (!comment) return
  replyTarget.value = {
    commentId: comment.id,
    rootId: comment.rootId || comment.id,
    replyToUserId: comment.userId,
    nickname: displayName(comment.userId)
  }
  replyDraft.value = ''
  nextTick(() => {
    replyInputRef.value?.focus?.()
  })
}

function cancelReply() {
  replyTarget.value = null
  replyDraft.value = ''
}

async function submitReply() {
  if (!replyTarget.value || replySubmitting.value) return
  const content = replyDraft.value.trim()
  if (!content) {
    toast.info('回复内容不能为空')
    return
  }
  if (content.length > MAX_LEN) {
    toast.info(`回复最多 ${MAX_LEN} 字`)
    return
  }
  if (!song.value) return
  replySubmitting.value = true
  try {
    const target = replyTarget.value
    const created = await commentApi.create({
      songId: song.value.id,
      content,
      rootId: target.rootId,
      replyToUserId: target.replyToUserId
    })
    const root = comments.value.find((item) => item.id === target.rootId)
    if (root && created) {
      const reply = {
        likeCount: 0,
        liked: false,
        mine: true,
        replies: [],
        ...created,
        rootId: root.id,
        replyToUserId: target.replyToUserId
      }
      root.replies = [...(root.replies || []), reply]
      total.value += 1
      ensureUsers([reply])
    } else {
      // 列表里找不到根评论时兜底刷新
      await loadComments(true)
    }
    toast.success('回复已发布')
    cancelReply()
  } catch (e) {
    toast.error(e?.message || '回复失败')
  } finally {
    replySubmitting.value = false
  }
}

/* ------------------------------------------------------------ 点赞 / 删除 */
async function toggleLike(comment) {
  if (!comment || likingIds.value.includes(comment.id)) return
  likingIds.value = [...likingIds.value, comment.id]
  try {
    const result = await commentApi.like(comment.id)
    if (result && typeof result === 'object') {
      if (typeof result.liked === 'boolean') comment.liked = result.liked
      if (typeof result.likeCount === 'number') comment.likeCount = result.likeCount
    } else {
      comment.liked = !comment.liked
      comment.likeCount = Math.max(0, (Number(comment.likeCount) || 0) + (comment.liked ? 1 : -1))
    }
  } catch (e) {
    toast.error(e?.message || '点赞失败')
  } finally {
    likingIds.value = likingIds.value.filter((id) => id !== comment.id)
  }
}

function askDelete(comment) {
  if (!comment?.mine) return
  deleteTarget.value = comment
  deleteOpen.value = true
}

async function confirmDelete() {
  if (!deleteTarget.value || deleting.value) return
  deleting.value = true
  try {
    const target = deleteTarget.value
    await commentApi.remove(target.id)
    if (target.rootId) {
      const root = comments.value.find((item) => item.id === target.rootId)
      if (root) root.replies = (root.replies || []).filter((item) => item.id !== target.id)
      total.value = Math.max(0, total.value - 1)
    } else {
      const removed = 1 + (target.replies?.length || 0)
      comments.value = comments.value.filter((item) => item.id !== target.id)
      total.value = Math.max(0, total.value - removed)
    }
    toast.success('评论已删除')
    deleteOpen.value = false
    deleteTarget.value = null
    if (isReplyingTo(target)) cancelReply()
  } catch (e) {
    toast.error(e?.message || '删除失败')
  } finally {
    deleting.value = false
  }
}

/* ------------------------------------------------------------ 生命周期 */
async function loadAll() {
  await Promise.all([loadSong(), loadComments(true)])
}

watch(
  () => route.params.id,
  () => {
    song.value = null
    comments.value = []
    total.value = 0
    pages.value = 0
    lastBatchCount.value = 0
    draft.value = ''
    cancelReply()
    deleteOpen.value = false
    deleteTarget.value = null
    loadAll()
  }
)

onMounted(() => {
  if (userStore.isLoggedIn) vip.fetchStatus().catch(() => null)
  loadAll()
})
</script>

<template>
  <div class="song-forum page">
    <div class="container">
      <nav class="forum-nav">
        <router-link to="/forum" class="forum-back">
          <AppIcon name="chevron-left" :size="16" /> 返回论坛
        </router-link>
        <span class="nav-sep">/</span>
        <span class="nav-current">歌曲乐评</span>
      </nav>

      <!-- 歌曲信息卡 -->
      <section v-if="songLoading" class="song-card glass">
        <div class="skeleton song-cover-skeleton" />
        <div class="song-card-main">
          <div class="skeleton line-skeleton" style="width: 34%" />
          <div class="skeleton line-skeleton big" style="width: 58%" />
          <div class="skeleton line-skeleton" style="width: 44%" />
        </div>
      </section>

      <section v-else-if="song" class="song-card glass fade-up">
        <div class="song-cover">
          <img :src="song.coverUrl" :alt="song.title" />
          <button
            class="song-play"
            :title="isPlayingSong ? '暂停' : '播放'"
            @click="togglePlay"
          >
            <AppIcon :name="isPlayingSong ? 'pause' : 'play'" :size="20" filled />
          </button>
        </div>
        <div class="song-card-main">
          <p class="song-eyebrow">SONG FORUM · 单曲乐评</p>
          <h1>{{ song.title }}</h1>
          <p class="song-sub">
            <span>{{ song.artistName }}</span>
            <span class="dot">·</span>
            <span>{{ song.albumName }}</span>
            <span class="dot">·</span>
            <span>{{ formatTime(song.duration) }}</span>
          </p>
          <div class="song-meta">
            <span v-if="song.genre" class="chip tiny song-genre">{{ song.genre }}</span>
            <span class="faint">{{ formatCount(song.playCount) }} 次播放</span>
            <span class="faint">{{ total }} 条乐评</span>
            <button
              v-if="(song.songLevel ?? 0) === 3 && !purchased"
              class="buy-btn"
              :disabled="buying"
              @click="buySong"
            >
              <AppIcon name="gem" :size="13" />
              {{ buying ? '购买中…' : `${song.priceCoin || 0} 星币购买` }}
            </button>
            <button
              v-if="adAvailable"
              class="ad-btn"
              @click="adOpen = true"
            >
              <AppIcon name="play" :size="13" />
              看广告免费听
            </button>
            <span v-else-if="(song.songLevel ?? 0) === 3 && purchased" class="owned-tag">
              <AppIcon name="check" :size="13" />
              已购买
            </span>
            <span v-else-if="adUnlocked" class="owned-tag">
              <AppIcon name="check" :size="13" />
              广告已解锁
            </span>
            <span v-else-if="(song.songLevel ?? 0) > 0" class="level-tag">
              {{ song.songLevel === 2 ? '超级会员' : '会员' }}专属
            </span>
            <button class="report-link" @click="askReportSong">
              <AppIcon name="shield" :size="13" />
              举报歌曲
            </button>
          </div>
        </div>
      </section>

      <section v-else class="song-missing glass">
        <AppIcon name="music" :size="26" />
        <p>{{ songError || '歌曲不存在或已下架' }}</p>
        <div class="song-missing-actions">
          <router-link to="/forum" class="btn btn-ghost btn-sm">返回论坛</router-link>
          <button class="btn btn-primary btn-sm" @click="loadAll">重新加载</button>
        </div>
      </section>

      <template v-if="song">
        <!-- 乐评编辑器 -->
        <section class="editor-card glass">
          <header class="editor-head">
            <h2><AppIcon name="edit" :size="16" /> 写乐评</h2>
            <span class="editor-hint faint">友善发言，让每首歌都被温柔以待</span>
          </header>
          <textarea
            v-model="draft"
            class="editor-input"
            :maxlength="MAX_LEN"
            rows="4"
            placeholder="这首歌让你想起了什么？写下你的乐评…"
          />
          <footer class="editor-foot">
            <span class="editor-count" :class="{ warn: draftLength > MAX_LEN - 50 }">
              {{ draftLength }} / {{ MAX_LEN }}
            </span>
            <button class="btn btn-primary btn-sm editor-submit" :disabled="!canSubmit" @click="publish">
              <AppIcon name="send" :size="15" />
              {{ submitting ? '发布中…' : '发布乐评' }}
            </button>
          </footer>
        </section>

        <!-- 评论列表 -->
        <section class="comment-section">
          <div ref="listTopRef" class="comment-head">
            <div class="sort-tabs">
              <button
                class="sort-tab"
                :class="{ active: sort === 'latest' }"
                @click="changeSort('latest')"
              >
                最新
              </button>
              <button
                class="sort-tab"
                :class="{ active: sort === 'hot' }"
                @click="changeSort('hot')"
              >
                最热
              </button>
            </div>
            <span class="comment-total faint">共 {{ total }} 条讨论</span>
          </div>

          <div v-if="loading" class="comment-skeletons">
            <div v-for="i in 4" :key="i" class="skeleton comment-skeleton" />
          </div>

          <p v-else-if="listError" class="list-error">
            {{ listError }}
            <button class="retry" @click="loadComments(true)">重试</button>
          </p>

          <template v-else-if="comments.length">
            <article v-for="comment in comments" :key="comment.id" class="comment-item">
              <button
                class="comment-avatar"
                type="button"
                title="查看 TA 的主页"
                @click="openUserProfile(comment.userId)"
              >
                <UserAvatar
                  :src="avatarOf(comment.userId)"
                  :name="displayName(comment.userId)"
                  :size="40"
                  ring
                  :vip-type="vipTypeOf(comment.userId)"
                />
              </button>
              <div class="comment-body">
                <header class="comment-meta">
                  <button
                    class="comment-name"
                    type="button"
                    title="查看 TA 的主页"
                    @click="openUserProfile(comment.userId)"
                  >
                    {{ displayName(comment.userId) }}
                  </button>
                  <span v-if="comment.mine" class="mine-tag">我</span>
                  <span class="comment-time" :title="fullTime(comment.createTime)">
                    {{ relativeTime(comment.createTime) }}
                  </span>
                </header>
                <p class="comment-content">{{ comment.content }}</p>

                <div class="comment-actions">
                  <button
                    class="comment-act"
                    :class="{ liked: comment.liked }"
                    :title="comment.liked ? '取消点赞' : '点赞'"
                    @click="toggleLike(comment)"
                  >
                    <AppIcon :name="comment.liked ? 'heart-filled' : 'heart'" :size="15" />
                    <span>{{ formatCount(comment.likeCount) }}</span>
                  </button>
                  <button class="comment-act" @click="openReply(comment)">
                    <AppIcon name="message" :size="15" />
                    <span>回复</span>
                  </button>
                  <button v-if="comment.mine" class="comment-act danger" @click="askDelete(comment)">
                    <AppIcon name="trash" :size="15" />
                    <span>删除</span>
                  </button>
                  <button v-else class="comment-act" title="举报该评论" @click="askReportComment(comment)">
                    <AppIcon name="shield" :size="15" />
                    <span>举报</span>
                  </button>
                </div>

                <!-- 行内回复输入框（根评论） -->
                <div v-if="isReplyingTo(comment)" class="reply-editor">
                  <textarea
                    :ref="setReplyInput"
                    v-model="replyDraft"
                    class="reply-input"
                    :maxlength="MAX_LEN"
                    rows="2"
                    :placeholder="replyPlaceholder"
                  />
                  <div class="reply-editor-foot">
                    <span class="faint">{{ replyDraft.length }} / {{ MAX_LEN }}</span>
                    <div class="reply-editor-actions">
                      <button class="btn btn-ghost btn-sm" @click="cancelReply">取消</button>
                      <button
                        class="btn btn-primary btn-sm"
                        :disabled="replySubmitting || !replyDraft.trim()"
                        @click="submitReply"
                      >
                        {{ replySubmitting ? '发送中…' : '回复' }}
                      </button>
                    </div>
                  </div>
                </div>

                <!-- 楼中楼 -->
                <div v-if="comment.replies && comment.replies.length" class="replies">
                  <div v-for="reply in comment.replies" :key="reply.id" class="reply-item">
                    <button
                      class="comment-avatar"
                      type="button"
                      title="查看 TA 的主页"
                      @click="openUserProfile(reply.userId)"
                    >
                      <UserAvatar
                        :src="avatarOf(reply.userId)"
                        :name="displayName(reply.userId)"
                        :size="28"
                        :vip-type="vipTypeOf(reply.userId)"
                      />
                    </button>
                    <div class="reply-body">
                      <header class="comment-meta">
                        <button
                          class="comment-name"
                          type="button"
                          title="查看 TA 的主页"
                          @click="openUserProfile(reply.userId)"
                        >
                          {{ displayName(reply.userId) }}
                        </button>
                        <button
                          v-if="reply.replyToUserId"
                          class="reply-target"
                          type="button"
                          title="查看 TA 的主页"
                          @click="openUserProfile(reply.replyToUserId)"
                        >
                          回复 @{{ displayName(reply.replyToUserId) }}
                        </button>
                        <span v-if="reply.mine" class="mine-tag">我</span>
                        <span class="comment-time" :title="fullTime(reply.createTime)">
                          {{ relativeTime(reply.createTime) }}
                        </span>
                      </header>
                      <p class="comment-content">{{ reply.content }}</p>
                      <div class="comment-actions">
                        <button
                          class="comment-act"
                          :class="{ liked: reply.liked }"
                          :title="reply.liked ? '取消点赞' : '点赞'"
                          @click="toggleLike(reply)"
                        >
                          <AppIcon :name="reply.liked ? 'heart-filled' : 'heart'" :size="14" />
                          <span>{{ formatCount(reply.likeCount) }}</span>
                        </button>
                        <button class="comment-act" @click="openReply(reply)">
                          <AppIcon name="message" :size="14" />
                          <span>回复</span>
                        </button>
                        <button v-if="reply.mine" class="comment-act danger" @click="askDelete(reply)">
                          <AppIcon name="trash" :size="14" />
                          <span>删除</span>
                        </button>
                      </div>

                      <div v-if="isReplyingTo(reply)" class="reply-editor">
                        <textarea
                          :ref="setReplyInput"
                          v-model="replyDraft"
                          class="reply-input"
                          :maxlength="MAX_LEN"
                          rows="2"
                          :placeholder="replyPlaceholder"
                        />
                        <div class="reply-editor-foot">
                          <span class="faint">{{ replyDraft.length }} / {{ MAX_LEN }}</span>
                          <div class="reply-editor-actions">
                            <button class="btn btn-ghost btn-sm" @click="cancelReply">取消</button>
                            <button
                              class="btn btn-primary btn-sm"
                              :disabled="replySubmitting || !replyDraft.trim()"
                              @click="submitReply"
                            >
                              {{ replySubmitting ? '发送中…' : '回复' }}
                            </button>
                          </div>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </article>

            <div v-if="hasMore" class="load-more">
              <button class="btn btn-ghost btn-sm" :disabled="loadingMore" @click="loadMore">
                {{ loadingMore ? '加载中…' : '加载更多评论' }}
              </button>
            </div>
            <p v-else class="list-end faint">已经到底啦，去写下你的乐评吧</p>
          </template>

          <EmptyState
            v-else
            icon="message"
            title="还没有乐评"
            description="成为第一个留下声音的人吧，让这首歌不再孤单。"
          />
        </section>
      </template>
    </div>

    <ConfirmDialog
      v-model="deleteOpen"
      title="删除评论"
      :message="deleteMessage"
      confirm-text="删除"
      danger
      :loading="deleting"
      @confirm="confirmDelete"
    />

    <ReportDialog
      v-model="reportOpen"
      :target-type="reportTarget.targetType"
      :target-id="reportTarget.targetId"
      :target-title="reportTarget.targetTitle"
    />

    <AdUnlockDialog
      v-model="adOpen"
      :song-id="song?.id"
      :song-title="song?.title || ''"
      @unlocked="adUnlocked = true"
    />
  </div>
</template>

<style scoped>
.forum-nav {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0 18px;
  font-size: 12.5px;
  color: var(--text-faint);
}

.forum-back {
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

.forum-back:hover {
  color: var(--cyan);
  border-color: rgba(125, 211, 252, 0.35);
  background: rgba(125, 211, 252, 0.08);
}

.nav-sep {
  color: var(--text-faint);
}

.nav-current {
  color: var(--text-dim);
}

/* ------------------------------------------------------------ 歌曲信息卡 */
.song-card {
  display: flex;
  align-items: center;
  gap: 24px;
  padding: 24px;
  border-radius: 22px;
  background:
    radial-gradient(120% 160% at 100% 0%, rgba(167, 139, 250, 0.16), transparent 55%),
    radial-gradient(120% 160% at 0% 100%, rgba(125, 211, 252, 0.1), transparent 60%),
    rgba(255, 255, 255, 0.035);
}

.song-cover {
  position: relative;
  width: 132px;
  height: 132px;
  border-radius: 16px;
  overflow: hidden;
  flex-shrink: 0;
  box-shadow: 0 24px 50px -28px rgba(0, 0, 0, 0.95);
}

.song-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.song-play {
  position: absolute;
  right: 10px;
  bottom: 10px;
  width: 42px;
  height: 42px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #06070d;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
  box-shadow: 0 12px 30px -12px rgba(167, 139, 250, 1);
  transition: transform 0.2s var(--ease);
}

.song-play:hover {
  transform: scale(1.06);
}

.song-card-main {
  min-width: 0;
}

.song-eyebrow {
  font-size: 10px;
  letter-spacing: 0.28em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.song-card-main h1 {
  margin-top: 8px;
  font-size: clamp(22px, 2.6vw, 30px);
  font-weight: 800;
  letter-spacing: -0.01em;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.song-sub {
  margin-top: 10px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
  color: var(--text-dim);
}

.dot {
  color: var(--text-faint);
}

.song-meta {
  margin-top: 14px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 11.5px;
}

/* 举报入口：低调文字按钮，避免喧宾夺主 */
.report-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--text-faint);
  transition: color 0.2s;
}

.report-link:hover {
  color: #f9a8b4;
}

/* 看广告免费听入口（SRS VIP-05） */
.ad-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 12px;
  border-radius: 99px;
  font-size: 11.5px;
  color: var(--text-dim);
  border: 1px solid var(--line-strong);
  background: rgba(255, 255, 255, 0.05);
  transition: all 0.2s;
}

.ad-btn:hover {
  color: var(--text);
  border-color: rgba(167, 139, 250, 0.5);
  background: rgba(167, 139, 250, 0.12);
}
/* 收费单曲购买 / 已购买 / 会员专属标签（SRS VIP-03） */
.buy-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 12px;
  border-radius: 99px;
  font-size: 11.5px;
  font-weight: 600;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a 0%, #f5d76e 46%, #fbbf24 100%);
  border: 1px solid rgba(255, 255, 255, 0.35);
  transition: transform 0.2s, box-shadow 0.2s;
}

.buy-btn:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 6px 18px -8px rgba(245, 215, 110, 0.9);
}

.buy-btn:disabled {
  opacity: 0.7;
}

.owned-tag,
.level-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 10px;
  border-radius: 99px;
  font-size: 11.5px;
}

.owned-tag {
  color: #a7f3d0;
  background: rgba(16, 185, 129, 0.14);
  border: 1px solid rgba(16, 185, 129, 0.3);
}

.level-tag {
  color: #e8d79a;
  background: rgba(245, 215, 110, 0.12);
  border: 1px solid rgba(245, 215, 110, 0.3);
}

.song-genre {
  pointer-events: none;
}

.song-cover-skeleton {
  width: 132px;
  height: 132px;
  border-radius: 16px;
  flex-shrink: 0;
}

.line-skeleton {
  height: 12px;
  border-radius: 99px;
  margin-bottom: 12px;
}

.line-skeleton.big {
  height: 26px;
}

.song-missing {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14px;
  padding: 48px 24px;
  color: var(--text-faint);
  font-size: 13px;
}

.song-missing-actions {
  display: flex;
  gap: 10px;
}

/* ------------------------------------------------------------ 编辑器 */
.editor-card {
  margin-top: 18px;
  padding: 22px 24px;
  border-radius: 20px;
}

.editor-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 14px;
}

.editor-head h2 {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 700;
}

.editor-hint {
  font-size: 11.5px;
}

.editor-input {
  width: 100%;
  min-height: 104px;
  padding: 14px 16px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line);
  color: var(--text);
  font-size: 14px;
  line-height: 1.75;
  resize: vertical;
  outline: none;
  transition: border-color 0.2s, background 0.2s, box-shadow 0.2s;
}

.editor-input::placeholder {
  color: var(--text-faint);
}

.editor-input:focus {
  border-color: rgba(167, 139, 250, 0.6);
  background: rgba(255, 255, 255, 0.06);
  box-shadow: 0 0 0 4px rgba(167, 139, 250, 0.12);
}

.editor-foot {
  margin-top: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.editor-count {
  font-size: 11.5px;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
}

.editor-count.warn {
  color: #fca5a5;
}

.editor-submit {
  height: 38px;
  padding: 0 20px;
}

/* ------------------------------------------------------------ 评论列表 */
.comment-section {
  margin-top: 26px;
}

.comment-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 0 2px 14px;
  border-bottom: 1px solid var(--line);
  scroll-margin-top: calc(var(--header-height) + 20px);
}

.sort-tabs {
  display: inline-flex;
  gap: 4px;
  padding: 4px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
}

.sort-tab {
  height: 30px;
  padding: 0 18px;
  border-radius: 99px;
  font-size: 12.5px;
  color: var(--text-dim);
  transition: color 0.2s, background 0.2s;
}

.sort-tab:hover {
  color: var(--text);
}

.sort-tab.active {
  color: #080a14;
  font-weight: 700;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
}

.comment-total {
  font-size: 11.5px;
}

.comment-skeletons {
  padding-top: 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.comment-skeleton {
  height: 96px;
  border-radius: 16px;
}

.list-error {
  margin-top: 18px;
  font-size: 12.5px;
  color: #fca5a5;
  padding: 14px 18px;
  border-radius: 14px;
  border: 1px dashed rgba(248, 113, 113, 0.35);
  background: rgba(248, 113, 113, 0.06);
}

.retry {
  margin-left: 8px;
  font-size: 12px;
  color: var(--cyan);
  text-decoration: underline;
}

.comment-item {
  display: flex;
  gap: 14px;
  padding: 20px 2px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.055);
}

.comment-body {
  flex: 1;
  min-width: 0;
}

.comment-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.comment-name {
  font-size: 13px;
  font-weight: 600;
  color: #dfe5fb;
  max-width: 100%;
  overflow-wrap: anywhere;
  transition: color 0.2s;
}

/* 昵称 / 头像可点击：查看 TA 的主页 */
button.comment-name,
button.reply-target,
.comment-avatar {
  padding: 0;
  border: 0;
  background: none;
  cursor: pointer;
  text-align: left;
  border-radius: 6px;
}

button.comment-name:hover,
button.reply-target:hover {
  color: var(--cyan);
  text-decoration: underline;
}

button.comment-name:focus-visible,
button.reply-target:focus-visible,
.comment-avatar:focus-visible {
  outline: 2px solid rgba(125, 211, 252, 0.6);
  outline-offset: 2px;
}

.comment-avatar {
  display: inline-flex;
  flex-shrink: 0;
  align-self: flex-start;
  border-radius: 50%;
}

.mine-tag {
  display: inline-flex;
  align-items: center;
  height: 17px;
  padding: 0 6px;
  border-radius: 5px;
  font-size: 9.5px;
  color: var(--cyan);
  border: 1px solid rgba(125, 211, 252, 0.3);
  background: rgba(125, 211, 252, 0.1);
}

.reply-target {
  font-size: 11.5px;
  color: var(--violet);
}

.comment-time {
  margin-left: auto;
  font-size: 11px;
  color: var(--text-faint);
  white-space: nowrap;
}

.comment-content {
  margin-top: 8px;
  font-size: 14px;
  line-height: 1.8;
  color: rgba(238, 241, 255, 0.9);
  white-space: pre-wrap;
  word-break: break-word;
}

.comment-actions {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 6px;
}

.comment-act {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 10px;
  border-radius: 99px;
  font-size: 11.5px;
  color: var(--text-faint);
  transition: color 0.2s, background 0.2s;
}

.comment-act:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.06);
}

.comment-act.liked {
  color: #fb7185;
}

.comment-act.danger:hover {
  color: #fca5a5;
  background: rgba(248, 113, 113, 0.1);
}

/* 楼中楼 */
.replies {
  margin-top: 12px;
  padding-left: 14px;
  border-left: 2px solid rgba(167, 139, 250, 0.22);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.reply-item {
  display: flex;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.025);
}

.reply-body {
  flex: 1;
  min-width: 0;
}

.reply-body .comment-content {
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.7;
}

.reply-body .comment-actions {
  margin-top: 6px;
}

/* 行内回复框 */
.reply-editor {
  margin-top: 12px;
  padding: 12px;
  border-radius: 12px;
  border: 1px solid rgba(167, 139, 250, 0.3);
  background: rgba(167, 139, 250, 0.06);
}

.reply-input {
  width: 100%;
  min-height: 64px;
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.045);
  border: 1px solid var(--line);
  color: var(--text);
  font-size: 13px;
  line-height: 1.7;
  resize: vertical;
  outline: none;
}

.reply-input::placeholder {
  color: var(--text-faint);
}

.reply-input:focus {
  border-color: rgba(167, 139, 250, 0.55);
}

.reply-editor-foot {
  margin-top: 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: 11px;
}

.reply-editor-actions {
  display: flex;
  gap: 8px;
}

.load-more {
  display: flex;
  justify-content: center;
  margin-top: 22px;
}

.list-end {
  text-align: center;
  font-size: 11.5px;
  padding: 22px 0 8px;
}

/* ------------------------------------------------------------ 移动端 */
@media (max-width: 640px) {
  .forum-nav {
    padding: 0 0 14px;
  }

  .forum-back {
    height: 36px;
  }

  .song-card {
    gap: 14px;
    padding: 14px;
    border-radius: 18px;
  }

  .song-cover,
  .song-cover-skeleton {
    width: 84px;
    height: 84px;
    border-radius: 12px;
  }

  .song-play {
    width: 36px;
    height: 36px;
    right: 6px;
    bottom: 6px;
  }

  .song-eyebrow {
    display: none;
  }

  .song-card-main h1 {
    margin-top: 0;
    font-size: 19px;
  }

  .song-sub {
    margin-top: 6px;
    gap: 6px;
    font-size: 11.5px;
  }

  .song-meta {
    margin-top: 8px;
    gap: 8px;
    font-size: 11px;
  }

  .editor-card {
    margin-top: 14px;
    padding: 16px;
    border-radius: 18px;
  }

  .editor-head {
    margin-bottom: 10px;
  }

  .editor-hint {
    display: none;
  }

  .editor-input {
    min-height: 92px;
    padding: 12px 14px;
    font-size: 13.5px;
  }

  .editor-foot {
    margin-top: 10px;
  }

  .editor-submit {
    height: 40px;
    padding: 0 18px;
  }

  .comment-section {
    margin-top: 18px;
  }

  .comment-head {
    padding-bottom: 12px;
  }

  .sort-tab {
    height: 36px;
    padding: 0 16px;
    font-size: 12.5px;
  }

  .comment-total {
    font-size: 11px;
  }

  .comment-item {
    gap: 10px;
    padding: 16px 0;
  }

  .comment-content {
    margin-top: 6px;
    font-size: 13.5px;
    line-height: 1.75;
  }

  .comment-act {
    height: 36px;
    padding: 0 12px;
  }

  .comment-time {
    width: 100%;
    margin-left: 0;
    order: 5;
  }

  .replies {
    margin-top: 10px;
    padding-left: 10px;
  }

  .reply-item {
    padding: 10px;
  }

  .reply-editor {
    padding: 10px;
  }

  .reply-editor-actions .btn {
    height: 38px;
  }

  .load-more .btn {
    height: 40px;
    padding: 0 20px;
  }

  .list-end {
    padding: 18px 0 4px;
  }
}
</style>
