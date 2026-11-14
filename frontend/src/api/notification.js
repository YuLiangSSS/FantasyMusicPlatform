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
  /** 有效期内的平台公告 */
  announcements: () => http.get('/library/notifications/announcements'),
  /** 管理员发布公告：{ title, content, expireDays } */
  publishAnnouncement: (data) => http.post('/library/notifications/announcements', data)
}

export default notificationApi
