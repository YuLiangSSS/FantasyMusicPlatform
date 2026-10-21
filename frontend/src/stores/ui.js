import { defineStore } from 'pinia'

export const useUiStore = defineStore('ui', {
  state: () => ({
    addSong: null,
    searchKeyword: ''
  }),
  actions: {
    openAddToPlaylist(song) {
      this.addSong = song
    },
    closeAddToPlaylist() {
      this.addSong = null
    }
  }
})
