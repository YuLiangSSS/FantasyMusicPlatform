import http from './http'

/**
 * 通用图片上传（本机文件，≤5MB，jpg / png / webp / gif）。
 *
 * @param {File} file 用户选择的图片文件
 * @param {string} kind 用途：avatar / cover / chat / moment / admin-avatar / admin-cover / admin-ad
 * @returns {Promise<{url: string}>} 后端返回的可直接展示的图片地址
 */
export function uploadImage(file, kind = 'cover', onProgress) {
  const form = new FormData()
  form.append('file', file)
  form.append('kind', kind)
  return http.post('/user/uploads/image', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
    onUploadProgress: (event) => {
      if (onProgress && event.total) {
        onProgress(Math.min(100, Math.round((event.loaded * 100) / event.total)))
      }
    }
  })
}

/**
 * 视频上传（本机文件，≤200MB，MP4 / WebM / MOV / M4V / OGV）。
 *
 * @param {File} file 视频文件
 * @param {string} kind moment（动态视频）/ admin-ad（后台广告视频）
 * @param {(percent:number)=>void} onProgress 上传进度回调（0~100）
 */
export function uploadVideo(file, kind = 'moment', onProgress) {
  const form = new FormData()
  form.append('file', file)
  form.append('kind', kind)
  return http.post('/user/uploads/video', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
    onUploadProgress: (event) => {
      if (onProgress && event.total) {
        onProgress(Math.min(100, Math.round((event.loaded * 100) / event.total)))
      }
    }
  })
}
