import http from './http'

/** 后台广告投放（SRS ADM-05） */
export const adminAdApi = {
  list: (params) => http.get('/music/admin/ads', { params }),
  create: (data) => http.post('/music/admin/ads', data),
  update: (id, data) => http.put(`/music/admin/ads/${id}`, data),
  remove: (id) => http.delete(`/music/admin/ads/${id}`),
  toggle: (id, status) => http.post(`/music/admin/ads/${id}/status`, null, { params: { status } })
}
