import http from './http'

export const libraryApi = {
  toggleFavorite: (songId) => http.post(`/library/favorites/${songId}/toggle`),
  favorite: (songId) => http.post(`/library/favorites/${songId}`),
  unfavorite: (songId) => http.delete(`/library/favorites/${songId}`),
  favoriteList: (params) => http.get('/library/favorites', { params }),
  favoriteIds: () => http.get('/library/favorites/ids'),

  playlists: () => http.get('/library/playlists'),
  createPlaylist: (data) => http.post('/library/playlists', data),
  updatePlaylist: (id, data) => http.put(`/library/playlists/${id}`, data),
  deletePlaylist: (id) => http.delete(`/library/playlists/${id}`),
  playlistDetail: (id) => http.get(`/library/playlists/${id}`),
  playlistSongs: (id) => http.get(`/library/playlists/${id}/songs`),
  addSongs: (id, songIds) => http.post(`/library/playlists/${id}/songs`, { songIds }),
  removeSong: (id, songId) => http.delete(`/library/playlists/${id}/songs/${songId}`),

  stats: () => http.get('/library/stats'),
  recordPlay: (data) => http.post('/library/history', data),
  recentPlays: (limit = 20) => http.get('/library/history/recent', { params: { limit } }),

  guessLike: (params) => http.get('/library/recommend/guess', { params }),
  dislike: (songId) => http.post(`/library/dislikes/${songId}`),
  undoDislike: (songId) => http.delete(`/library/dislikes/${songId}`),
  dislikeIds: () => http.get('/library/dislikes/ids')
}
