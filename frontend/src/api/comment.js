import http from './http'

/**
 * 歌曲论坛 / 评论区接口
 * 后端前缀：/api/library/comments（需登录）
 */
export const commentApi = {
  /** 分页查询歌曲评论：{ songId, page, size, sort: 'hot' | 'latest' } */
  list: (params) => http.get('/library/comments', { params }),
  /** 发表评论 / 回复：{ songId, content, rootId, replyToUserId } */
  create: (data) => http.post('/library/comments', data),
  /** 点赞 / 取消点赞（切换），返回 { liked, likeCount } */
  like: (id) => http.post(`/library/comments/${id}/like`),
  /** 删除评论（仅本人或管理员） */
  remove: (id) => http.delete(`/library/comments/${id}`),
  /** 热门讨论歌曲列表：[{ song, commentCount }] */
  hotSongs: (limit = 10) => http.get('/library/comments/hot-songs', { params: { limit } }),
  /** 某用户最近发表的乐评（用户主页时间轴用） */
  userComments: (userId, limit = 20) =>
    http.get(`/library/comments/user/${userId}`, { params: { limit } })
}

export default commentApi
