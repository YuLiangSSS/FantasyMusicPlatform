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
  create: (title, songId) => http.post('/user/listen-room', { title, songId }),
  join: (roomNo) => http.post(`/user/listen-room/${roomNo}/join`),
  state: (roomNo, sinceEventId) =>
    http.get(`/user/listen-room/${roomNo}/state`, { params: sinceEventId ? { sinceEventId } : {} }),
  leave: (roomNo) => http.delete(`/user/listen-room/${roomNo}/members`),
  close: (roomNo) => http.post(`/user/listen-room/${roomNo}/close`),
  changeSong: (roomNo, songId, songTitle) =>
    http.post(`/user/listen-room/${roomNo}/song`, { songId, songTitle }),
  sync: (roomNo, payload) => http.post(`/user/listen-room/${roomNo}/sync`, payload),
  invite: (roomNo, targetId) => http.post(`/user/listen-room/${roomNo}/invite/${targetId}`)
}

export default listenRoomApi
