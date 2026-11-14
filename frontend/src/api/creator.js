import http from './http'

/**
 * 创作者中心（SVC-02 / 需求 2.9 CRE-01~03）。
 * 歌手就是平台用户，后端按登录态定位「我的」歌手资料，不需要传 singerId。
 */
export const creatorApi = {
  dashboard: (days = 7) => http.get('/music/creator/dashboard', { params: { days } }),
  songs: () => http.get('/music/creator/songs'),
  apply: (data) => http.post('/music/creator/apply', data),
  updateProfile: (data) => http.put('/music/creator/profile', data),
  createSong: (data) => http.post('/music/creator/songs', data),
  updateSong: (id, data) => http.put(`/music/creator/songs/${id}`, data),
  submitSong: (id) => http.post(`/music/creator/songs/${id}/submit`),
  deleteSong: (id) => http.delete(`/music/creator/songs/${id}`),
  /** 下架 / 重新上架自己的作品（SRS CRE-03） */
  offlineSong: (id) => http.post(`/music/creator/songs/${id}/offline`),
  onlineSong: (id) => http.post(`/music/creator/songs/${id}/online`),
  /** 上传歌手头像 / 主页封面 / 歌曲封面（本地图片文件），返回 { url } */
  uploadImage: (file, kind = 'avatar') => {
    const form = new FormData()
    form.append('file', file)
    form.append('kind', kind)
    return http.post('/user/uploads/image', form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  /** 上传歌曲音频（本地 MP3 / MP4 文件，≤ 50MB），返回 { url } */
  uploadAudio: (file) => {
    const form = new FormData()
    form.append('file', file)
    return http.post('/user/uploads/audio', form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  /** 上传动态视频（MP4 / WebM / MOV / M4V / OGV，≤ 200MB），返回 { url } */
  uploadVideo: (file) => {
    const form = new FormData()
    form.append('file', file)
    return http.post('/user/uploads/video', form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  }
}
