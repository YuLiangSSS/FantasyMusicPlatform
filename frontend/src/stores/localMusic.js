import { defineStore } from 'pinia'
import {
  deleteLocalSong,
  importLocalFiles,
  isLocalMusicSupported,
  listLocalSongs,
  objectUrlOf,
  releaseObjectUrl,
  toRuntimeSong
} from '@/utils/localMusic'

/**
 * id -> 已装饰的运行时歌曲。
 *
 * <p>blob objectURL 只在首次见到某首歌时创建，之后每次 load() 复用同一个对象：
 * 原来每次进「我的音乐」都会重新 decorate 一批新对象、每个对象再 createObjectURL，
 * 旧 URL 没人 revoke，反复进出页面时整首音频一直挂在内存里（Android WebView 上容易 OOM）。</p>
 */
const runtimeCache = new Map()

/** 给数据库记录补全运行时字段：isLocal / audioUrl（优先复用缓存，避免重复创建 objectURL） */
function decorate(record) {
  const cached = runtimeCache.get(record.id)
  if (cached) return cached
  const song = toRuntimeSong(record) || { ...record, isLocal: true, audioUrl: objectUrlOf(record) }
  runtimeCache.set(record.id, song)
  return song
}

export const useLocalMusicStore = defineStore('localMusic', {
  state: () => ({
    songs: [],
    loading: false,
    importing: false,
    /** 导入进度百分比 0-100 */
    progress: 0,
    /** 当前正在导入的文件名 */
    progressText: '',
    /** IndexedDB 是否可用 */
    supported: isLocalMusicSupported(),
    /** 本地音乐加载失败信息 */
    loadError: ''
  }),
  getters: {
    count: (s) => s.songs.length,
    totalSize: (s) => s.songs.reduce((sum, item) => sum + (Number(item.size) || 0), 0)
  },
  actions: {
    /** 从 IndexedDB 加载本地歌曲列表 */
    async load() {
      if (!this.supported) {
        this.loadError = '当前环境不支持本地音乐存储（需要浏览器支持 IndexedDB）'
        return this.songs
      }
      this.loading = true
      this.loadError = ''
      try {
        const records = await listLocalSongs()
        this.songs = records.map(decorate)
        return this.songs
      } catch (e) {
        this.loadError = e?.message || '本地音乐加载失败'
        return this.songs
      } finally {
        this.loading = false
      }
    },

    /** 导入本地音频文件；返回 { total, imported, failed } */
    async importFiles(files) {
      if (this.importing) return { total: 0, imported: [], failed: [] }
      this.importing = true
      this.progress = 0
      this.progressText = ''
      try {
        const result = await importLocalFiles(files, (p) => {
          this.progress = p.percent
          this.progressText = p.current || ''
        })
        const incoming = result.imported.map((song) => decorate(song))
        const incomingIds = new Set(incoming.map((song) => song.id))
        this.songs = [...incoming, ...this.songs.filter((song) => !incomingIds.has(song.id))]
        return result
      } finally {
        this.importing = false
        this.progress = 0
        this.progressText = ''
      }
    },

    /** 删除本地歌曲（IndexedDB 记录 + 列表） */
    async remove(id) {
      await deleteLocalSong(id)
      this.songs = this.songs.filter((song) => song.id !== id)
      // 从缓存里摘掉，下次重新导入会拿到新的 objectURL；
      // 注意：不在这里 revoke objectURL —— 播放队列与列表共享同一歌曲对象，
      // 立即释放会让队列中残留的这首歌在后续切换到时无法播放。
      runtimeCache.delete(id)
    },

    /** 释放全部 objectURL（退出/刷新前的可选清理） */
    releaseAll() {
      this.songs.forEach((song) => releaseObjectUrl(song))
      runtimeCache.clear()
      this.songs = []
    }
  }
})
