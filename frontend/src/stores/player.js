import { defineStore } from 'pinia'
import { musicApi } from '@/api/music'
import { libraryApi } from '@/api/library'
import { getToken } from '@/api/http'
import { parseLrc } from '@/utils/lrc'
import { useToastStore } from './toast'

let audioEl = null
let sleepTimer = null
/** 音频不可用提示节流：同一次失败只提示一次，避免 error 事件与 play() 拒绝重复弹 */
let lastAudioErrorAt = 0

export const usePlayerStore = defineStore('player', {
  state: () => ({
    queue: [],
    currentIndex: -1,
    playing: false,
    loading: false,
    /** 当前歌曲音频无法加载（文件丢失 / 编码不支持），播放器上给出明确提示 */
    audioFailed: false,
    currentTime: 0,
    duration: 0,
    volume: Number(localStorage.getItem('fantasy_volume') ?? 0.8),
    muted: false,
    fullscreen: false,
    showQueue: false,
    lyric: [],
    lyricLoading: false,
    hasLyric: true,
    playMode: 'loop',
    sleepEndsAt: 0,
    sleepRemaining: 0,
    reportedCompletion: false,
    /** 试听片段秒数（>0 表示当前歌曲为 VIP 专属且未开通 VIP，后端试听签发） */
    previewLimit: 0,
    /** 本次播放内试听是否已到点（防止暂停后再播放反复弹提示） */
    previewEnded: false,
    /** 上次进度上报时间戳（节流 5 秒） */
    progressSavedAt: 0
  }),
  getters: {
    current: (s) => (s.currentIndex >= 0 ? s.queue[s.currentIndex] : null),
    progress: (s) => (s.duration > 0 ? Math.min(s.currentTime / s.duration, 1) : 0),
    sleepActive: (s) => s.sleepRemaining > 0
  },
  actions: {
    ensureAudio() {
      if (audioEl) return audioEl
      audioEl = new Audio()
      audioEl.preload = 'metadata'
      audioEl.volume = this.volume
      audioEl.muted = this.muted

      audioEl.addEventListener('timeupdate', () => {
        this.currentTime = audioEl.currentTime || 0
        // VIP 专属歌曲试听片段：到点暂停并引导开通（后端 /play 权益判定下发）。
        // 不能因为 previewEnded 就不再拦截：否则「暂停后再点播放」就能听完整首，试听形同虚设。
        if (
          this.previewLimit > 0 &&
          this.duration > this.previewLimit + 2 &&
          audioEl.currentTime >= this.previewLimit
        ) {
          this.stopPreview()
          return
        }
        // 播放进度持久化：播放中每 5 秒上报一次（SVC-03）
        if (
          this.playing &&
          !this.current?.isLocal &&
          getToken() &&
          this.previewLimit === 0 &&
          Date.now() - this.progressSavedAt > 5000 &&
          this.currentTime > 3 &&
          !(this.duration > 0 && this.currentTime > this.duration - 5)
        ) {
          this.progressSavedAt = Date.now()
          this.saveProgress()
        }
        if (!this.reportedCompletion && this.duration > 0 && audioEl.currentTime >= this.duration * 0.92) {
          this.reportedCompletion = true
          this.reportCompletion()
        }
      })
      audioEl.addEventListener('loadedmetadata', () => {
        if (Number.isFinite(audioEl.duration) && audioEl.duration > 0) {
          this.duration = audioEl.duration
        }
        this.audioFailed = false
      })
      audioEl.addEventListener('play', () => {
        this.playing = true
        this.audioFailed = false
      })
      audioEl.addEventListener('pause', () => {
        this.playing = false
      })
      audioEl.addEventListener('ended', () => this.handleEnded())
      audioEl.addEventListener('error', () => {
        this.playing = false
        this.loading = false
        this.audioFailed = true
        this.notifyAudioError()
      })
      return audioEl
    },

    async playSong(song, list) {
      if (!song) return
      if (Array.isArray(list) && list.length) {
        const index = list.findIndex((item) => item.id === song.id)
        this.queue = [...list]
        this.currentIndex = index >= 0 ? index : 0
      } else if (!this.queue.length) {
        this.queue = [song]
        this.currentIndex = 0
      } else {
        const index = this.queue.findIndex((item) => item.id === song.id)
        if (index >= 0) {
          this.currentIndex = index
        } else {
          this.queue.splice(this.currentIndex + 1, 0, song)
          this.currentIndex += 1
        }
      }
      await this.loadCurrent(true)
    },

    async playQueue(list, index = 0) {
      if (!Array.isArray(list) || !list.length) return
      this.queue = [...list]
      this.currentIndex = Math.max(0, Math.min(index, list.length - 1))
      await this.loadCurrent(true)
    },

    /**
     * 还没选歌时点播放：拉一批热门歌曲，从第一首开始放。
     * 底部播放条现在一直可见，这个入口保证「没有正在播放的歌」时点播放也有反应。
     */
    async playRecommendFirst() {
      if (this.loading) return false
      try {
        const list = await musicApi.hot(12)
        const songs = Array.isArray(list) ? list : list?.songs || []
        if (!songs.length) {
          useToastStore().info('暂时没有可播放的推荐歌曲')
          return false
        }
        await this.playQueue(songs, 0)
        return true
      } catch (e) {
        useToastStore().error(e.message || '推荐加载失败，请稍后重试')
        return false
      }
    },

    async loadCurrent(autoplay = true) {
      const song = this.current
      if (!song) return
      this.ensureAudio()
      this.currentTime = 0
      this.duration = song.duration || 0
      this.reportedCompletion = false
      this.previewLimit = 0
      this.previewEnded = false
      this.audioFailed = false
      this.progressSavedAt = Date.now()
      this.loading = true
      try {
        audioEl.src = song.audioUrl || ''
        audioEl.load()
      } catch {
        /* ignore */
      }
      if (song.isLocal) {
        // 本地歌曲：没有歌词，也不上报播放量 / 播放记录 / 播放进度
        this.lyric = []
        this.lyricLoading = false
        this.hasLyric = false
      } else {
        this.loadLyric(song)
        this.reportStart(song)
        this.restoreProgress(song)
      }
      if (autoplay) {
        try {
          await audioEl.play()
          this.playing = true
        } catch (e) {
          this.playing = false
          // 浏览器自动播放策略拦截不算音频损坏，不提示
          if (e?.name !== 'NotAllowedError') {
            this.audioFailed = true
            this.notifyAudioError()
          }
        }
      }
      this.loading = false
    },

    toggle() {
      if (!this.current) return
      this.ensureAudio()
      if (audioEl.paused) {
        audioEl.play().catch((e) => {
          this.playing = false
          if (e?.name === 'NotAllowedError') return
          this.audioFailed = true
          this.notifyAudioError()
        })
      } else {
        audioEl.pause()
      }
    },

    /** 音频文件不可用（丢失 / 编码不支持）时给出可操作的提示，节流 3 秒 */
    notifyAudioError() {
      if (Date.now() - lastAudioErrorAt < 3000) return
      lastAudioErrorAt = Date.now()
      const title = this.current?.title ? `《${this.current.title}》` : '当前歌曲'
      useToastStore().error(`${title}音频文件不可用（可能已丢失或编码不支持），请重新上传或切换歌曲`, 5000)
    },

    pause() {
      if (audioEl) {
        audioEl.pause()
        this.saveProgress()
        // PLAY-02：暂停时上报播放流水（fail-silent）
        this.reportPlayFlow()
      }
    },

    next(auto = false) {
      if (!this.queue.length) return
      // PLAY-02：切歌前上报上一首播放流水（fail-silent）
      this.reportPlayFlow()
      if (auto && this.playMode === 'single') {
        this.seek(0)
        this.ensureAudio().play().catch(() => {})
        return
      }
      let nextIndex
      if (this.playMode === 'shuffle' && this.queue.length > 1) {
        do {
          nextIndex = Math.floor(Math.random() * this.queue.length)
        } while (nextIndex === this.currentIndex)
      } else {
        nextIndex = this.currentIndex + 1
        if (nextIndex >= this.queue.length) {
          if (auto && this.playMode !== 'loop') {
            this.pause()
            this.seek(0)
            return
          }
          nextIndex = 0
        }
      }
      this.currentIndex = nextIndex
      this.loadCurrent(true)
    },

    prev() {
      if (!this.queue.length) return
      if (this.currentTime > 3) {
        this.seek(0)
        return
      }
      // PLAY-02：切歌前上报上一首播放流水（fail-silent）
      this.reportPlayFlow()
      let prevIndex = this.currentIndex - 1
      if (prevIndex < 0) prevIndex = this.queue.length - 1
      this.currentIndex = prevIndex
      this.loadCurrent(true)
    },

    seek(seconds) {
      if (!this.ensureAudio()) return
      let target = Math.max(0, Math.min(Number(seconds) || 0, this.duration || 0))
      // 试听中不允许拖到试听边界之后（否则拖一下就绕过 30 秒限制）
      if (this.previewLimit > 0 && target > this.previewLimit) {
        target = this.previewLimit
      }
      try {
        audioEl.currentTime = target
        this.currentTime = target
      } catch {
        /* ignore */
      }
    },

    seekByRatio(ratio) {
      if (!this.duration) return
      this.seek(this.duration * Math.max(0, Math.min(1, ratio)))
    },

    setVolume(value) {
      const volume = Math.max(0, Math.min(1, Number(value)))
      this.volume = volume
      this.muted = volume === 0
      localStorage.setItem('fantasy_volume', String(volume))
      if (this.ensureAudio()) {
        audioEl.volume = volume
        audioEl.muted = this.muted
      }
    },

    toggleMute() {
      this.muted = !this.muted
      if (this.ensureAudio()) audioEl.muted = this.muted
    },

    togglePlayMode() {
      const modes = ['loop', 'single', 'shuffle']
      const index = modes.indexOf(this.playMode)
      this.playMode = modes[(index + 1) % modes.length]
      const tips = { loop: '列表循环', single: '单曲循环', shuffle: '随机播放' }
      useToastStore().info(tips[this.playMode])
    },

    openFull() {
      if (!this.current) return
      this.fullscreen = true
      document.body.style.overflow = 'hidden'
    },

    closeFull() {
      this.fullscreen = false
      document.body.style.overflow = ''
    },

    toggleFull() {
      if (this.fullscreen) this.closeFull()
      else this.openFull()
    },

    async loadLyric(song) {
      if (!song) return
      if (song.isLocal) {
        // 本地歌曲不请求后端歌词接口
        this.lyric = []
        this.lyricLoading = false
        this.hasLyric = false
        return
      }
      this.lyricLoading = true
      this.lyric = []
      this.hasLyric = Boolean(song.hasLyric)
      try {
        const data = await musicApi.lyric(song.id)
        this.lyric = parseLrc(data?.lyric)
        this.hasLyric = Boolean(data?.lyric)
      } catch {
        this.lyric = []
      } finally {
        this.lyricLoading = false
      }
    },

    async reportStart(song) {
      // 本地歌曲不报播放量、不写播放记录
      if (!song || song.isLocal) return
      try {
        const data = await musicApi.reportPlay(song.id)
        // 播放权益判定结果：非 VIP 播 VIP 专属歌曲时只发 30 秒试听
        this.previewLimit = data?.preview && data?.previewLimit > 0 ? Number(data.previewLimit) : 0
        if (this.previewLimit > 0) {
          if (data?.songLevel === 3) {
            useToastStore().info('收费单曲，购买后可听完整版，先试听 30 秒')
          } else if (data?.songLevel === 2) {
            useToastStore().info('超级会员专属歌曲，先免费试听 30 秒，开通 SVIP 畅听完整版')
          } else {
            useToastStore().info('会员专属歌曲，先免费试听 30 秒，开通 VIP 畅听完整版')
          }
          // PLAY-03：试听开始时尽量走 preview 计数（每日 5 次），失败静默不影响原流程
          this.countPreview(song)
        }
      } catch {
        this.previewLimit = 0
      }
      if (getToken()) {
        libraryApi.recordPlay({ songId: song.id, isCompleted: false, playDuration: 0 }).catch(() => {})
      }
    },

    /**
     * 试听计数（PLAY-03）：调用 preview 接口签发凭证并扣减每日次数。
     * 返回的 previewLimit 优先用于覆盖播放器试听边界；接口报错（如次数用完）时 toast 提示。
     */
    countPreview(song) {
      if (!song || song.isLocal) return Promise.resolve()
      return musicApi
        .preview(song.id)
        .then((data) => {
          if (data?.previewLimit && Number(data.previewLimit) > 0) {
            this.previewLimit = Number(data.previewLimit)
          }
          return data
        })
        .catch((e) => {
          const message = e?.message || ''
          if (message.includes('用完') || message.includes('限量') || message.includes('试听')) {
            useToastStore().info(message, 4000)
          }
          return null
        })
    },

    /**
     * 试听到点：暂停 + 把播放头钉在试听边界，并只在第一次提示。
     * 之后用户再点播放仍会被 timeupdate 拦回边界（试听不能通过「暂停再播」续听）。
     */
    stopPreview() {
      if (audioEl) {
        audioEl.pause()
        try {
          audioEl.currentTime = this.previewLimit
        } catch {
          /* ignore */
        }
      }
      const firstTime = !this.previewEnded
      this.previewEnded = true
      this.currentTime = this.previewLimit
      if (!firstTime) return
      const level = this.current?.songLevel
      useToastStore().info(
        level === 3 ? '试听结束，购买单曲可继续畅听'
          : level === 2 ? '试听结束，开通 SVIP 可继续畅听完整歌曲'
            : '试听结束，开通 VIP 可继续畅听完整歌曲'
      )
    },

    /** 广告解锁 / 购买成功后清除试听限制，避免继续被当成「试听结束」拦截 */
    clearPreviewBlock() {
      this.previewLimit = 0
      this.previewEnded = false
    },

    /** 保存当前播放进度（节流调用 + 暂停时调用，失败静默） */
    saveProgress() {
      const song = this.current
      if (!song || song.isLocal || !getToken()) return
      libraryApi
        .saveProgress({
          songId: song.id,
          position: Math.round(this.currentTime),
          duration: Math.round(this.duration || song.duration || 0)
        })
        .catch(() => {})
    },

    /** 恢复上次播放进度：超过 10 秒且未接近结尾时自动续播（SVC-03 进度持久化） */
    async restoreProgress(song) {
      if (!song || song.isLocal || !getToken()) return
      try {
        const data = await libraryApi.songProgress(song.id)
        const position = Number(data?.positionSec || 0)
        const total = Number(data?.durationSec || 0)
        if (position < 10 || (total > 0 && position > total - 10)) return
        const seekTo = () => this.seek(position)
        if (audioEl && Number.isFinite(audioEl.duration) && audioEl.duration > 0) {
          seekTo()
        } else {
          audioEl?.addEventListener('loadedmetadata', seekTo, { once: true })
        }
        useToastStore().info('已恢复上次播放进度')
      } catch {
        /* 无进度记录，忽略 */
      }
    },

    reportCompletion() {
      const song = this.current
      // 本地歌曲不写播放记录
      if (!song || song.isLocal || !getToken()) return
      libraryApi
        .recordPlay({ songId: song.id, isCompleted: true, playDuration: Math.round(this.currentTime) })
        .catch(() => {})
      // PLAY-02：上报播放流水（实际播放秒数 + 是否试听），失败静默
      this.reportPlayFlow()
    },

    /** 播放流水上报（PLAY-02）：fail-silent，避免影响播放主流程 */
    reportPlayFlow() {
      const song = this.current
      if (!song || song.isLocal || !getToken()) return
      const played = Math.round(this.currentTime)
      if (played <= 0) return
      const isPreview = this.previewLimit > 0 && played >= this.previewLimit - 1
      musicApi.reportPlayRecord(song.id, played, isPreview).catch(() => {})
    },

    handleEnded() {
      // 一起听房间绑定歌单时（SRS REC-01）：房主的歌播完自动切歌单下一首
      if (globalThis.__togetherHandleEnded && globalThis.__togetherHandleEnded()) {
        return
      }
      if (this.playMode === 'single') {
        this.ensureAudio().play().catch(() => {})
        return
      }
      this.next(true)
    },

    setSleep(minutes) {
      if (sleepTimer) {
        clearInterval(sleepTimer)
        sleepTimer = null
      }
      const value = Number(minutes) || 0
      if (value <= 0) {
        this.sleepEndsAt = 0
        this.sleepRemaining = 0
        return
      }
      this.sleepEndsAt = Date.now() + value * 60 * 1000
      this.sleepRemaining = value * 60
      sleepTimer = setInterval(() => {
        const remain = Math.max(0, Math.ceil((this.sleepEndsAt - Date.now()) / 1000))
        this.sleepRemaining = remain
        if (remain <= 0) {
          clearInterval(sleepTimer)
          sleepTimer = null
          this.sleepEndsAt = 0
          this.sleepRemaining = 0
          this.pause()
          useToastStore().info('定时关闭时间到，已暂停播放')
        }
      }, 1000)
    },

    cancelSleep() {
      if (sleepTimer) {
        clearInterval(sleepTimer)
        sleepTimer = null
      }
      this.sleepEndsAt = 0
      this.sleepRemaining = 0
    },

    clearQueue() {
      this.pause()
      if (audioEl) audioEl.src = ''
      this.queue = []
      this.currentIndex = -1
      this.currentTime = 0
      this.duration = 0
      this.lyric = []
    }
  }
})
