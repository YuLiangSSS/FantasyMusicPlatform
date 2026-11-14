import http from './http'

/**
 * 通用图片上传（本机文件，≤5MB，jpg / png / webp / gif）。
 *
 * @param {File} file 用户选择的图片文件
 * @param {string} kind 用途：avatar / cover / chat / moment / admin-avatar / admin-cover / admin-ad
 * @returns {Promise<{url: string}>} 后端返回的可直接展示的图片地址
 */
export function uploadImage(file, kind = 'cover') {
  const form = new FormData()
  form.append('file', file)
  form.append('kind', kind)
  return http.post('/user/uploads/image', form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}
