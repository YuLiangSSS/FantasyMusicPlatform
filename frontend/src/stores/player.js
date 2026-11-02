import { defineStore } from 'pinia'
import { musicApi } from '@/api/music'
import { libraryApi } from '@/api/library'
import { getToken } from '@/api/http'
import { parseLrc } from '@/utils/lrc'
import { useToastStore } from './toast'

let audioEl = null
let sleepTimer = null

export const usePlayerStore = defineStore('player', {
  state: () => ({
    queue: [],
    currentIndex: -1,
    playing: false,
    loading: false,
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
    previewLimit: 0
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
        // VIP 专属歌曲试听片段：到点暂停并引导开通（后端 /play 权益判定下发）
        if (
          this.previewLimit > 0 &&
          this.duration > this.previewLimit + 2 &&
          audioEl.currentTime >= this.previewLimit
        ) {
          this.stopPreview()
          return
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
      })
      audioEl.addEventListener('play', () => {
        this.playing = true
      })
      audioEl.addEventListener('pause', () => {
        this.playing = false
      })
      audioEl.addEventListener('ended', () => this.handleEnded())
      audioEl.addEventListener('error', () => {
        this.playing = false
        this.loading = false
        if (this.current) useToastStore().error('音频加载失败，请检查网络或稍后重试')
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

    async loadCurrent(autoplay = true) {
      const song = this.current
      if (!song) return
      this.ensureAudio()
      this.currentTime = 0
      this.duration = song.duration || 0
      this.reportedCompletion = false
      this.previewLimit = 0
      this.loading = true
      try {
        audioEl.src = song.audioUrl || ''
        audioEl.load()
      } catch {
        /* ignore */
      }
      if (song.isLocal) {
        // 本地歌曲：没有歌词，也不上报播放量 / 播放记录
        this.lyric = []
        this.lyricLoading = false
        this.hasLyric = false
      } else {
        this.loadLyric(song)
        this.reportStart(song)
      }
      if (autoplay) {
        try {
          await audioEl.play()
          this.playing = true
        } catch {
          this.playing = false
        }
      }
      this.loading = false
    },

    toggle() {
      if (!this.current) return
      this.ensureAudio()
      if (audioEl.paused) {
        audioEl.play().catch(() => {})
      } else {
        audioEl.pause()
      }
    },

    pause() {
      if (audioEl) audioEl.pause()
    },

    next(auto = false) {
      if (!this.queue.length) return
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
      let prevIndex = this.currentIndex - 1
      if (prevIndex < 0) prevIndex = this.queue.length - 1
      this.currentIndex = prevIndex
      this.loadCurrent(true)
    },

    seek(seconds) {
      if (!this.ensureAudio()) return
      const target = Math.max(0, Math.min(Number(seconds) || 0, this.duration || 0))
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
          useToastStore().info('VIP 专属歌曲，先免费试听 30 秒，开通 VIP 畅听完整版')
        }
      } catch {
        this.previewLimit = 0
      }
      if (getToken()) {
        libraryApi.recordPlay({ songId: song.id, isCompleted: false, playDuration: 0 }).catch(() => {})
      }
    },

    /** 试听到点：暂停并复位试听标记（保留进度，引导开通 VIP） */
    stopPreview() {
      if (audioEl) audioEl.pause()
      this.previewLimit = 0
      useToastStore().info('试听结束，开通 VIP 可继续畅听完整歌曲')
    },

    reportCompletion() {
      const song = this.current
      // 本地歌曲不写播放记录
      if (!song || song.isLocal || !getToken()) return
      libraryApi
        .recordPlay({ songId: song.id, isCompleted: true, playDuration: Math.round(this.currentTime) })
        .catch(() => {})
    },

    handleEnded() {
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
