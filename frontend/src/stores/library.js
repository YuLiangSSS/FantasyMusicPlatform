import { defineStore } from 'pinia'
import { libraryApi } from '@/api/library'
import { useToastStore } from './toast'

export const useLibraryStore = defineStore('library', {
  state: () => ({
    favoriteIds: [],
    playlists: [],
    favoritePlaylists: [],
    stats: { favoriteCount: 0, playlistCount: 0, playlistSongCount: 0 },
    loaded: false
  }),
  getters: {
    isFavorite: (s) => (songId) => s.favoriteIds.includes(Number(songId))
  },
  actions: {
    async loadAll(force = false) {
      if (this.loaded && !force) return
      await Promise.all([this.loadFavorites(), this.loadPlaylists(), this.loadStats()])
      this.loaded = true
    },
    async loadFavorites() {
      try {
        const ids = await libraryApi.favoriteIds()
        this.favoriteIds = (ids || []).map(Number)
      } catch {
        this.favoriteIds = []
      }
    },
    async loadPlaylists() {
      try {
        this.playlists = (await libraryApi.playlists()) || []
      } catch {
        this.playlists = []
      }
    },
    async loadStats() {
      try {
        const stats = await libraryApi.stats()
        if (stats) this.stats = stats
      } catch {
        /* ignore */
      }
    },
    async toggleFavorite(song) {
      const toast = useToastStore()
      const data = await libraryApi.toggleFavorite(song.id)
      const id = Number(song.id)
      if (data.favorited) {
        if (!this.favoriteIds.includes(id)) this.favoriteIds.push(id)
        toast.success('已收藏到「我喜欢的音乐」')
      } else {
        this.favoriteIds = this.favoriteIds.filter((item) => item !== id)
        toast.info('已取消收藏')
      }
      this.stats.favoriteCount = this.favoriteIds.length
      return data.favorited
    },
    async createPlaylist(payload) {
      const playlist = await libraryApi.createPlaylist(payload)
      await this.loadPlaylists()
      return playlist
    },
    async addSongsToPlaylist(playlistId, songIds) {
      const result = await libraryApi.addSongs(playlistId, songIds)
      await this.loadPlaylists()
      return result
    },
    // ---------------------------------------------------------------- SVC-04 歌单收藏
    async loadFavoritePlaylists() {
      try {
        this.favoritePlaylists = (await libraryApi.favoritePlaylists()) || []
      } catch {
        this.favoritePlaylists = []
      }
      return this.favoritePlaylists
    },
    async togglePlaylistFavorite(playlistId, favorited) {
      const toast = useToastStore()
      const data = favorited
        ? await libraryApi.unfavoritePlaylist(playlistId)
        : await libraryApi.favoritePlaylist(playlistId)
      await this.loadFavoritePlaylists()
      if (data.favorited) {
        toast.success('已收藏歌单')
      } else {
        toast.info('已取消收藏')
      }
      return data
    },
    reset() {
      this.favoriteIds = []
      this.playlists = []
      this.favoritePlaylists = []
      this.stats = { favoriteCount: 0, playlistCount: 0, playlistSongCount: 0 }
      this.loaded = false
    }
  }
})
