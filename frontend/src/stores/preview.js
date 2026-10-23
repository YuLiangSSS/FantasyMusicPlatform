import { defineStore } from 'pinia'
import { musicApi } from '@/api/music'
import { libraryApi } from '@/api/library'
import { getToken } from '@/api/http'
import { usePlayerStore } from './player'
import { useToastStore } from './toast'

/** 卡片试听固定 30 秒，到时长或音频结束自动复位 */
export const PREVIEW_SECONDS = 30

let audioEl = null

export const usePreviewStore = defineStore('preview', {
  state: () => ({
    songId: null,
    playing: false,
    currentTime: 0,
    duration: PREVIEW_SECONDS
  }),
  getters: {
    progress: (s) => Math.min(1, s.currentTime / (s.duration || PREVIEW_SECONDS)),
    isPreviewing: (s) => (songId) => Number(songId) === s.songId
  },
  actions: {
    ensureAudio() {
      if (audioEl) return audioEl
      audioEl = new Audio()
      audioEl.preload = 'metadata'
      audioEl.volume = 0.8
      audioEl.addEventListener('timeupdate', () => {
        if (!this.songId) return
        const time = audioEl.currentTime || 0
        this.currentTime = Math.min(time, PREVIEW_SECONDS)
        if (time >= PREVIEW_SECONDS) this.stop()
      })
      audioEl.addEventListener('ended', () => {
        if (this.songId) this.stop()
      })
      audioEl.addEventListener('error', () => {
        if (!this.songId) return
        this.stop()
        useToastStore().error('试听加载失败，请稍后再试')
      })
      return audioEl
    },

    /** 同一首歌切换播放/暂停；不同歌曲则互斥切换 */
    async toggle(song) {
      if (!song) return
      if (this.songId === song.id) {
        if (this.playing) this.pause()
        else await this.resume()
        return
      }
      await this.start(song)
    },

    async start(song) {
      const player = usePlayerStore()
      if (player.playing) player.pause()
      this.stop()
      this.songId = song.id
      this.currentTime = 0
      this.duration = PREVIEW_SECONDS
      const audio = this.ensureAudio()
      audio.src = song.audioUrl
      try {
        await audio.play()
        this.playing = true
      } catch {
        this.stop()
        useToastStore().error('试听加载失败，请稍后再试')
        return
      }
      this.report(song)
    },

    async resume() {
      if (!this.songId || !audioEl) return
      try {
        await audioEl.play()
        this.playing = true
      } catch {
        this.stop()
      }
    },

    pause() {
      if (audioEl) audioEl.pause()
      this.playing = false
    },

    stop() {
      if (audioEl) {
        try {
          audioEl.pause()
          audioEl.removeAttribute('src')
          audioEl.load()
        } catch {
          /* ignore */
        }
      }
      this.songId = null
      this.playing = false
      this.currentTime = 0
    },

    /** 试听也计入播放记录，作为推荐的正反馈（需求中的可选优化） */
    report(song) {
      musicApi.reportPlay(song.id).catch(() => {})
      if (getToken()) {
        libraryApi.recordPlay({ songId: song.id, isCompleted: false, playDuration: 0 }).catch(() => {})
      }
    }
  }
})
