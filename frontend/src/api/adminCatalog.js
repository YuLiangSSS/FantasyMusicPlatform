import http from './http'

/**
 * SVC-02 曲库后台接口（仅管理员，后端 /api/music/admin/** 会校验角色）。
 */
export const adminCatalogApi = {
  songs: (params) => http.get('/music/admin/songs', { params }),
  song: (id) => http.get(`/music/admin/songs/${id}`),
  createSong: (data) => http.post('/music/admin/songs', data),
  updateSong: (id, data) => http.put(`/music/admin/songs/${id}`, data),
  deleteSong: (id) => http.delete(`/music/admin/songs/${id}`),

  submit: (id) => http.post(`/music/admin/songs/${id}/submit`),
  approve: (id, remark) => http.post(`/music/admin/songs/${id}/approve`, { remark }),
  reject: (id, remark) => http.post(`/music/admin/songs/${id}/reject`, { remark }),
  publish: (id) => http.post(`/music/admin/songs/${id}/publish`),
  unpublish: (id, remark) => http.post(`/music/admin/songs/${id}/unpublish`, { remark }),
  freeze: (id, reason) => http.post(`/music/admin/songs/${id}/freeze`, { remark: reason }),
  unfreeze: (id) => http.post(`/music/admin/songs/${id}/unfreeze`),
  audits: (id) => http.get(`/music/admin/songs/${id}/audits`),
  allAudits: (params) => http.get('/music/admin/audits', { params }),
  /** 歌曲 AI 自动审核记录（提交审核时生成） */
  aiAudits: (id) => http.get(`/music/admin/songs/${id}/ai-audits`),
  rebuildIndex: () => http.post('/music/admin/index/rebuild'),
  publishAlbum: (id) => http.post(`/music/admin/albums/${id}/publish`),
  unpublishAlbum: (id) => http.post(`/music/admin/albums/${id}/unpublish`),
  setTags: (id, tags) => http.put(`/music/admin/songs/${id}/tags`, { tags }),

  categories: () => http.get('/music/admin/categories'),
  createCategory: (data) => http.post('/music/admin/categories', data),
  updateCategory: (id, data) => http.put(`/music/admin/categories/${id}`, data),
  deleteCategory: (id) => http.delete(`/music/admin/categories/${id}`),

  singers: (keyword) => http.get('/music/admin/singers', { params: { keyword } }),
  createSinger: (data) => http.post('/music/admin/singers', data),
  updateSinger: (id, data) => http.put(`/music/admin/singers/${id}`, data),
  deleteSinger: (id) => http.delete(`/music/admin/singers/${id}`),
  albums: (keyword) => http.get('/music/admin/albums', { params: { keyword } }),
  createAlbum: (data) => http.post('/music/admin/albums', data),
  updateAlbum: (id, data) => http.put(`/music/admin/albums/${id}`, data),
  deleteAlbum: (id) => http.delete(`/music/admin/albums/${id}`),
  tags: () => http.get('/music/admin/tags'),
  search: (params) => http.get('/music/admin/search', { params })
}
