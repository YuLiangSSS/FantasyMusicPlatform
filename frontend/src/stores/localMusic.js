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

/** 给数据库记录补全运行时字段：isLocal / audioUrl */
function decorate(record) {
  return toRuntimeSong(record) || { ...record, isLocal: true, audioUrl: objectUrlOf(record) }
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
      // 注意：不在这里 revoke objectURL。播放队列与列表共享同一歌曲对象，
      // 立即释放会让队列中残留的这首歌在后续切换到时无法播放；
      // blob URL 会在页面卸载时由浏览器统一回收（releaseAll 保留作显式清理）。
    },

    /** 释放全部 objectURL（退出/刷新前的可选清理） */
    releaseAll() {
      this.songs.forEach((song) => releaseObjectUrl(song))
      this.songs = []
    }
  }
})
