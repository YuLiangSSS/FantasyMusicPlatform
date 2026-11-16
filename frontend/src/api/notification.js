import http from './http'

/**
 * 消息通知中心
 * 后端：fantasy-library-service /api/library/notifications
 */
export const notificationApi = {
  /** 未读数量：{ total, interact, system } */
  unreadCount: () => http.get('/library/notifications/unread-count'),
  /** 分页消息列表：params { category?, page, size } */
  list: (params) => http.get('/library/notifications', { params }),
  /** 标记单条已读 */
  markRead: (id) => http.post(`/library/notifications/${id}/read`),
  /** 全部标记已读：params { category? } */
  markAllRead: (params) => http.post('/library/notifications/read-all', null, { params }),
  /** 删除一条消息（逻辑删除） */
  remove: (id) => http.delete(`/library/notifications/${id}`),
  /** 撤回一条消息（发送者 2 分钟内可撤回） */
  recall: (id) => http.post(`/library/notifications/${id}/recall`),
  /** 有效期内的平台公告（按当前登录用户收件箱） */
  announcements: () => http.get('/library/notifications/announcements'),
  /** 首页展示用：当前生效中的平台公告（公开，未登录也可查看） */
  activeNotices: () => http.get('/library/notices/active'),
  /** 管理员发布公告：{ title, content, expireDays } */
  publishAnnouncement: (data) => http.post('/library/notifications/announcements', data),
  /** 管理员公告管理（SRS ADM-04）：草稿 / 编辑 / 发布 / 删除 */
  adminNotices: (params) => http.get('/library/notifications/admin/notices', { params }),
  createNotice: (data) => http.post('/library/notifications/admin/notices', data),
  updateNotice: (id, data) => http.put(`/library/notifications/admin/notices/${id}`, data),
  publishNotice: (id) => http.post(`/library/notifications/admin/notices/${id}/publish`),
  revokeNotice: (id) => http.post(`/library/notifications/admin/notices/${id}/revoke`),
  deleteNotice: (id) => http.delete(`/library/notifications/admin/notices/${id}`)
}

export default notificationApi
