import http from './http'

export const libraryApi = {
  toggleFavorite: (songId, sourceScene) =>
    http.post(`/library/favorites/${songId}/toggle`, null, { params: sourceScene ? { sourceScene } : {} }),
  favorite: (songId, sourceScene) =>
    http.post(`/library/favorites/${songId}`, null, { params: sourceScene ? { sourceScene } : {} }),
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
  /** 批量导入歌曲（PL-04）：粘贴逗号/换行分隔的歌曲 ID */
  importPlaylistSongs: (id, text) => http.post(`/library/playlists/${id}/import`, { text }),
  // SVC-04：歌单收藏 + 歌单内排序
  favoritePlaylist: (id) => http.post(`/library/playlists/${id}/favorite`),
  unfavoritePlaylist: (id) => http.delete(`/library/playlists/${id}/favorite`),
  playlistFavoriteState: (id) => http.get(`/library/playlists/${id}/favorite`),
  favoritePlaylists: () => http.get('/library/playlists/favorites'),
  reorderPlaylistSongs: (id, songIds) => http.put(`/library/playlists/${id}/songs/order`, { songIds }),
  /** 公开歌单发现 + 歌单播放数上报 */
  publicPlaylists: (params) => http.get('/library/playlists/public', { params }),
  recordPlaylistPlay: (id) => http.post(`/library/playlists/${id}/play`),

  stats: () => http.get('/library/stats'),
  recordPlay: (data) => http.post('/library/history', data),
  recentPlays: (limit = 20) => http.get('/library/history/recent', { params: { limit } }),
  /** 播放历史管理（PLAY-06）：分页 + 时间范围 + 是否听完筛选 */
  getHistory: (params) => http.get('/library/history', { params }),
  deleteHistory: (id) => http.delete(`/library/history/${id}`),
  clearHistory: () => http.delete('/library/history'),

  /** 播放进度持久化（SVC-03）：保存/最近一条/指定歌曲 */
  saveProgress: (data) => http.put('/library/progress', data),
  latestProgress: () => http.get('/library/progress'),
  songProgress: (songId) => http.get(`/library/progress/${songId}`),

  /** 下载记录与离线有效期（SVC-03） */
  downloads: () => http.get('/library/downloads'),
  download: (songId, quality = 'STANDARD') => http.post(`/library/downloads/${songId}`, null, { params: { quality } }),
  removeDownload: (songId) => http.delete(`/library/downloads/${songId}`),

  guessLike: (params) => http.get('/library/recommend/guess', { params }),
  // SVC-10：推荐效果回写 / 偏好 / 往期周报
  exposeRecommend: (data) => http.post('/library/recommend/exposure', data),
  clickRecommend: (data) => http.post('/library/recommend/click', data),
  recommendStats: (params) => http.get('/library/recommend/stats', { params }),
  myPreference: () => http.get('/library/recommend/preference'),
  weeklyReportHistory: (params) => http.get('/library/report/history', { params }),
  dislike: (songId) => http.post(`/library/dislikes/${songId}`),
  undoDislike: (songId) => http.delete(`/library/dislikes/${songId}`),
  dislikeIds: () => http.get('/library/dislikes/ids'),
  /** 屏蔽列表（PL-02）：被屏蔽歌曲 + 恢复入口 */
  blockedDislikes: () => http.get('/library/dislikes/blocked')
}
