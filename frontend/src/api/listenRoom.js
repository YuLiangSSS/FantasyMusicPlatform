import http from './http'

/**
 * 一起听歌房间
 *
 * 房主创建房间 → 拿到 6 位房间号 → 邀请好友（好友收到站内通知）
 * 成员每 2.5 秒轮询 state，房主每 5 秒 sync 一次播放进度
 */
export const listenRoomApi = {
  /** 我当前所在的房间（不在任何房间时返回 undefined） */
  current: () => http.get('/user/listen-room/current'),
  /** 我的固定房间号（第一次开房时分配，以后一直用这个号；没开过房时返回 undefined） */
  mine: () => http.get('/user/listen-room/mine'),
  create: (title, songId) => http.post('/user/listen-room', { title, songId }),
  /** 房主改房间名（房间号不变） */
  rename: (roomNo, title) => http.post(`/user/listen-room/${roomNo}/title`, { title }),
  join: (roomNo) => http.post(`/user/listen-room/${roomNo}/join`),
  bindPlaylist: (roomNo, playlistId, title, songIds) => http.post(`/user/listen-room/${roomNo}/playlist`, { playlistId, title, songIds }),
  nextPlaylistSong: (roomNo) => http.post(`/user/listen-room/${roomNo}/playlist/next`),
  unbindPlaylist: (roomNo) => http.delete(`/user/listen-room/${roomNo}/playlist`),
  state: (roomNo, sinceEventId) =>
    http.get(`/user/listen-room/${roomNo}/state`, { params: sinceEventId ? { sinceEventId } : {} }),
  leave: (roomNo) => http.delete(`/user/listen-room/${roomNo}/members`),
  close: (roomNo) => http.post(`/user/listen-room/${roomNo}/close`),
  changeSong: (roomNo, songId, songTitle) =>
    http.post(`/user/listen-room/${roomNo}/song`, { songId, songTitle }),
  sync: (roomNo, payload) => http.post(`/user/listen-room/${roomNo}/sync`, payload),
  invite: (roomNo, targetId) => http.post(`/user/listen-room/${roomNo}/invite/${targetId}`),
  /** 房间列表（发现房间，可直接加入） */
  rooms: (limit = 20) => http.get('/user/listen-room/rooms', { params: { limit } }),
  /** 房主踢人 */
  kick: (roomNo, userId) => http.delete(`/user/listen-room/${roomNo}/members/${userId}`),
  /** 房主转让 */
  transfer: (roomNo, userId) => http.post(`/user/listen-room/${roomNo}/transfer/${userId}`),
  /** 房主调整人数上限 */
  config: (roomNo, memberLimit) => http.post(`/user/listen-room/${roomNo}/config`, { memberLimit }),
  /** 发弹幕（房间里所有人都能看到） */
  danmaku: (roomNo, text) => http.post(`/user/listen-room/${roomNo}/danmaku`, { text })
}

export default listenRoomApi
