<script setup>
import { computed, onBeforeUnmount, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listenRoomApi } from '@/api/listenRoom'
import { socialApi } from '@/api/social'
import { musicApi } from '@/api/music'
import { usePlayerStore } from '@/stores/player'
import { useTogetherStore } from '@/stores/together'
import { activeLyricIndex } from '@/utils/lrc'
import { useToastStore } from '@/stores/toast'
import { libraryApi } from '@/api/library'
import AppIcon from '@/components/AppIcon.vue'
import UserAvatar from '@/components/UserAvatar.vue'

const route = useRoute()
const router = useRouter()
const player = usePlayerStore()
const together = useTogetherStore()
const toast = useToastStore()

/** 房间状态都在 store 里轮询，所以页面只做展示和交互 */
const room = computed(() => together.room)
const members = computed(() => together.members)
const events = computed(() => together.events)
const song = computed(() => together.song)
const loading = computed(() => together.loading)
const busy = computed(() => together.busy)
const isOwner = computed(() => together.isOwner)
const memberCount = computed(() => together.memberCount)

const localError = ref('')
const errorMessage = computed(() => localError.value || together.error)
const joinNo = ref('')
const createTitle = ref('')
/** 我的固定房间号（第一次开房时分配，之后一直不变） */
const myRoomNo = ref('')
const myRoomStatus = ref('')

const renaming = ref(false)
const renameTitle = ref('')

const friends = ref([])
const rooms = ref([])
const roomsLoading = ref(false)
const friendsLoading = ref(false)
const inviting = ref({})

const showPicker = ref(false)
const pickerKeyword = ref('')
const pickerResults = ref([])
const pickerLoading = ref(false)

const friendsNotInRoom = computed(() => {
  const ids = new Set(members.value.map((m) => m.userId))
  return friends.value.filter((f) => !ids.has(f.userId))
})
const recentEvents = computed(() => events.value.slice(-6).reverse())
const songLabel = computed(() => (song.value ? song.value.title : room.value?.songId ? '正在加载歌曲…' : '还没有选歌'))

/* ---------------- 歌词 + 弹幕 ---------------- */

const danmakuText = ref('')
const danmakuBusy = ref(false)
/** 正在屏幕上飘的弹幕（本地动画队列，不进 store 状态） */
const floatingDanmaku = ref([])
let danmakuSeq = 0
const danmakuTimers = new Set()

const hasLyric = computed(() => player.lyric.length > 0 || !!player.lyricLoading)
const lyricIndex = computed(() => activeLyricIndex(player.lyric, player.currentTime))
/** 只渲染当前行附近的一小段，滚动更顺、DOM 也轻 */
const lyricLines = computed(() => {
  const all = player.lyric || []
  if (!all.length) return []
  const idx = Math.max(0, lyricIndex.value)
  const start = Math.max(0, idx - 2)
  return all.slice(start, idx + 6).map((line, i) => ({ ...line, index: start + i, active: start + i === lyricIndex.value }))
})

/**
 * 已经上过屏的弹幕 id（永久记录，只增不减）。
 *
 * <p>不能用「当前正在飘的那几条」判断是否播过：一条弹幕飘完 8 秒后就从 floatingDanmaku 里删掉了，
 * 但它仍然在 store 的 danmaku 列表里；只要 store 的 id 串变化（来了新弹幕），
 * 旧的那几条就会被当成「没播过」重新飘一遍——这就是之前「发新弹幕会把之前的一起重发」的原因。</p>
 */
const shownDanmaku = new Set()

/** 进房 / 换房时，把房间里已有的弹幕标记为「已播」，避免一进来就刷屏重放 */
watch(
  () => together.roomNo,
  () => {
    shownDanmaku.clear()
    for (const item of together.danmaku) shownDanmaku.add(item.id)
    floatingDanmaku.value = []
  },
  { immediate: true }
)

/** 只有真正没播过的弹幕才排进飘屏队列 */
watch(
  () => together.danmaku.map((d) => d.id).join(','),
  () => {
    let batch = 0
    for (const item of together.danmaku) {
      if (shownDanmaku.has(item.id)) continue
      shownDanmaku.add(item.id)
      pushDanmaku(item, batch++ * 0.5)
    }
  }
)

function pushDanmaku(item, delay = 0) {
  const duration = 8 + Math.random() * 3
  const entry = {
    key: 'd' + ++danmakuSeq,
    id: item.id,
    text: item.nickname ? `${item.nickname}：${item.detail}` : item.detail,
    /** 会员弹幕有专属颜色和金色边框（后端按有效期判定 vip） */
    vip: !!item.vip,
    top: 6 + Math.random() * 64,
    duration,
    delay
  }
  floatingDanmaku.value = [...floatingDanmaku.value, entry].slice(-8)
  const timer = setTimeout(() => {
    floatingDanmaku.value = floatingDanmaku.value.filter((f) => f.key !== entry.key)
    danmakuTimers.delete(timer)
  }, (duration + delay) * 1000 + 500)
  danmakuTimers.add(timer)
}

async function submitDanmaku() {
  if (danmakuBusy.value) return
  const text = danmakuText.value.trim()
  if (!text) return
  danmakuBusy.value = true
  try {
    const ok = await together.sendDanmaku(text)
    if (ok) danmakuText.value = ''
  } finally {
    danmakuBusy.value = false
  }
}

onBeforeUnmount(() => {
  for (const timer of danmakuTimers) clearTimeout(timer)
  danmakuTimers.clear()
})


/* ---------------------------------------------------------------- 加载 */

/** 拉一次我的固定房间号，用于创建面板提示 */
async function loadMine() {
  try {
    const data = await listenRoomApi.mine()
    myRoomNo.value = data?.roomNo || ''
    myRoomStatus.value = data?.status || ''
  } catch {
    myRoomNo.value = ''
    myRoomStatus.value = ''
  }
}

async function loadRooms() {
  roomsLoading.value = true
  try {
    const data = await listenRoomApi.rooms(20)
    rooms.value = Array.isArray(data) ? data : []
  } catch {
    rooms.value = []
  } finally {
    roomsLoading.value = false
  }
}

async function loadFriends() {
  friendsLoading.value = true
  try {
    const data = await socialApi.friends()
    friends.value = Array.isArray(data) ? data : []
  } catch {
    friends.value = []
  } finally {
    friendsLoading.value = false
  }
}

/* ---------------------------------------------------------------- 操作 */

async function createRoom() {
  localError.value = ''
  const data = await together.createRoom(createTitle.value.trim() || undefined)
  if (!data) return
  createTitle.value = ''
  await loadMine()
  await loadRooms()
  toast.success(myRoomNo.value ? `房间已开好，房间号 ${myRoomNo.value}` : '房间已创建，把房间号发给好友吧')
}

async function joinRoom(roomNo) {
  localError.value = ''
  const data = await together.joinRoom(roomNo)
  if (!data) return
  joinNo.value = ''
  toast.success('已进入房间，一起听歌吧')
  if (route.query.room) router.replace('/together')
}

async function leaveRoom() {
  const no = room.value?.roomNo
  await together.leave()
  toast.info('已退出房间')
  resetLocal()
  await loadRooms()
  return no
}

async function closeRoom() {
  await together.close()
  toast.info('房间已关闭')
  resetLocal()
  await loadMine()
  await loadRooms()
}

function resetLocal() {
  pickerResults.value = []
  showPicker.value = false
  renaming.value = false
  localError.value = ''
}

/* ---- 房主改房间名（房间号不变）---- */
function startRename() {
  renameTitle.value = room.value?.title || ''
  renaming.value = true
}

async function saveRename() {
  const title = renameTitle.value.trim()
  if (!title) {
    renaming.value = false
    return
  }
  const ok = await together.rename(title)
  renaming.value = false
  if (ok) toast.success('房间名已更新')
  else toast.error(together.error || '改名失败')
}

/** 房主操作：踢人 / 转让 / 调整人数上限（SVC-09 房间状态与人数控制） */
async function kickMember(member) {
  const ok = await together.kick(member)
  if (ok) toast.success(`已把 ${member.nickname} 移出房间`)
  else toast.error(together.error || '踢人失败')
}

async function transferOwner(member) {
  const ok = await together.transfer(member)
  if (ok) toast.success(`房主已转让给 ${member.nickname}`)
  else toast.error(together.error || '转让失败')
}

async function changeLimit(value) {
  const ok = await together.changeLimit(value)
  if (ok) toast.success(`人数上限已改为 ${value} 人`)
  else {
    toast.error(together.error || '修改失败')
    await together.refresh()
  }
}

async function inviteFriend(friend) {
  if (inviting.value[friend.userId]) return
  inviting.value = { ...inviting.value, [friend.userId]: true }
  try {
    const ok = await together.invite(friend.userId)
    if (ok) toast.success(`已邀请 ${friend.nickname}`)
    else toast.error(together.error || '邀请失败')
  } finally {
    inviting.value = { ...inviting.value, [friend.userId]: false }
  }
}

function copyRoomNo() {
  if (!room.value?.roomNo) return
  const text = String(room.value.roomNo)
  if (navigator.clipboard?.writeText) {
    navigator.clipboard.writeText(text).then(
      () => toast.success('房间号已复制'),
      () => toast.info('房间号：' + text)
    )
  } else {
    toast.info('房间号：' + text)
  }
}

async function searchSongs() {
  const keyword = pickerKeyword.value.trim()
  if (!keyword) {
    pickerResults.value = []
    return
  }
  pickerLoading.value = true
  try {
    // /api/music/search 返回 { songs, artists, albums, total }，房间换歌只用歌曲
    const data = await musicApi.search({ keyword, type: 'song', page: 1, size: 10 })
    pickerResults.value = (data?.songs || []).slice(0, 10)
  } catch {
    pickerResults.value = []
  } finally {
    pickerLoading.value = false
  }
}

/**
 * 换歌：直接把这首放进全局播放器，App 里的监听会把房主的新歌同步给房间。
 * 这样在房间页换歌和在别的页面（首页/搜索/歌单）点歌，行为完全一致。
 */
async function pickSong(item) {
  showPicker.value = false
  pickerKeyword.value = ''
  pickerResults.value = []
  try {
    await player.playSong(item)
    toast.success('已换歌：' + item.title)
  } catch (e) {
    toast.error(e.message || '换歌失败')
  }
}

function togglePlay() {
  player.toggle()
}


/* ---------------- 绑定歌单（SRS REC-01） ---------------- */
const myPlaylists = ref([])
const pickedPlaylistId = ref('')
const playlistBusy = ref(false)

async function loadMyPlaylists() {
  try {
    myPlaylists.value = (await libraryApi.playlists()) || []
  } catch {
    myPlaylists.value = []
  }
}

async function bindPlaylist() {
  if (!pickedPlaylistId.value || playlistBusy.value) return
  playlistBusy.value = true
  try {
    const detail = await libraryApi.playlistDetail(pickedPlaylistId.value)
    const songs = (await libraryApi.playlistSongs(pickedPlaylistId.value)) || []
    const songIds = songs.map((s) => s.id || s.songId).filter(Boolean)
    if (!songIds.length) {
      toast.error('这个歌单还没有歌曲')
      return
    }
    await together.bindPlaylist(Number(pickedPlaylistId.value), detail?.name || '一起听歌单', songIds)
    toast.success('歌单已绑定，房主端播完会自动切下一首')
  } catch (e) {
    toast.error(e.message || '绑定歌单失败')
  } finally {
    playlistBusy.value = false
  }
}

async function unbindPlaylist() {
  if (playlistBusy.value) return
  playlistBusy.value = true
  try {
    await together.unbindPlaylist()
    toast.success('已取消歌单播放')
  } catch (e) {
    toast.error(e.message || '取消失败')
  } finally {
    playlistBusy.value = false
  }
}
onMounted(async () => {
  await together.loadCurrent()
  await loadMine()
  await loadFriends()
  await loadRooms()
  await loadMyPlaylists()
  // 歌播完自动切歌单下一首（仅房主生效）
  globalThis.__togetherHandleEnded = () => together.handlePlaybackEnded()
  const inviteNo = route.query.room
  if (inviteNo && !room.value) {
    await joinRoom(inviteNo)
  }
})

onUnmounted(() => {
  globalThis.__togetherHandleEnded = null
})
</script>

<template>
  <div class="together-page page">
    <div class="container">
      <header class="tg-head">
        <h1>一起听歌</h1>
        <p class="tg-sub">
          创建房间后把房间号发给好友，好友进来时房间内会提示「谁加入了」；房主换歌、播放暂停，大家进度自动跟着走。
        </p>
      </header>

      <p v-if="loading" class="tg-empty">加载中…</p>

      <!-- 不在房间：创建 / 加入 -->
      <template v-else-if="!room">
        <div class="tg-grid">
          <section class="tg-card glass">
            <h2>{{ myRoomNo ? '重新开房' : '创建房间' }}</h2>
            <p class="tg-card-tip">
              给房间起个名字；房间号由系统随机分配，<strong>之后一直是这个号</strong>，好友可以长期记住。
            </p>
            <label class="tg-label" for="tg-title">房间名</label>
            <input
              id="tg-title"
              v-model="createTitle"
              class="tg-input"
              maxlength="40"
              placeholder="例如：深夜一起听"
            />
            <p v-if="myRoomNo" class="tg-fixed">
              我的固定房间号 <strong>{{ myRoomNo }}</strong>
              <span>{{ myRoomStatus === 'OPEN' ? '（房间正在进行中）' : '（当前没开房，重新开房还是这个号）' }}</span>
            </p>
            <button class="btn btn-primary" :disabled="busy" @click="createRoom">
              {{ busy ? '创建中…' : myRoomNo ? '重新开房' : '创建房间' }}
            </button>
          </section>

          <section class="tg-card glass">
            <h2>加入好友的房间</h2>
            <p class="tg-card-tip">输入好友发来的 6 位房间号</p>
            <input
              id="tg-room-no"
              v-model="joinNo"
              class="tg-input"
              maxlength="6"
              inputmode="numeric"
              placeholder="例如 847915"
              @keyup.enter="joinRoom(joinNo)"
            />
            <button class="btn btn-ghost" :disabled="busy" @click="joinRoom(joinNo)">
              {{ busy ? '加入中…' : '加入房间' }}
            </button>
          </section>
        </div>
        <p v-if="errorMessage" class="tg-error">{{ errorMessage }}</p>

        <!-- 房间列表（SVC-09 发现房间） -->
        <section class="tg-card glass tg-rooms">
          <header class="tg-people-head">
            <h3>正在进行的房间</h3>
            <em>{{ roomsLoading ? '加载中…' : `${rooms.length} 个房间` }}</em>
          </header>
          <p v-if="!roomsLoading && !rooms.length" class="tg-empty-sm">
            现在没有别人开的房间，自己开一个再邀请好友吧
          </p>
          <ul v-else class="tg-room-list">
            <li v-for="r in rooms" :key="r.roomNo" class="tg-room-item">
              <div class="tg-room-item-main">
                <strong>{{ r.title }}</strong>
                <em>
                  房主 {{ r.ownerName }} · {{ r.memberCount }}/{{ r.memberLimit }} 人 ·
                  {{ r.playing ? '播放中' : '已暂停' }}
                  <span v-if="r.isMine" class="tg-mine">我的房间</span>
                </em>
              </div>
              <span class="tg-room-no-sm">{{ r.roomNo }}</span>
              <button
                v-if="r.isMine || r.memberCount < r.memberLimit"
                class="tg-mini"
                :disabled="busy"
                @click="joinRoom(r.roomNo)"
              >
                {{ r.isMine ? '进入' : '加入' }}
              </button>
              <button v-else class="tg-mini" disabled>已满</button>
            </li>
          </ul>
        </section>
      </template>

      <!-- 在房间里 -->
      <template v-else>
        <section class="tg-room glass">
          <header class="tg-room-head">
            <div class="tg-room-title">
              <h2>
                {{ room.title }}
                <button v-if="isOwner" class="tg-rename" type="button" @click="startRename">改名</button>
              </h2>
              <form v-if="renaming" class="tg-rename-form" @submit.prevent="saveRename">
                <input
                  id="tg-rename"
                  v-model="renameTitle"
                  class="tg-input"
                  maxlength="40"
                  placeholder="新的房间名"
                />
                <button class="tg-mini" type="submit">保存</button>
                <button class="tg-mini" type="button" @click="renaming = false">取消</button>
              </form>
              <p class="tg-room-meta">
                房主 {{ room.ownerName }} · {{ memberCount }}/{{ room.memberLimit }} 人 ·
                <span :class="['tg-live', { on: room.playing }]">{{ room.playing ? '播放中' : '已暂停' }}</span>
              </p>
            </div>
            <div class="tg-room-no">
              <em>固定房间号</em>
              <strong>{{ room.roomNo }}</strong>
              <button class="tg-mini" @click="copyRoomNo">复制</button>
            </div>
          </header>

          <div class="tg-now">
            <div class="tg-cover">
              <img v-if="song && song.coverUrl" :src="song.coverUrl" :alt="song.title" />
              <AppIcon v-else name="music" :size="24" />
            </div>
            <div class="tg-now-meta">
              <strong>{{ songLabel }}</strong>
              <em>{{ song ? song.artistName : isOwner ? '点右侧「换歌」选一首' : '等房主选歌' }}</em>
            </div>
            <div class="tg-now-actions">
              <button v-if="isOwner" class="tg-mini" @click="togglePlay">
                <AppIcon :name="player.playing ? 'pause' : 'play'" :size="14" />
                {{ player.playing ? '暂停' : '播放' }}
              </button>
              <button v-if="isOwner" class="tg-mini" @click="showPicker = !showPicker">换歌</button>
            </div>
          </div>

          <div v-if="showPicker" class="tg-picker">
            <div class="tg-picker-row">
              <input
                id="tg-picker"
                v-model="pickerKeyword"
                class="tg-input"
                placeholder="搜索歌曲名 / 歌手"
                @keyup.enter="searchSongs"
              />
              <button class="btn btn-ghost btn-sm" :disabled="pickerLoading" @click="searchSongs">
                {{ pickerLoading ? '搜索中…' : '搜索' }}
              </button>
            </div>
            <ul v-if="pickerResults.length" class="tg-song-list">
              <li v-for="item in pickerResults" :key="item.id">
                <button class="tg-song" @click="pickSong(item)">
                  <strong>{{ item.title }}</strong>
                  <em>{{ item.artistName }}</em>
                </button>
              </li>
            </ul>
            <p v-else class="tg-empty-sm">
              {{ pickerKeyword ? '没有搜到，换个关键字试试' : '输入关键字搜索要一起听的歌' }}
            </p>
          </div>

          <!-- 一起听：歌词 + 弹幕（所有人可见） -->
          <section class="tg-lyric">
            <header class="tg-people-head">
              <h3>歌词 · 弹幕</h3>
              <em>{{ player.lyric.length ? '跟着房间进度走' : hasLyric ? '歌词加载中…' : '这首歌还没有歌词' }}</em>
            </header>
            <div class="tg-lyric-stage">
              <div class="tg-lyric-lines">
                <p v-if="!player.lyric.length" class="tg-empty-sm">
                  {{ hasLyric ? '歌词加载中…' : '这首歌暂时没有歌词，可以发弹幕聊两句' }}
                </p>
                <template v-else>
                  <p
                    v-for="line in lyricLines"
                    :key="line.index"
                    class="tg-lyric-line"
                    :class="{ active: line.active }"
                  >
                    {{ line.text }}
                  </p>
                </template>
              </div>
              <div class="tg-danmaku-layer">
                <span
                  v-for="item in floatingDanmaku"
                  :key="item.key"
                  class="tg-danmaku"
                  :class="{ vip: item.vip }"
                  :style="{ top: item.top + '%', animationDuration: item.duration + 's', animationDelay: item.delay + 's' }"
                >
                  <span v-if="item.vip" class="tg-danmaku-vip-tag">VIP</span>{{ item.text }}
                </span>
              </div>
            </div>
            <form class="tg-danmaku-form" @submit.prevent="submitDanmaku">
              <input
                id="tg-danmaku"
                v-model="danmakuText"
                class="tg-input"
                maxlength="60"
                placeholder="发条弹幕，房间里的人都能看到（最多 60 字）"
              />
              <button class="btn btn-primary btn-sm" type="submit" :disabled="danmakuBusy">
                {{ danmakuBusy ? '发送中…' : '发送弹幕' }}
              </button>
            </form>
          </section>

          <!-- 绑定歌单（SRS REC-01） -->
          <section v-if="isOwner" class="tg-playlist">
            <span class="tg-playlist-label">
              <AppIcon name="queue" :size="15" />
              歌单：{{ room.playlistTitle || '未绑定' }}
              <em v-if="room.playlistSize">{{ (room.playlistIndex || 0) + 1 }} / {{ room.playlistSize }}</em>
            </span>
            <template v-if="!room.playlistId">
              <select v-model="pickedPlaylistId" class="tg-limit-select">
                <option value="">选择我的歌单</option>
                <option v-for="p in myPlaylists" :key="p.id" :value="p.id">{{ p.name }}</option>
              </select>
              <button class="btn btn-ghost btn-sm" :disabled="playlistBusy || !pickedPlaylistId" @click="bindPlaylist">
                绑定歌单
              </button>
            </template>
            <template v-else>
              <button class="btn btn-ghost btn-sm" :disabled="playlistBusy" @click="together.nextPlaylistSong()">
                下一首
              </button>
              <button class="btn btn-ghost btn-sm" :disabled="playlistBusy" @click="unbindPlaylist">取消歌单</button>
            </template>
          </section>

          <div class="tg-people">
            <div class="tg-people-head">
              <h3>房间里的人</h3>
              <span class="tg-limit">
                {{ memberCount }}/{{ room.memberLimit }} 人
                <template v-if="isOwner">
                  <select
                    id="tg-member-limit"
                    name="memberLimit"
                    class="tg-limit-select"
                    :value="room.memberLimit"
                    @change="changeLimit($event.target.value)"
                  >
                    <option v-for="n in 49" :key="n" :value="n + 1">{{ n + 1 }} 人</option>
                  </select>
                </template>
              </span>
            </div>
            <ul class="tg-member-list">
              <li v-for="m in members" :key="m.userId" class="tg-member">
                <UserAvatar :src="m.avatar" :name="m.nickname" :size="34" :vip-type="m.vipType" />
                <span class="tg-member-name">
                  <strong>{{ m.nickname }}</strong>
                  <em>
                    ID {{ m.userNo || '—' }}
                    <template v-if="m.owner"> · 房主</template>
                    <template v-else-if="m.friend"> · 好友</template>
                  </em>
                </span>
                <template v-if="isOwner && !m.owner">
                  <button class="tg-mini" @click="transferOwner(m)">转让</button>
                  <button class="tg-mini danger" @click="kickMember(m)">踢出</button>
                </template>
              </li>
            </ul>
          </div>

          <footer class="tg-foot">
            <button v-if="isOwner" class="btn btn-ghost btn-sm" @click="closeRoom">关闭房间</button>
            <button v-else class="btn btn-ghost btn-sm" @click="leaveRoom">退出房间</button>
          </footer>
        </section>

        <!-- 邀请好友 -->
        <section class="tg-invite glass">
          <header class="tg-people-head">
            <h3>邀请好友一起听</h3>
            <em>{{ friendsLoading ? '加载中…' : `还有 ${friendsNotInRoom.length} 位好友可邀请` }}</em>
          </header>
          <p v-if="!friendsLoading && !friendsNotInRoom.length" class="tg-empty-sm">
            还没有可邀请的好友：先到「好友与私信」里互相关注，互关后就是好友了
          </p>
          <ul v-else class="tg-friend-list">
            <li v-for="f in friendsNotInRoom" :key="f.userId" class="tg-friend">
              <UserAvatar :src="f.avatar" :name="f.nickname" :size="30" :vip-type="f.vipType" />
              <span class="tg-member-name">
                <strong>{{ f.nickname }}</strong>
                <em>ID {{ f.userNo || '—' }}</em>
              </span>
              <button class="tg-mini" :disabled="inviting[f.userId]" @click="inviteFriend(f)">
                {{ inviting[f.userId] ? '邀请中…' : '邀请' }}
              </button>
            </li>
          </ul>
        </section>

        <!-- 房间动态（好友进来会在这里 + 顶部提示） -->
        <section class="tg-events glass">
          <header class="tg-people-head">
            <h3>房间动态</h3>
            <em>好友进入会有提示</em>
          </header>
          <ul v-if="recentEvents.length" class="tg-event-list">
            <li v-for="e in recentEvents" :key="e.id" class="tg-event" :class="{ vip: e.action === 'DANMAKU' && e.vip }">
              <AppIcon :name="e.action === 'JOIN' ? 'user' : e.action === 'SONG' ? 'music' : e.action === 'DANMAKU' ? 'bell' : 'bell'" :size="13" />
              <span>
                <template v-if="e.action === 'DANMAKU' && e.vip"><em class="tg-event-vip">VIP</em></template>
                {{ e.detail }}
              </span>
              <em>{{ (e.createTime || '').slice(11, 16) }}</em>
            </li>
          </ul>
          <p v-else class="tg-empty-sm">还没有动态</p>
        </section>
      </template>
    </div>
  </div>
</template>

<style scoped>
/* 顶部留白由全局 .page 提供，不要再用 padding 简写覆盖 */
.tg-head h1 { font-size: 24px; margin: 0 0 6px; }
.tg-sub { font-size: 13px; opacity: 0.65; margin: 0 0 18px; max-width: 720px; line-height: 1.7; }
.tg-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 14px; }
.tg-card { padding: 18px; border-radius: 16px; }
.tg-card h2 { font-size: 16px; margin: 0 0 6px; }
.tg-card-tip { font-size: 12px; opacity: 0.6; margin: 0 0 12px; }
.tg-input {
  width: 100%; padding: 9px 14px; border-radius: 10px; font-size: 13px; font-family: inherit;
  border: 1px solid rgba(255, 255, 255, 0.18); background: rgba(255, 255, 255, 0.05); color: inherit;
  margin-bottom: 10px;
}
.tg-input::placeholder { color: rgba(255, 255, 255, 0.4); }
.tg-input:focus { outline: none; border-color: rgba(240, 200, 120, 0.75); }
.tg-error { color: #f7b955; font-size: 13px; margin-top: 10px; }
.tg-empty { font-size: 13px; opacity: 0.6; padding: 18px 2px; }
.tg-empty-sm { font-size: 12px; opacity: 0.55; margin: 8px 0 0; }
.tg-room { padding: 18px; border-radius: 16px; margin-bottom: 14px; }
.tg-room-head { display: flex; flex-wrap: wrap; gap: 12px; justify-content: space-between; align-items: flex-start; }
.tg-room-title h2 { font-size: 18px; margin: 0 0 6px; display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.tg-rename {
  padding: 2px 10px; border-radius: 999px; border: 1px solid rgba(255, 255, 255, 0.22);
  background: transparent; color: inherit; font-size: 11px; cursor: pointer; font-family: inherit;
}
.tg-rename-form { display: flex; align-items: center; gap: 8px; margin: 0 0 8px; flex-wrap: wrap; }
.tg-rename-form .tg-input { margin-bottom: 0; flex: 1 1 200px; min-width: 0; max-width: 320px; }
.tg-label { display: block; font-size: 12px; opacity: 0.6; margin-bottom: 6px; }
.tg-fixed { font-size: 12px; opacity: 0.75; margin: 0 0 12px; }
.tg-fixed strong { color: #f0c878; font-size: 15px; letter-spacing: 0.06em; }
.tg-fixed span { opacity: 0.7; }
.tg-room-meta { font-size: 12px; opacity: 0.65; margin: 0; }
.tg-live { color: #f0c878; }
.tg-live.on::before { content: '● '; }
.tg-room-no {
  display: flex; align-items: center; gap: 8px; padding: 8px 12px; border-radius: 12px;
  background: rgba(255, 255, 255, 0.05); border: 1px solid rgba(255, 255, 255, 0.12);
}
.tg-room-no em { font-style: normal; font-size: 11px; opacity: 0.6; }
.tg-room-no strong { color: #f0c878; font-size: 16px; letter-spacing: 0.08em; }
.tg-mini {
  display: inline-flex; align-items: center; gap: 4px; padding: 5px 12px; border-radius: 999px;
  border: 1px solid rgba(240, 200, 120, 0.6); background: transparent; color: #f0c878;
  font-size: 12px; cursor: pointer; font-family: inherit; white-space: nowrap;
}
.tg-mini:disabled { opacity: 0.5; cursor: not-allowed; }
.tg-now {
  display: flex; align-items: center; gap: 12px; margin: 14px 0 6px; padding: 12px;
  border-radius: 12px; background: rgba(255, 255, 255, 0.04);
}
.tg-cover {
  width: 46px; height: 46px; border-radius: 10px; overflow: hidden; flex-shrink: 0;
  display: flex; align-items: center; justify-content: center; background: rgba(255, 255, 255, 0.08);
}
.tg-cover img { width: 100%; height: 100%; object-fit: cover; }
.tg-now-meta { display: flex; flex-direction: column; gap: 3px; min-width: 0; flex: 1; }
.tg-now-meta strong { font-size: 14px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.tg-now-meta em { font-style: normal; font-size: 12px; opacity: 0.6; }
.tg-now-actions { display: flex; gap: 8px; flex-shrink: 0; }
.tg-picker { margin-top: 10px; padding: 12px; border-radius: 12px; background: rgba(255, 255, 255, 0.04); }
.tg-picker-row { display: flex; gap: 8px; align-items: flex-start; }
.tg-picker-row .tg-input { margin-bottom: 0; }
.tg-song-list { list-style: none; margin: 10px 0 0; padding: 0; max-height: 240px; overflow-y: auto; }
.tg-song, .tg-member, .tg-friend, .tg-event {
  display: flex; align-items: center; gap: 10px; width: 100%;
  padding: 8px 6px; border: none; background: transparent; color: inherit;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06); font-family: inherit; text-align: left;
}
.tg-song { cursor: pointer; }
.tg-song:hover { background: rgba(255, 255, 255, 0.05); }
.tg-song strong { font-size: 13px; }
.tg-song em { font-style: normal; font-size: 12px; opacity: 0.55; margin-left: auto; }
.tg-people { margin-top: 14px; }
/* 歌词 + 弹幕 */
.tg-lyric { margin-top: 16px; }
.tg-lyric-stage {
  position: relative; margin-top: 8px; border-radius: 14px; overflow: hidden;
  min-height: 168px; padding: 14px 16px;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.06), rgba(255, 255, 255, 0.02));
  border: 1px solid rgba(255, 255, 255, 0.08);
}
.tg-lyric-lines {
  position: relative; z-index: 1; display: flex; flex-direction: column; gap: 8px;
  align-items: center; text-align: center; max-height: 208px; overflow: hidden;
}
.tg-lyric-line {
  margin: 0; font-size: 13px; line-height: 1.5; color: rgba(255, 255, 255, 0.45);
  transition: color 0.2s, transform 0.2s; max-width: 92%;
}
.tg-lyric-line.active {
  color: #f5e6c8; font-size: 15px; font-weight: 600; transform: scale(1.02);
  text-shadow: 0 0 18px rgba(240, 200, 120, 0.45);
}
.tg-danmaku-layer { position: absolute; inset: 0; pointer-events: none; z-index: 2; overflow: hidden; }
.tg-danmaku {
  position: absolute; left: 100%; white-space: nowrap; font-size: 13px;
  color: #fff; padding: 3px 10px; border-radius: 999px;
  background: rgba(10, 12, 24, 0.55); border: 1px solid rgba(240, 200, 120, 0.35);
  animation-name: tg-danmaku-move; animation-timing-function: linear; animation-fill-mode: forwards;
}
/* 会员专属：金色渐变字 + 金色描边 + 外发光，普通用户仍是白字细边 */
.tg-danmaku.vip {
  color: #ffe9b0;
  font-weight: 600;
  border: 1px solid transparent;
  background:
    linear-gradient(90deg, rgba(28, 21, 8, 0.9), rgba(48, 34, 10, 0.85)) padding-box,
    linear-gradient(90deg, #ffe08a, #f0b23c, #ffd479) border-box;
  box-shadow: 0 0 14px rgba(240, 178, 60, 0.45), inset 0 0 12px rgba(255, 210, 110, 0.18);
  text-shadow: 0 0 10px rgba(255, 200, 90, 0.55);
}
.tg-danmaku-vip-tag {
  display: inline-block; margin-right: 5px; padding: 0 5px; border-radius: 5px;
  font-size: 10px; font-weight: 800; letter-spacing: 0.04em;
  color: #2a1c05;
  background: linear-gradient(135deg, #ffe9a8, #f0b23c);
  box-shadow: 0 1px 6px rgba(240, 178, 60, 0.5);
  vertical-align: 1px;
}
/* 房间动态里的会员弹幕也标金 */
.tg-event.vip span { color: #ffe9b0; }
.tg-event-vip {
  display: inline-block; margin-right: 4px; padding: 0 4px; border-radius: 4px;
  font-style: normal; font-size: 9px; font-weight: 800; color: #2a1c05;
  background: linear-gradient(135deg, #ffe9a8, #f0b23c);
}
@keyframes tg-danmaku-move {
  from { transform: translateX(0); }
  to { transform: translateX(calc(-100vw - 100%)); }
}
.tg-danmaku-form { display: flex; gap: 8px; margin-top: 10px; }
.tg-danmaku-form .tg-input { flex: 1; }
.tg-people-head { display: flex; align-items: baseline; justify-content: space-between; gap: 10px; }
.tg-people-head h3 { font-size: 14px; margin: 0 0 6px; }
.tg-people-head em { font-style: normal; font-size: 12px; opacity: 0.55; }
.tg-member-list, .tg-friend-list, .tg-event-list { list-style: none; margin: 0; padding: 0; }
.tg-member:last-child, .tg-friend:last-child, .tg-event:last-child { border-bottom: none; }
.tg-member-name { display: flex; flex-direction: column; gap: 2px; min-width: 0; flex: 1; }
.tg-member-name strong { font-size: 13px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.tg-member-name em { font-style: normal; font-size: 11px; opacity: 0.55; }
.tg-invite, .tg-events { padding: 16px 18px; border-radius: 16px; margin-bottom: 14px; }
.tg-friend { justify-content: space-between; }
.tg-event { font-size: 12px; }
.tg-event span { flex: 1; min-width: 0; }
.tg-event em { font-style: normal; font-size: 11px; opacity: 0.45; }
.tg-foot { display: flex; gap: 10px; margin-top: 16px; flex-wrap: wrap; }
/* 房间列表 / 人数上限 / 踢人与转让 */
.tg-rooms { margin-top: 14px; }
.tg-room-list { list-style: none; margin: 8px 0 0; padding: 0; }
.tg-room-item { display: flex; align-items: center; gap: 10px; padding: 9px 2px; border-bottom: 1px solid rgba(255, 255, 255, 0.06); }
.tg-room-item:last-child { border-bottom: none; }
.tg-room-item-main { display: flex; flex-direction: column; gap: 3px; min-width: 0; flex: 1; }
.tg-room-item-main strong { font-size: 13px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.tg-room-item-main em { font-style: normal; font-size: 11px; opacity: 0.55; }
.tg-mine { color: #f0c878; opacity: 0.9; margin-left: 6px; }
.tg-room-no-sm { font-size: 12px; letter-spacing: 0.08em; color: #f0c878; flex-shrink: 0; }
.tg-limit { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; opacity: 0.75; }
.tg-limit-select {
  padding: 2px 6px; border-radius: 6px; border: 1px solid rgba(255, 255, 255, 0.2);
  background: rgba(255, 255, 255, 0.06); color: inherit; font-size: 12px; font-family: inherit;
}
.tg-mini.danger { border-color: rgba(247, 150, 120, 0.6); color: #f79678; }

.tg-playlist {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin: 12px 0;
  padding: 10px 14px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.04);
  border: 1px dashed rgba(255, 255, 255, 0.14);
  font-size: 13px;
}
.tg-playlist-label { display: inline-flex; align-items: center; gap: 6px; }
.tg-playlist-label em { font-style: normal; opacity: 0.6; }</style>
