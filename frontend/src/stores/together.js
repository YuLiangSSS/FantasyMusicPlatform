import { defineStore } from 'pinia'
import { listenRoomApi } from '@/api/listenRoom'
import { musicApi } from '@/api/music'
import { usePlayerStore } from './player'
import { useToastStore } from './toast'

/** 房间状态轮询：2.5 秒；房主上报进度 5 秒 */
const STATE_INTERVAL = 2500
const SYNC_INTERVAL = 5000
/** 与房主进度偏差超过这个秒数才纠正，避免每轮都跳 */
const DRIFT_TOLERANCE = 3

let stateTimer = null
let syncTimer = null
/** WebSocket 连接（SRS REC-01）：连上后轮询降频，断开自动回到 2.5s */
let ws = null
let wsHeartbeat = null

/**
 * 一起听歌房间会话（全局单例）。
 *
 * <p>以前房间状态只在「一起听歌」页面里轮询，离开页面就失去同步；现在提到 store：
 * 只要人还在房间里，全局播放器（任何页面底部的播放条）都会跟着房间走——
 * 房主换歌 / 播放暂停 / 进度都会同步，成员在别的页面也一起听。</p>
 */
export const useTogetherStore = defineStore('together', {
  state: () => ({
    room: null,
    members: [],
    events: [],
    /** 弹幕（最近 30 条，房间页会滚动播放） */
    danmaku: [],
    song: null,
    lastEventId: 0,
    lastDanmakuId: 0,
    loading: false,
    busy: false,
    error: '',
    /** 正在把房间状态同步到播放器时置 true，避免「跟随播放」反向触发「房主换歌」 */
    applying: false
  }),
  getters: {
    active: (s) => !!s.room && s.room.status === 'OPEN',
    isOwner: (s) => !!(s.room && s.room.isOwner),
    roomNo: (s) => s.room?.roomNo || '',
    memberCount: (s) => s.members.length,
    memberLimit: (s) => s.room?.memberLimit || 12,
    songTitle: (s) => (s.song ? s.song.title : s.room?.songId ? '正在加载歌曲…' : '还没有选歌')
  },
  actions: {
    /* ---------------------------------------------------------- 加载 */

    async loadCurrent() {
      this.loading = true
      this.error = ''
      try {
        const data = await listenRoomApi.current()
        if (data && data.roomNo) {
          await this.applyState(data, { reset: true })
          this.startPolling()
          this.startSync()
        }
      } catch (e) {
        if (e.code !== 4035) this.error = e.message || '房间信息加载失败'
      } finally {
        this.loading = false
      }
    },

    async applyState(data, { reset = false } = {}) {
      if (!data || !data.roomNo) return
      this.room = data
      this.members = Array.isArray(data.members) ? data.members : []

      const incoming = Array.isArray(data.events) ? data.events : []
      if (incoming.length) {
        const maxId = incoming[incoming.length - 1].id
        if (reset) {
          this.events = incoming
          this.lastEventId = maxId
          this.collectDanmaku(incoming, false)
        } else {
          const fresh = incoming.filter((e) => e.id > this.lastEventId)
          if (fresh.length) {
            this.events = [...this.events, ...fresh].slice(-40)
            this.lastEventId = maxId
            this.collectDanmaku(fresh, true)
            this.announce(fresh)
          }
        }
      }
      await this.syncSong(data)
      await this.followPlayback(data)
    },

    /** 弹幕单独收集（不弹 toast，交给房间页滚动显示） */
    collectDanmaku(events, onlyNew) {
      const seen = new Set(this.danmaku.map((d) => d.id))
      const rows = (events || []).filter((e) => e.action === 'DANMAKU' && e.detail && !seen.has(e.id))
      if (!rows.length) return
      this.danmaku = [...this.danmaku, ...rows].slice(-30)
      if (onlyNew) this.lastDanmakuId = rows[rows.length - 1].id
    },

    /** 发弹幕：本人立刻看到，其他人靠房间轮询收到 */
    async sendDanmaku(text) {
      const content = String(text || '').trim()
      if (!content || !this.room?.roomNo) return false
      if (content.length > 60) {
        useToastStore().error('弹幕最多 60 个字')
        return false
      }
      try {
        const data = await listenRoomApi.danmaku(this.room.roomNo, content)
        if (data) this.danmaku = [...this.danmaku, data].slice(-30)
        return true
      } catch (e) {
        useToastStore().error(e.message || '弹幕发送失败')
        return false
      }
    },

    /** 好友进来 / 换歌 / 离开 都弹一条提示（弹幕不弹，页面里滚动） */
    announce(list) {
      const toast = useToastStore()
      for (const event of list) {
        if (event.action === 'DANMAKU') continue
        if (event.userId && this.room && event.userId === this.room.myUserId) continue
        const text = event.detail || '房间有新动态'
        if (event.action === 'JOIN') toast.success(text)
        else toast.info(text)
      }
    },

    async syncSong(data) {
      if (!data.songId) {
        this.song = null
        return
      }
      if (this.song && this.song.id === data.songId) return
      try {
        this.song = (await musicApi.song(data.songId)) || null
      } catch {
        this.song = null
      }
    },

    /**
     * 播放跟随：房间换歌就切歌，播放/暂停跟着走，进度偏差大了再纠正。
     * 这里不区分是谁：房主自己的播放器也会被对齐（他换歌后本地已经在放同一首）。
     */
    async followPlayback(data) {
      if (!data.songId || !this.song) return
      const player = usePlayerStore()
      this.applying = true
      try {
        if (player.current?.id !== data.songId) {
          await player.playSong(this.song)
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
      } catch {
        /* 播放失败忽略，下一轮再试 */
      } finally {
        this.applying = false
      }
    },

    /* ---------------------------------------------------------- 轮询 */

    /* ---------------------------------------------------------- 歌单（REC-01） */

    /** 房主绑定歌单：songIds 由页面从歌单详情带入 */
    async bindPlaylist(playlistId, title, songIds) {
      const data = await listenRoomApi.bindPlaylist(this.room.roomNo, playlistId, title, songIds)
      if (data) await this.applyState(data, { reset: true })
    },

    async unbindPlaylist() {
      const data = await listenRoomApi.unbindPlaylist(this.room.roomNo)
      if (data) await this.applyState(data, { reset: true })
    },

    async nextPlaylistSong() {
      const data = await listenRoomApi.nextPlaylistSong(this.room.roomNo)
      if (data) await this.applyState(data, { reset: true })
    },

    /** 歌播完：房主且绑定歌单时切下一首；返回 true 表示已接管 */
    handlePlaybackEnded() {
      if (!this.room?.playlistId) return false
      if (!this.room?.isOwner) return false
      this.nextPlaylistSong().catch(() => {})
      return true
    },
    /* ---------------------------------------------------------- WebSocket（REC-01） */

    /** 建立房间 WebSocket；失败静默，继续用轮询兜底 */
    connectWs() {
      this.disconnectWs()
      if (!this.room?.roomNo || typeof window === 'undefined') return
      const token = localStorage.getItem('fantasy_token') || localStorage.getItem('token') || ''
      const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
      const url = proto + '//' + window.location.host + '/ws/listen-room?roomNo='
        + encodeURIComponent(this.room.roomNo) + '&token=' + encodeURIComponent(token)
      try {
        ws = new WebSocket(url)
      } catch {
        ws = null
        return
      }
      ws.onopen = () => {
        // 连上后轮询降频到 8 秒，仍保留兜底
        this.startPolling(8000)
        wsHeartbeat = setInterval(() => {
          if (ws && ws.readyState === WebSocket.OPEN) ws.send('ping')
        }, 25000)
      }
      ws.onmessage = (event) => {
        try {
          const data = JSON.parse(event.data || '{}')
          if (data.type === 'refresh') this.refresh()
        } catch {
          /* 忽略非 JSON 帧 */
        }
      }
      ws.onclose = () => {
        this.disconnectWs(false)
        // WS 断开后回到正常轮询
        if (this.room?.roomNo) this.startPolling()
      }
      ws.onerror = () => {}
    },

    disconnectWs(reconnectTimer = true) {
      if (wsHeartbeat) {
        clearInterval(wsHeartbeat)
        wsHeartbeat = null
      }
      if (ws) {
        const socket = ws
        ws = null
        try {
          socket.close()
        } catch {
          /* 已关闭 */
        }
      }
      if (reconnectTimer) {
        // 调用方主动断开时同时停掉降频轮询，由 reset 统一收尾
        this.stopPolling()
      }
    },
    startPolling(interval = STATE_INTERVAL) {
      if (stateTimer) { clearInterval(stateTimer); stateTimer = null }
      stateTimer = setInterval(() => this.refresh(), interval)
    },

    stopPolling() {
      if (ws) this.disconnectWs(false)
      if (stateTimer) {
        clearInterval(stateTimer)
        stateTimer = null
      }
      this.stopSync()
    },

    async refresh() {
      if (!this.room?.roomNo || this.busy) return
      try {
        const data = await listenRoomApi.state(this.room.roomNo, this.lastEventId)
        if (data) await this.applyState(data)
      } catch (e) {
        if (e.code === 4030 || e.code === 4032 || e.code === 4035) {
          useToastStore().info(e.message || '房间已结束')
          this.reset()
        }
      }
    },

    startSync() {
      this.stopSync()
      if (!this.isOwner) return
      syncTimer = setInterval(() => this.pushSync(), SYNC_INTERVAL)
    },

    stopSync() {
      if (syncTimer) {
        clearInterval(syncTimer)
        syncTimer = null
      }
    },

    async pushSync() {
      if (!this.room?.roomNo || !this.isOwner) return
      const player = usePlayerStore()
      try {
        await listenRoomApi.sync(this.room.roomNo, {
          playing: player.playing,
          positionSec: Math.floor(player.currentTime || 0),
          songId: player.current?.id || this.room.songId
        })
      } catch {
        /* 下一轮再试 */
      }
    },

    /** 房主播放/暂停切了一下：立刻同步，不等 5 秒 */
    async syncPlayback() {
      if (!this.room?.roomNo || !this.isOwner || this.applying) return
      const player = usePlayerStore()
      try {
        await listenRoomApi.sync(this.room.roomNo, {
          playing: player.playing,
          positionSec: Math.floor(player.currentTime || 0),
          songId: player.current?.id || this.room.songId
        })
      } catch {
        /* ignore */
      }
    },

    /** 房主在任意页面换歌：把当前播放的歌同步给房间 */
    async changeSong(song) {
      if (!this.room?.roomNo || !this.isOwner || this.applying || !song?.id) return
      if (this.room.songId === song.id) return
      try {
        const data = await listenRoomApi.changeSong(this.room.roomNo, song.id, song.title)
        await this.applyState(data)
      } catch (e) {
        useToastStore().error(e.message || '同步换歌失败')
      }
    },

    /* ---------------------------------------------------------- 操作 */

    async createRoom(title) {
      if (this.busy) return null
      this.busy = true
      this.error = ''
      const player = usePlayerStore()
      try {
        const data = await listenRoomApi.create(title, player.current?.id)
        await this.applyState(data, { reset: true })
        this.startPolling()
        this.startSync()
        return data
      } catch (e) {
        this.error = e.message || '创建房间失败'
        return null
      } finally {
        this.busy = false
      }
    },

    async joinRoom(roomNo) {
      const no = String(roomNo || '').trim()
      if (!no) {
        this.error = '请输入房间号'
        return null
      }
      this.busy = true
      this.error = ''
      try {
        const data = await listenRoomApi.join(no)
        await this.applyState(data, { reset: true })
        this.startPolling()
        this.startSync()
        return data
      } catch (e) {
        this.error = e.message || '加入房间失败'
        return null
      } finally {
        this.busy = false
      }
    },

    async leave() {
      if (!this.room?.roomNo) return
      const roomNo = this.room.roomNo
      this.reset()
      try {
        await listenRoomApi.leave(roomNo)
      } catch {
        /* ignore */
      }
    },

    async close() {
      if (!this.room?.roomNo) return
      const roomNo = this.room.roomNo
      this.reset()
      try {
        await listenRoomApi.close(roomNo)
      } catch {
        /* ignore */
      }
    },

    async rename(title) {
      if (!this.room?.roomNo) return false
      try {
        const data = await listenRoomApi.rename(this.room.roomNo, title)
        await this.applyState(data)
        return true
      } catch (e) {
        this.error = e.message || '改名失败'
        return false
      }
    },

    async kick(member) {
      if (!this.room?.roomNo) return false
      try {
        await listenRoomApi.kick(this.room.roomNo, member.userId)
        await this.refresh()
        return true
      } catch (e) {
        this.error = e.message || '踢人失败'
        return false
      }
    },

    async transfer(member) {
      if (!this.room?.roomNo) return false
      try {
        const data = await listenRoomApi.transfer(this.room.roomNo, member.userId)
        await this.applyState(data, { reset: true })
        return true
      } catch (e) {
        this.error = e.message || '转让失败'
        return false
      }
    },

    async changeLimit(limit) {
      if (!this.room?.roomNo) return false
      try {
        const data = await listenRoomApi.config(this.room.roomNo, Number(limit))
        await this.applyState(data)
        return true
      } catch (e) {
        this.error = e.message || '修改人数上限失败'
        return false
      }
    },

    async invite(targetId) {
      if (!this.room?.roomNo) return false
      try {
        await listenRoomApi.invite(this.room.roomNo, targetId)
        return true
      } catch (e) {
        this.error = e.message || '邀请失败'
        return false
      }
    },

    reset() {
      this.stopPolling()
      this.room = null
      this.members = []
      this.events = []
      this.danmaku = []
      this.song = null
      this.lastEventId = 0
      this.error = ''
    }
  }
})

export default useTogetherStore
