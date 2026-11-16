import http from './http'

/**
 * 关注 / 好友 / 私信
 * 互相关注即好友；好友私信无限制，非好友只能发一条、等对方回复后再发
 */
export const socialApi = {
  summary: () => http.get('/user/social/summary'),
  friends: () => http.get('/user/social/friends'),
  following: () => http.get('/user/social/following'),
  followers: () => http.get('/user/social/followers'),
  /** 某个用户的关注 / 粉丝列表（主页点「关注」「粉丝」数字查看，userId 可以是自己） */
  followingOf: (userId) => http.get(`/user/social/users/${userId}/following`),
  followersOf: (userId) => http.get(`/user/social/users/${userId}/followers`),
  relation: (targetId) => http.get(`/user/social/relation/${targetId}`),
  /** 他人主页信息：关注/粉丝/好友数 + 与我的关系（评论区点昵称查看主页） */
  stats: (targetId) => http.get(`/user/social/stats/${targetId}`),
  /** 搜人：keyword 可以是 8 位用户 ID，也可以是用户名 / 昵称 */
  search: (keyword) => http.get('/user/social/search', { params: { keyword } }),
  follow: (targetId) => http.post(`/user/social/follow/${targetId}`),
  unfollow: (targetId) => http.delete(`/user/social/follow/${targetId}`),
  conversations: () => http.get('/user/social/conversations'),
  /** 私信会话（SVC-08 会话表）：最后一条消息、未读数、置顶、免打扰 */
  sessions: () => http.get('/user/social/conversations'),
  pinSession: (peerId, pinned = true) =>
    http.post(`/user/social/sessions/${peerId}/pin`, null, { params: { pinned } }),
  muteSession: (peerId, muted = true) =>
    http.post(`/user/social/sessions/${peerId}/mute`, null, { params: { muted } }),
  messages: (peerId) => http.get(`/user/social/messages/${peerId}`),
  send: (toId, content, type = 'TEXT') => http.post('/user/social/messages', { toId, content, type }),
  markRead: (peerId) => http.post(`/user/social/messages/${peerId}/read`),
  unread: () => http.get('/user/social/unread')
}

export default socialApi
