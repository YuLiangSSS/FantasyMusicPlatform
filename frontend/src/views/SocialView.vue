<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { socialApi } from '@/api/social'
import { musicApi } from '@/api/music'
import { userApi } from '@/api/user'
import { mergeFollowed } from '@/utils/followMerge'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import ReportDialog from '@/components/ReportDialog.vue'
import http from '@/api/http'

const route = useRoute()
const router = useRouter()
const toast = useToastStore()

const loading = ref(true)
const tab = ref('friends')
const summary = ref({ following: 0, followers: 0, friends: 0, unread: 0 })
const lists = ref({ friends: [], following: [], followers: [], sessions: [] })
const followingSet = ref(new Set())
/** 关注的歌手：走曲库的 cre_singer_follow，和用户关注不是一套表 */
const artists = ref([])
const busyArtistId = ref(null)

/* ---- 聊天 ---- */
const chatPeer = ref(null)
const chatMessages = ref([])
const chatText = ref('')
const chatBusy = ref(false)
const chatError = ref('')
/** 举报目标（私信消息，SRS SOC-05） */
const reportTarget = ref({ type: '', id: null })

/* ---- 搜人 ---- */
const keyword = ref('')
const searching = ref(false)
const searched = ref(false)
const searchError = ref('')
const searchResults = ref([])

const currentList = computed(() => lists.value[tab.value] || [])
const tabs = [
  { key: 'friends', label: '好友' },
  { key: 'following', label: '关注' },
  { key: 'followers', label: '粉丝' },
  { key: 'sessions', label: '私信' }
]

/**
 * 关注的歌手 + 关注的人：同一个人只保留一条。
 *
 * <p>音乐人账号在两张表里都有记录（他是歌手，也是用户），不合并就会出现两行同名。
 * 合并后由「用户」那一行代表这个人，并打上「歌手」标记，点标记进歌手主页。</p>
 */
const merged = computed(() => mergeFollowed(artists.value, lists.value.following))

/**
 * 顶部四个数字，点一下切到对应 tab。
 *
 * <p>「关注」= 关注的人 + 关注的歌手（后端已按人去重：音乐人账号在两张表里各有记录，
 * 只算一次）。好友仍是互相关注（双向）。</p>
 */
const stats = computed(() => [
  { key: 'friends', label: '好友', value: Number(summary.value.friends || 0), tab: 'friends' },
  {
    key: 'following',
    label: '关注',
    // followingTotal 由后端算好（含歌手、已去重）；老接口没这个字段时退回「人 + 歌手」
    value: Number(summary.value.followingTotal ?? Number(summary.value.following || 0) + merged.value.count),
    tab: 'following'
  },
  { key: 'followers', label: '粉丝', value: Number(summary.value.followers || 0), tab: 'followers' },
  { key: 'unread', label: '未读私信', value: Number(summary.value.unread || 0), tab: 'sessions' }
])

/** 关注 tab 下列表和歌手都没有内容才算空 */
const listEmpty = computed(
  () => !currentList.value.length && !(tab.value === 'following' && merged.value.singers.length)
)

const emptyText = computed(() => {
  if (tab.value === 'friends') return '还没有好友，互相关注后就会出现在这里'
  if (tab.value === 'following') return '还没有关注任何人或歌手'
  if (tab.value === 'sessions') return '还没有私信，点好友右侧的「私信」开始聊天'
  return '还没有粉丝'
})

/** 搜不到人时的提示：纯数字但位数不对，直接点明位数问题 */
const searchEmptyText = computed(() => {
  const kw = (keyword.value || '').trim()
  if (/^\d+$/.test(kw) && kw.length !== 8) {
    return `用户 ID 是 8 位数字，你输入了 ${kw.length} 位，检查一下`
  }
  return '没有找到用户，检查一下 ID 是否 8 位数字，或换个用户名试试'
})

/** 点顶部数字：直接切到对应列表 */
function switchTab(key) {
  if (tabs.some((item) => item.key === key)) {
    tab.value = key
  }
}

async function loadAll() {
  loading.value = true
  try {
    const [sum, friends, following, followers, sessions, followedArtists] = await Promise.all([
      socialApi.summary(),
      socialApi.friends(),
      socialApi.following(),
      socialApi.followers(),
      socialApi.sessions(),
      // 歌手关注在曲库服务，单独兜底：挂了不影响用户关注 / 好友 / 私信
      musicApi.followingArtists().catch(() => [])
    ])
    summary.value = sum || summary.value
    lists.value = {
      friends: Array.isArray(friends) ? friends : [],
      following: Array.isArray(following) ? following : [],
      followers: Array.isArray(followers) ? followers : [],
      sessions: Array.isArray(sessions) ? sessions : []
    }
    artists.value = Array.isArray(followedArtists) ? followedArtists : []
    followingSet.value = new Set(lists.value.following.map((item) => item.userId))
  } catch (e) {
    toast.error(e.message || '好友数据加载失败')
  } finally {
    loading.value = false
  }
}

/** 置顶 / 免打扰（SVC-08 会话表） */
async function togglePin(item) {
  try {
    await socialApi.pinSession(item.userId, !item.pinned)
    toast.success(item.pinned ? '已取消置顶' : '已置顶会话')
    await loadAll()
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

async function toggleMute(item) {
  try {
    await socialApi.muteSession(item.userId, !item.muted)
    toast.success(item.muted ? '已取消免打扰' : '已设为免打扰')
    await loadAll()
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

async function toggleFollow(item) {
  const id = item.userId
  const wasFollowing = followingSet.value.has(id) || item.following === true
  try {
    if (wasFollowing) {
      await socialApi.unfollow(id)
      toast.success('已取消关注')
    } else {
      const rel = await socialApi.follow(id)
      toast.success(rel?.friend ? '已互相关注，成为好友' : '已关注，等对方回关就是好友')
    }
    await loadAll()
    // 在搜索结果里操作时同步刷新结果里的关注状态
    if (searched.value) {
      await runSearch(keyword.value, true)
    }
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

/** 在「关注」列表里直接取消关注歌手 */
async function unfollowArtist(item) {
  if (busyArtistId.value) return
  busyArtistId.value = item.id
  try {
    await musicApi.unfollowArtist(item.id)
    artists.value = artists.value.filter((a) => a.id !== item.id)
    toast.success(`已取消关注 ${item.name}`)
  } catch (e) {
    toast.error(e.message || '取消关注失败，请重试')
  } finally {
    busyArtistId.value = null
  }
}

/** 点歌手进歌手主页 */
function openArtist(item) {
  router.push(`/artist/${item.id}`)
}

/** 搜人：按用户 ID（8 位数字）或用户名 / 昵称搜索 */
async function runSearch(rawKeyword, silent = false) {
  const kw = (rawKeyword || '').trim()
  if (!kw) {
    clearSearch()
    return
  }
  if (!silent) searching.value = true
  searchError.value = ''
  try {
    const data = await socialApi.search(kw)
    searchResults.value = Array.isArray(data) ? data : []
    searched.value = true
  } catch (e) {
    searchResults.value = []
    searched.value = true
    searchError.value = e.message || '搜索失败'
  } finally {
    if (!silent) searching.value = false
  }
}

function clearSearch() {
  keyword.value = ''
  searched.value = false
  searchError.value = ''
  searchResults.value = []
}

async function openChat(item) {
  chatPeer.value = item
  chatError.value = ''
  await loadMessages()
}

/** 从用户主页弹窗的「私信」进来：按 userId 直接打开会话 */
async function openChatByUserId(rawId) {
  const id = Number(rawId)
  if (!Number.isFinite(id) || id <= 0) return
  try {
    const user = await userApi.profile(id)
    await openChat({
      userId: id,
      nickname: user?.nickname || user?.username || `星友${id}`,
      avatar: user?.avatarUrl || ''
    })
  } catch (e) {
    toast.error(e.message || '打开私信失败')
  }
}

async function loadMessages() {
  if (!chatPeer.value) return
  try {
    const data = await socialApi.messages(chatPeer.value.userId)
    chatMessages.value = Array.isArray(data) ? data : []
  } catch (e) {
    chatError.value = e.message || '消息加载失败'
  }
}

async function sendMessage() {
  if (!chatPeer.value || chatBusy.value) return
  const text = chatText.value.trim()
  if (!text) return
  chatBusy.value = true
  chatError.value = ''
  try {
    await socialApi.send(chatPeer.value.userId, text)
    chatText.value = ''
    await loadMessages()
  } catch (e) {
    chatError.value = e.message || '发送失败'
  } finally {
    chatBusy.value = false
  }
}

/** 发送图片私信（SRS SOC-03）：先走通用上传接口，再把 URL 作为 IMAGE 消息发出 */
async function sendImageMessage(event) {
  const file = event?.target?.files?.[0]
  if (!file || !chatPeer.value || chatBusy.value) return
  if (!file.type.startsWith('image/')) {
    chatError.value = '只能发送图片文件'
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    chatError.value = '图片不能超过 5MB'
    return
  }
  chatBusy.value = true
  chatError.value = ''
  try {
    const form = new FormData()
    form.append('file', file)
    form.append('kind', 'chat')
    const uploaded = await http.post('/user/uploads/image', form, { headers: { 'Content-Type': 'multipart/form-data' } })
    const url = uploaded?.url || uploaded?.data?.url
    if (!url) throw new Error('图片上传失败')
    await socialApi.send(chatPeer.value.userId, url, 'IMAGE')
    await loadMessages()
  } catch (e) {
    chatError.value = e.message || '图片发送失败'
  } finally {
    chatBusy.value = false
    if (event?.target) event.target.value = ''
  }
}

/** 举报这条私信（SRS SOC-05：MESSAGE 类型） */
function reportMessage(msg) {
  reportTarget.value = { type: 'MESSAGE', id: msg.id }
}
function closeChat() {
  chatPeer.value = null
  chatMessages.value = []
  chatError.value = ''
}

onMounted(async () => {
  await loadAll()
  // 从用户主页弹窗「私信」跳转过来：?peer=<userId>
  const peer = route.query.peer
  if (peer) {
    await openChatByUserId(peer)
    router.replace({ name: 'social', query: {} })
  }
})
</script>

<template>
  <div class="social-page page">
    <div class="container">
      <header class="social-head">
        <div class="social-head-row">
          <h1>好友与私信</h1>
          <button class="social-btn primary" type="button" @click="router.push('/together')">
            一起听歌
          </button>
        </div>
        <p class="social-sub">
          互相关注即为好友，好友私信无限制；只是单向关注时，发一条后要等对方回复才能再发。
        </p>
      </header>

      <!-- 搜人：ID 精确匹配，用户名 / 昵称模糊匹配 -->
      <form class="social-search" role="search" @submit.prevent="runSearch(keyword)">
        <label class="social-search-label" for="social-keyword">搜索用户</label>
        <input
          id="social-keyword"
          v-model="keyword"
          name="keyword"
          class="social-search-input"
          type="search"
          maxlength="32"
          autocomplete="off"
          placeholder="输入用户 ID（8 位数字）或用户名"
        />
        <button class="social-btn primary" type="submit" :disabled="searching">
          {{ searching ? '搜索中…' : '搜索' }}
        </button>
        <button v-if="searched" class="social-btn" type="button" @click="clearSearch">清除</button>
      </form>
      <p class="social-myid">
        我的 ID：<strong>{{ summary.myUserNo || '—' }}</strong>
        <span>把这串数字发给朋友，对方就能在「好友与私信」里直接搜到你</span>
      </p>

      <div class="social-stats glass">
        <button
          v-for="item in stats"
          :key="item.key"
          type="button"
          class="social-stat"
          :class="{ active: tab === item.tab }"
          :title="`查看${item.label}`"
          @click="switchTab(item.tab)"
        >
          <strong>{{ item.value }}</strong>
          {{ item.label }}
        </button>
      </div>

      <!-- 搜索结果：有关键字时用结果代替下面的标签页列表 -->
      <section v-if="searched" class="social-result">
        <header class="social-result-head">
          <strong>搜索结果</strong>
          <em v-if="searchError" class="chat-error">{{ searchError }}</em>
          <em v-else>{{ searchResults.length }} 人</em>
        </header>
        <p v-if="searchError" class="social-empty">再试一次，或换用户名搜索</p>
        <p v-else-if="!searchResults.length" class="social-empty">
          {{ searchEmptyText }}
        </p>
        <ul v-else class="social-list glass">
          <li v-for="item in searchResults" :key="item.userId" class="social-row">
            <span class="social-avatar">
              <img v-if="item.avatar" :src="item.avatar" :alt="item.nickname" />
              <AppIcon v-else name="user" :size="16" />
            </span>
            <div class="social-main">
              <strong>{{ item.nickname }}</strong>
              <span class="social-meta">
                <em>@{{ item.username }}</em>
                <em class="social-no">ID {{ item.userNo || '—' }}</em>
              </span>
            </div>
            <span v-if="item.self" class="social-tag self">自己</span>
            <span v-else-if="item.friend" class="social-tag">好友</span>
            <template v-if="!item.self">
              <button class="social-btn" @click="toggleFollow(item)">
                {{ item.following ? '取消关注' : '关注' }}
              </button>
              <button class="social-btn primary" @click="openChat(item)">私信</button>
            </template>
          </li>
        </ul>
      </section>

      <template v-else>
        <div class="social-tabs">
          <button
            v-for="item in tabs"
            :key="item.key"
            class="social-tab"
            :class="{ active: tab === item.key }"
            @click="tab = item.key"
          >
            {{ item.label }}
          </button>
        </div>

        <p v-if="loading" class="social-empty">加载中…</p>
        <template v-else>
          <!-- 关注的歌手（cre_singer_follow）：和「用户」里代表同一人的记录已合并，不会重复 -->
          <section v-if="tab === 'following' && merged.singers.length" class="social-group">
            <p class="social-group-title">
              歌手
              <em>{{ merged.singers.length }}</em>
            </p>
            <ul class="social-list glass">
              <li v-for="item in merged.singers" :key="'artist-' + item.id" class="social-row">
                <span class="social-avatar">
                  <img v-if="item.avatarUrl" :src="item.avatarUrl" :alt="item.name" />
                  <AppIcon v-else name="music" :size="16" />
                </span>
                <div class="social-main social-main-click" @click="openArtist(item)">
                  <strong>
                    {{ item.name }}
                    <span v-if="item.genre" class="social-tag artist">{{ item.genre }}</span>
                  </strong>
                  <span class="social-meta">
                    <em>{{ item.followerCount || 0 }} 粉丝</em>
                    <em v-if="item.region">{{ item.region }}</em>
                  </span>
                </div>
                <button
                  class="social-btn"
                  :disabled="busyArtistId === item.id"
                  title="点击取消关注"
                  @click="unfollowArtist(item)"
                >
                  {{ busyArtistId === item.id ? '处理中…' : '已关注' }}
                </button>
              </li>
            </ul>
          </section>

          <p v-if="listEmpty" class="social-empty">{{ emptyText }}</p>
          <!-- 私信会话（SVC-08 会话表）：最后一条 + 未读 + 置顶/免打扰 -->
          <ul v-else-if="tab === 'sessions'" class="social-list glass">
            <li v-for="item in currentList" :key="'s-' + item.userId" class="social-row session-row">
              <span class="social-avatar" @click="openChat(item)">
                <img v-if="item.avatar" :src="item.avatar" :alt="item.nickname" />
                <AppIcon v-else name="user" :size="16" />
              </span>
              <div class="social-main session-main" @click="openChat(item)">
                <strong>
                  {{ item.nickname }}
                  <span v-if="item.pinned" class="session-badge">置顶</span>
                  <span v-if="item.muted" class="session-badge muted">免打扰</span>
                </strong>
                <span class="social-meta">
                  <em>{{ item.lastFromMe ? '我：' : '' }}{{ item.lastContent || '还没有消息' }}</em>
                </span>
                <em class="session-time">{{ (item.lastTime || '').slice(5, 16) }}</em>
              </div>
              <span v-if="item.unread" class="session-unread">{{ item.unread > 99 ? '99+' : item.unread }}</span>
              <button class="social-btn" @click.stop="togglePin(item)">{{ item.pinned ? '取消置顶' : '置顶' }}</button>
              <button class="social-btn" @click.stop="toggleMute(item)">{{ item.muted ? '取消免打扰' : '免打扰' }}</button>
              <button class="social-btn primary" @click.stop="openChat(item)">私信</button>
            </li>
          </ul>
          <template v-else>
            <p v-if="tab === 'following' && merged.singers.length" class="social-group-title">
              用户
              <em>{{ currentList.length }}</em>
            </p>
            <ul class="social-list glass">
              <li v-for="item in currentList" :key="item.userId" class="social-row">
                <span class="social-avatar">
                  <img v-if="item.avatar" :src="item.avatar" :alt="item.nickname" />
                  <AppIcon v-else name="user" :size="16" />
                </span>
                <div class="social-main">
                  <strong>{{ item.nickname }}</strong>
                  <span class="social-meta">
                    <em>@{{ item.username }}</em>
                    <em class="social-no">ID {{ item.userNo || '—' }}</em>
                  </span>
                </div>
                <span v-if="item.friend" class="social-tag">好友</span>
                <!-- TA 也是歌手：同一个人不重复成行，用这个标记跳到歌手主页 -->
                <button
                  v-if="merged.artistByUser.has(Number(item.userId))"
                  type="button"
                  class="social-tag artist tag-btn"
                  title="TA 也是歌手，点开歌手主页"
                  @click.stop="openArtist(merged.artistByUser.get(Number(item.userId)))"
                >
                  歌手
                </button>
                <button class="social-btn" @click="toggleFollow(item)">
                  {{ followingSet.has(item.userId) ? '取消关注' : '关注' }}
                </button>
                <button class="social-btn primary" @click="openChat(item)">私信</button>
              </li>
            </ul>
          </template>
        </template>
      </template>
    </div>

    <!-- 聊天面板 -->
    <div v-if="chatPeer" class="chat-mask" @click.self="closeChat">
      <section class="chat glass">
        <header class="chat-head">
          <strong>与 {{ chatPeer.nickname }} 的私信</strong>
          <button class="chat-close" @click="closeChat">×</button>
        </header>
        <p class="chat-hint">
          好友可无限畅聊；非好友只能发一条，等对方回复后才能再发。
        </p>
        <div class="chat-body">
          <p v-if="!chatMessages.length" class="social-empty">还没有消息，先说句话吧</p>
          <div
            v-for="msg in chatMessages"
            :key="msg.id"
            class="chat-msg"
            :class="{ mine: msg.fromId !== chatPeer.userId }"
          >
            <template v-if="msg.type === 'IMAGE'">
              <img class="chat-image" :src="msg.content" alt="图片消息" loading="lazy" />
            </template>
            <template v-else>
              <span>{{ msg.content }}</span>
            </template>
            <button class="chat-report" title="举报这条私信" @click="reportMessage(msg)">
              <AppIcon name="flag" :size="12" />
            </button>
          </div>
        </div>
        <p v-if="chatError" class="chat-error">{{ chatError }}</p>
        <footer class="chat-foot">
          <input
            id="chat-input"
            v-model="chatText"
            name="chatMessage"
            class="chat-input"
            maxlength="500"
            placeholder="输入私信内容"
            @keyup.enter="sendMessage"
          />
          <label class="chat-image-btn" title="发送图片">
            <AppIcon name="camera" :size="16" />
            <input type="file" accept="image/*" class="chat-image-input" @change="sendImageMessage" />
          </label>
          <button class="social-btn primary" :disabled="chatBusy" @click="sendMessage">
            {{ chatBusy ? '发送中…' : '发送' }}
          </button>
        </footer>
      </section>
    </div>
    <ReportDialog
      v-if="reportTarget.id"
      :target-type="reportTarget.type"
      :target-id="reportTarget.id"
      @close="reportTarget = { type: '', id: null }"
      @submitted="reportTarget = { type: '', id: null }"
    />
  </div>
</template>

<style scoped>
/* 注意：本页根节点带全局 .page 类，顶部留白由 .page 提供
   （calc(var(--header-height) + 28px + var(--safe-top))）。
   不要再给 .social-page 写 padding 简写，否则会覆盖 .page 的 padding-top，
   标题就会叠到固定头部下面。 */
.social-head h1 { font-size: 24px; margin: 0 0 6px; }
.social-head-row { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.social-head-row h1 { margin: 0; }
.social-head-row .social-btn { margin-left: 0; margin-bottom: 6px; }
.social-sub { font-size: 13px; opacity: 0.65; margin: 0 0 16px; }
/* 搜索行：桌面一行排开，手机自动换行 */
.social-search { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; }
.social-search-label { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
.social-search-input {
  flex: 1 1 150px; min-width: 0; max-width: 460px; padding: 9px 14px; border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.18); background: rgba(255, 255, 255, 0.05);
  color: inherit; font-size: 13px; font-family: inherit;
}
.social-search-input::placeholder { color: rgba(255, 255, 255, 0.4); }
.social-search-input:focus { outline: none; border-color: rgba(240, 200, 120, 0.75); }
.social-search .social-btn { margin-left: 0; }
.social-myid { font-size: 12px; opacity: 0.7; margin: 0 0 16px; }
.social-myid strong { color: #f0c878; font-size: 14px; letter-spacing: 0.06em; }
.social-myid span { opacity: 0.75; margin-left: 8px; }
.social-result-head { display: flex; align-items: baseline; gap: 10px; font-size: 13px; margin-bottom: 8px; }
.social-result-head em { font-style: normal; opacity: 0.6; }
.social-stats { display: flex; gap: 6px; flex-wrap: wrap; padding: 12px 12px; font-size: 13px; margin-bottom: 14px; }
.social-stats strong { color: #f0c878; font-size: 18px; margin-right: 4px; }
/* 四个数字都是按钮：点一下切到对应列表 */
.social-stat {
  display: inline-flex; align-items: baseline; gap: 2px;
  padding: 5px 12px; border-radius: 10px;
  border: 1px solid transparent; background: transparent;
  color: inherit; font: inherit; font-size: 13px; cursor: pointer;
  transition: background 0.16s ease, border-color 0.16s ease;
}
.social-stat:hover { border-color: rgba(240, 200, 120, 0.45); background: rgba(240, 200, 120, 0.08); }
.social-stat.active { border-color: rgba(240, 200, 120, 0.75); background: rgba(240, 200, 120, 0.12); }
/* 关注列表里的歌手分组 */
.social-group { margin-bottom: 14px; }
.social-group-title {
  display: flex; align-items: baseline; gap: 8px;
  margin: 0 0 6px; padding: 0 4px;
  font-size: 12.5px; letter-spacing: 0.04em; opacity: 0.75;
}
.social-group-title em { font-style: normal; opacity: 0.7; }
.social-main-click { cursor: pointer; }
.social-main-click:hover strong { color: #f0c878; }
.social-tag.artist { color: #8fd6ff; border-color: rgba(143, 214, 255, 0.5); margin-left: 6px; }
.social-tag.self { color: rgba(255, 255, 255, 0.6); border-color: rgba(255, 255, 255, 0.28); }
/* 「歌手」标记可点：同一个人只保留用户这一行，歌手主页从这里进 */
.social-tag.tag-btn { background: transparent; font: inherit; font-size: 11px; line-height: 1.7; cursor: pointer; }
.social-tag.tag-btn:hover { background: rgba(143, 214, 255, 0.16); }
.social-tabs { display: flex; gap: 8px; margin-bottom: 12px; }
.social-tab {
  padding: 6px 16px; border-radius: 999px; border: 1px solid rgba(255, 255, 255, 0.16);
  background: transparent; color: inherit; font-size: 13px; cursor: pointer;
}
.social-tab.active { border-color: rgba(240, 200, 120, 0.9); color: #f0c878; background: rgba(240, 200, 120, 0.12); }
.social-list { list-style: none; margin: 0; padding: 8px 14px; }
.social-row { display: flex; align-items: center; gap: 10px; padding: 10px 0; border-bottom: 1px solid rgba(255, 255, 255, 0.06); }
.social-row:last-child { border-bottom: none; }
.social-avatar { width: 34px; height: 34px; border-radius: 50%; overflow: hidden; display: flex; align-items: center; justify-content: center; background: rgba(255, 255, 255, 0.08); flex-shrink: 0; }
.social-avatar img { width: 100%; height: 100%; object-fit: cover; }
.social-main { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.social-main strong { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
/* 用户名和 ID 各自一行也不会被截断：手机窄屏时自动换行 */
.social-meta { display: flex; flex-wrap: wrap; gap: 2px 8px; font-size: 12px; opacity: 0.55; min-width: 0; }
.social-meta em { font-style: normal; white-space: nowrap; }
.social-meta .social-no { color: rgba(240, 200, 120, 0.85); opacity: 1; letter-spacing: 0.02em; }
.social-tag { font-size: 11px; color: #f0c878; border: 1px solid rgba(240, 200, 120, 0.5); border-radius: 999px; padding: 1px 8px; flex-shrink: 0; }
.social-btn { flex-shrink: 0; white-space: nowrap; margin-left: auto; padding: 5px 12px; border-radius: 999px; border: 1px solid rgba(255, 255, 255, 0.18); background: transparent; color: inherit; font-size: 12px; cursor: pointer; }
.social-btn.primary { border-color: rgba(240, 200, 120, 0.9); color: #f0c878; }
.social-btn + .social-btn { margin-left: 8px; }
.social-btn:disabled { opacity: 0.6; cursor: not-allowed; }
.social-empty { font-size: 13px; opacity: 0.6; padding: 16px 4px; }
/* 私信会话行 */
.session-row { align-items: center; }
.session-main { cursor: pointer; }
.session-main strong { display: flex; align-items: center; gap: 6px; }
.session-badge { font-size: 10px; color: #f0c878; border: 1px solid rgba(240, 200, 120, 0.5); border-radius: 4px; padding: 0 4px; }
.session-badge.muted { color: rgba(255, 255, 255, 0.45); border-color: rgba(255, 255, 255, 0.2); }
.session-time { font-style: normal; font-size: 11px; opacity: 0.4; flex-shrink: 0; }
.session-unread {
  min-width: 20px; height: 20px; padding: 0 6px; border-radius: 999px; flex-shrink: 0;
  display: inline-flex; align-items: center; justify-content: center;
  background: #f0c878; color: #1a1508; font-size: 11px; font-weight: 700;
}
.chat-mask { position: fixed; inset: 0; background: rgba(0, 0, 0, 0.55); display: flex; align-items: center; justify-content: center; z-index: 60; }
.chat { width: min(520px, 92vw); max-height: 76vh; display: flex; flex-direction: column; padding: 16px; gap: 8px; }
.chat-head { display: flex; justify-content: space-between; align-items: center; }
.chat-close { border: none; background: transparent; color: inherit; font-size: 20px; cursor: pointer; }
.chat-hint { font-size: 12px; opacity: 0.6; margin: 0; }
.chat-body { flex: 1; overflow-y: auto; display: flex; flex-direction: column; gap: 8px; padding: 8px 0; min-height: 160px; }
.chat-msg { max-width: 76%; padding: 8px 12px; border-radius: 12px; background: rgba(255, 255, 255, 0.08); font-size: 13px; align-self: flex-start; }
.chat-msg.mine { align-self: flex-end; background: rgba(240, 200, 120, 0.18); }
.chat-error { color: #f7b955; font-size: 12px; margin: 0; }
.chat-foot { display: flex; gap: 8px; }
.chat-input { flex: 1; padding: 8px 12px; border-radius: 10px; border: 1px solid rgba(255, 255, 255, 0.18); background: rgba(255, 255, 255, 0.05); color: inherit; }

.chat-image { max-width: 220px; max-height: 220px; border-radius: 12px; display: block; }
.chat-report { margin-left: 6px; background: none; border: 0; color: inherit; opacity: 0.35; cursor: pointer; }
.chat-report:hover { opacity: 0.9; }
.chat-image-btn { display: inline-flex; align-items: center; justify-content: center; width: 38px; height: 38px; border-radius: 10px; cursor: pointer; }
.chat-image-input { display: none; }

/* 窄屏：四个数字排成 2x2，避免出现「3 个一行 + 1 个掉下来」的别扭换行 */
@media (max-width: 480px) {
  .social-stats { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px; }
  .social-stat { justify-content: flex-start; justify-self: start; }
}
</style>
