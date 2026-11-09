<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listenRoomApi } from '@/api/listenRoom'
import { socialApi } from '@/api/social'
import { musicApi } from '@/api/music'
import { usePlayerStore } from '@/stores/player'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import UserAvatar from '@/components/UserAvatar.vue'

const route = useRoute()
const router = useRouter()
const player = usePlayerStore()
const toast = useToastStore()

/** 轮询间隔：房间状态 2.5 秒，房主上报进度 5 秒 */
const STATE_INTERVAL = 2500
const SYNC_INTERVAL = 5000
/** 与房主进度偏差超过这个秒数才纠正，避免每轮都跳 */
const DRIFT_TOLERANCE = 3

const loading = ref(true)
const busy = ref(false)
const errorMessage = ref('')

const room = ref(null)
const members = ref([])
const events = ref([])
const song = ref(null)
const lastEventId = ref(0)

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

let stateTimer = null
let syncTimer = null

const isOwner = computed(() => !!room.value?.isOwner)
const memberCount = computed(() => members.value.length)
const friendsNotInRoom = computed(() => {
  const ids = new Set(members.value.map((m) => m.userId))
  return friends.value.filter((f) => !ids.has(f.userId))
})
const recentEvents = computed(() => events.value.slice(-6).reverse())
const songLabel = computed(() => (song.value ? song.value.title : room.value?.songId ? '正在加载歌曲…' : '还没有选歌'))

/* ---------------------------------------------------------------- 加载 */

async function loadCurrent() {
  loading.value = true
  errorMessage.value = ''
  try {
    const data = await listenRoomApi.current()
    if (data && data.roomNo) {
      applyState(data, { reset: true })
    }
  } catch (e) {
    // 不在房间时后端返回空数据，不算错误
    if (e.code !== 4035) errorMessage.value = e.message || '房间信息加载失败'
  } finally {
    loading.value = false
  }
}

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

/** 应用一次房间状态：成员、事件、歌曲、播放跟随 */
function applyState(data, { reset = false } = {}) {
  if (!data || !data.roomNo) return
  room.value = data
  members.value = Array.isArray(data.members) ? data.members : []

  const incoming = Array.isArray(data.events) ? data.events : []
  if (incoming.length) {
    const maxId = incoming[incoming.length - 1].id
    if (reset) {
      events.value = incoming
      lastEventId.value = maxId
    } else {
      const fresh = incoming.filter((e) => e.id > lastEventId.value)
      if (fresh.length) {
        events.value = [...events.value, ...fresh].slice(-40)
        lastEventId.value = maxId
        announce(fresh)
      }
    }
  }

  syncSong(data)
  followPlayback(data)
}

/** 好友进来 / 换歌 / 离开 都弹一条提示 */
function announce(list) {
  for (const event of list) {
    if (event.userId && room.value && event.userId === room.value.myUserId) continue
    const text = event.detail || '房间有新动态'
    if (event.action === 'JOIN') toast.success(text)
    else if (event.action === 'CLOSE') toast.info(text)
    else toast.info(text)
  }
}

async function syncSong(data) {
  if (!data.songId) {
    song.value = null
    return
  }
  if (song.value && song.value.id === data.songId) return
  try {
    const detail = await musicApi.song(data.songId)
    song.value = detail || null
  } catch {
    song.value = null
  }
}

/** 播放跟随：房主变了歌就切歌，播放/暂停跟着走，进度偏差大了再纠正 */
async function followPlayback(data) {
  if (!data.songId || !song.value) return
  const currentId = player.current?.id
  if (currentId !== data.songId) {
    try {
      await player.playSong(song.value)
    } catch {
      return
    }
  }
  if (data.playing && !player.playing) {
    player.toggle()
  } else if (!data.playing && player.playing) {
    player.pause()
  }
  const drift = Math.abs((player.currentTime || 0) - (data.elapsedSec || 0))
  if (data.playing && drift > DRIFT_TOLERANCE) {
    player.seek(data.elapsedSec)
  }
}

/* ---------------------------------------------------------------- 轮询 */

function startPolling() {
  stopPolling()
  stateTimer = setInterval(refresh, STATE_INTERVAL)
}

function stopPolling() {
  if (stateTimer) {
    clearInterval(stateTimer)
    stateTimer = null
  }
  stopSync()
}

async function refresh() {
  if (!room.value?.roomNo || busy.value) return
  try {
    const data = await listenRoomApi.state(room.value.roomNo, lastEventId.value)
    if (data) applyState(data)
  } catch (e) {
    if (e.code === 4030 || e.code === 4035 || e.code === 4032) {
      // 房间没了 / 被踢 / 已关闭：回到创建面板
      toast.info(e.message || '房间已结束')
      resetRoom()
    }
  }
}

/** 房主上报进度（每 5 秒 + 播放状态变化时） */
function startSync() {
  stopSync()
  if (!isOwner.value) return
  syncTimer = setInterval(pushSync, SYNC_INTERVAL)
}

function stopSync() {
  if (syncTimer) {
    clearInterval(syncTimer)
    syncTimer = null
  }
}

async function pushSync() {
  if (!room.value?.roomNo || !isOwner.value) return
  try {
    await listenRoomApi.sync(room.value.roomNo, {
      playing: player.playing,
      positionSec: Math.floor(player.currentTime || 0),
      songId: player.current?.id || room.value.songId
    })
  } catch {
    // 上报失败下一轮再试
  }
}

watch(
  () => player.playing,
  (playing) => {
    if (isOwner.value && room.value?.roomNo) {
      listenRoomApi
        .sync(room.value.roomNo, { playing, positionSec: Math.floor(player.currentTime || 0) })
        .catch(() => {})
    }
  }
)

/* ---------------------------------------------------------------- 操作 */

async function createRoom() {
  if (busy.value) return
  busy.value = true
  errorMessage.value = ''
  try {
    const data = await listenRoomApi.create(createTitle.value.trim() || undefined, player.current?.id)
    applyState(data, { reset: true })
    createTitle.value = ''
    await loadMine()
    startPolling()
    startSync()
    toast.success(myRoomNo.value ? `房间已开好，房间号 ${myRoomNo.value}` : '房间已创建，把房间号发给好友吧')
  } catch (e) {
    errorMessage.value = e.message || '创建房间失败'
  } finally {
    busy.value = false
  }
}

async function joinRoom(roomNo) {
  const no = String(roomNo || '').trim()
  if (!no) {
    errorMessage.value = '请输入房间号'
    return
  }
  busy.value = true
  errorMessage.value = ''
  try {
    const data = await listenRoomApi.join(no)
    applyState(data, { reset: true })
    joinNo.value = ''
    startPolling()
    startSync()
    toast.success('已进入房间，一起听歌吧')
    if (route.query.room) router.replace('/together')
  } catch (e) {
    errorMessage.value = e.message || '加入房间失败'
  } finally {
    busy.value = false
  }
}

async function leaveRoom() {
  if (!room.value?.roomNo) return
  try {
    await listenRoomApi.leave(room.value.roomNo)
    toast.info('已退出房间')
  } catch (e) {
    toast.error(e.message || '退出失败')
  } finally {
    resetRoom()
  }
}

async function closeRoom() {
  if (!room.value?.roomNo) return
  try {
    await listenRoomApi.close(room.value.roomNo)
    toast.info('房间已关闭')
  } catch (e) {
    toast.error(e.message || '关闭失败')
  } finally {
    resetRoom()
  }
}

function resetRoom() {
  stopPolling()
  room.value = null
  members.value = []
  events.value = []
  song.value = null
  lastEventId.value = 0
  pickerResults.value = []
  showPicker.value = false
  renaming.value = false
  loadMine()
}

/* ---- 房主改房间名（房间号不变）---- */
function startRename() {
  renameTitle.value = room.value?.title || ''
  renaming.value = true
}

async function saveRename() {
  const title = renameTitle.value.trim()
  if (!room.value?.roomNo || !title) {
    renaming.value = false
    return
  }
  try {
    const data = await listenRoomApi.rename(room.value.roomNo, title)
    applyState(data, { reset: true })
    renaming.value = false
    toast.success('房间名已更新')
  } catch (e) {
    toast.error(e.message || '改名失败')
  }
}

/** 房主操作：踢人 / 转让 / 调整人数上限（SVC-09 房间状态与人数控制） */
async function kickMember(member) {
  if (!room.value?.roomNo) return
  try {
    await listenRoomApi.kick(room.value.roomNo, member.userId)
    toast.success(`已把 ${member.nickname} 移出房间`)
    await refresh()
  } catch (e) {
    toast.error(e.message || '踢人失败')
  }
}

async function transferOwner(member) {
  if (!room.value?.roomNo) return
  try {
    const data = await listenRoomApi.transfer(room.value.roomNo, member.userId)
    applyState(data, { reset: true })
    toast.success(`房主已转让给 ${member.nickname}`)
  } catch (e) {
    toast.error(e.message || '转让失败')
  }
}

async function changeLimit(value) {
  if (!room.value?.roomNo) return
  try {
    const data = await listenRoomApi.config(room.value.roomNo, Number(value))
    applyState(data, { reset: true })
    toast.success(`人数上限已改为 ${value} 人`)
  } catch (e) {
    toast.error(e.message || '修改失败')
    await refresh()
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

async function inviteFriend(friend) {
  if (!room.value?.roomNo || inviting.value[friend.userId]) return
  inviting.value = { ...inviting.value, [friend.userId]: true }
  try {
    await listenRoomApi.invite(room.value.roomNo, friend.userId)
    toast.success(`已邀请 ${friend.nickname}`)
  } catch (e) {
    toast.error(e.message || '邀请失败')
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

async function pickSong(item) {
  if (!room.value?.roomNo) return
  try {
    const data = await listenRoomApi.changeSong(room.value.roomNo, item.id, item.title)
    data.myUserId = room.value.myUserId
    applyState(data, { reset: true })
    showPicker.value = false
    pickerKeyword.value = ''
    pickerResults.value = []
    toast.success('已换歌：' + item.title)
  } catch (e) {
    toast.error(e.message || '换歌失败')
  }
}

function togglePlay() {
  player.toggle()
  pushSync()
}

onMounted(async () => {
  await loadCurrent()
  await loadMine()
  await loadFriends()
  await loadRooms()
  if (room.value?.roomNo) {
    startPolling()
    startSync()
  }
  const inviteNo = route.query.room
  if (inviteNo && !room.value) {
    await joinRoom(inviteNo)
  }
})

onBeforeUnmount(stopPolling)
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
                    <option v-for="n in 11" :key="n" :value="n + 1">{{ n + 1 }} 人</option>
                  </select>
                </template>
              </span>
            </div>
            <ul class="tg-member-list">
              <li v-for="m in members" :key="m.userId" class="tg-member">
                <UserAvatar :src="m.avatar" :name="m.nickname" :size="34" />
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
              <UserAvatar :src="f.avatar" :name="f.nickname" :size="30" />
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
            <li v-for="e in recentEvents" :key="e.id" class="tg-event">
              <AppIcon :name="e.action === 'JOIN' ? 'user' : e.action === 'SONG' ? 'music' : 'bell'" :size="13" />
              <span>{{ e.detail }}</span>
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
</style>
