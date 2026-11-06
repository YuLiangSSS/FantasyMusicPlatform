import http from './http'

/** 歌手动态（SRS CRE-05）：公开 feed 与创作者管理 */
export const momentApi = {
  feed: (params) => http.get('/music/moments', { params }),
  bySinger: (params) => http.get('/music/moments/by-singer', { params }),
  mine: (params) => http.get('/music/creator/moments', { params }),
  publish: (data) => http.post('/music/creator/moments', data),
  remove: (id) => http.delete(`/music/creator/moments/${id}`)
}

/** 推广委托（SRS CRE-06） */
export const promotionApi = {
  mine: (params) => http.get('/music/creator/promotions', { params }),
  create: (data) => http.post('/music/creator/promotions', data),
  summary: () => http.get('/music/creator/content/summary'),
  // 管理员
  adminList: (params) => http.get('/music/admin/promotions', { params }),
  handle: (id, data) => http.post(`/music/admin/promotions/${id}/handle`, data)
}
