import http from './http'

export const musicApi = {
  home: () => http.get('/music/home'),
  songs: (params) => http.get('/music/songs', { params }),
  song: (id) => http.get(`/music/songs/${id}`),
  batch: (ids) => http.post('/music/songs/batch', { ids }),
  lyric: (id) => http.get(`/music/songs/${id}/lyric`),
  related: (id, limit = 8) => http.get(`/music/songs/${id}/related`, { params: { limit } }),
  reportPlay: (id) => http.post(`/music/songs/${id}/play`),
  /** 试听凭证签发（PLAY-03）：每日 5 次，返回 { previewLimit, ticket, remaining } */
  preview: (id) => http.post(`/music/songs/${id}/preview`),
  /** 播放流水上报（PLAY-02）：playedSeconds 为本次实际播放秒数，preview 标记是否试听 */
  reportPlayRecord: (id, playedSeconds, preview = false) =>
    http.post(`/music/songs/${id}/play-record`, null, {
      params: { playedSeconds: Math.round(Number(playedSeconds) || 0), preview: Boolean(preview) }
    }),
  hot: (limit = 12) => http.get('/music/recommend/hot', { params: { limit } }),
  newSongs: (limit = 12) => http.get('/music/recommend/new', { params: { limit } }),
  /** 检索（PLAY-01）：支持 language / songLevel / sortType 可选筛选 */
  search: (params) => http.get('/music/search', { params }),
  hotKeywords: () => http.get('/music/search/hot-keywords'),
  suggest: (keyword) => http.get('/music/search/suggest', { params: { keyword } }),
  artists: (params) => http.get('/music/artists', { params }),
  artist: (id) => http.get(`/music/artists/${id}`),
  /** 关注 / 取关歌手（需登录），返回 { following, followerCount } */
  followArtist: (id) => http.post(`/music/artists/${id}/follow`),
  unfollowArtist: (id) => http.delete(`/music/artists/${id}/follow`),
  /** 关注的歌手列表（按关注时间倒序）；userId 不传就是当前登录用户 */
  followingArtists: (userId) => http.get('/music/artists/following', { params: userId ? { userId } : {} }),
  album: (id) => http.get(`/music/albums/${id}`),
  genres: () => http.get('/music/genres'),
  /** 收费单曲购买（SRS VIP-03） */
  purchase: (songId) => http.post(`/music/purchase/${songId}`),
  purchasedIds: (ids) => http.get('/music/purchase/owned', { params: { ids: ids.join(',') } }),
  purchaseMine: () => http.get('/music/purchase/mine'),
  /** 打赏歌手（SRS SET-01） */
  tip: (data) => http.post('/music/tips', data),
  tipSummary: (singerId) => http.get('/music/tips/summary', { params: { singerId } }),
  /** 打赏礼物目录（SRS SET-01） */
  gifts: () => http.get('/music/gifts'),
  /** 送礼播报（公开）：最近打赏 + 感谢回复，可按歌手过滤 */
  giftFeed: (params) => http.get('/music/gifts/feed', { params }),
  /** 回复感谢（只有歌手本人可用，1~500 字） */
  replyTip: (id, content) => http.post(`/music/tips/${id}/reply`, { content }),
  /** 看广告免费听（SRS VIP-05） */
  nextAd: () => http.get('/music/ads/next'),
  /** 首页展示用：当前可投放的广告列表（公开，未登录也可查看） */
  adList: () => http.get('/music/ads/list'),
  unlockByAd: (data) => http.post('/music/ads/unlock', data),
  /** 中途退出广告上报（未满15秒只记尝试，满15秒计有效播放） */
  exitAd: (data) => http.post('/music/ads/exit', data),
  /** 广告点击上报（CTR 统计） */
  clickAd: (data) => http.post('/music/ads/click', data),
  adUnlockInfo: (songId) => http.get('/music/ads/unlocked', { params: { songId } }),
  /** 用户主页：音乐人资料 + 已发布作品 + 歌手动态 */
  userActivities: (userId) => http.get(`/music/users/${userId}/activities`)
}
