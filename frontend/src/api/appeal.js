import http from './http'

/**
 * 封禁申诉系统
 * 后端：fantasy-user-service
 *   用户侧 /api/user/appeals（ban-info / evidence / submit / mine）
 *   管理员 /api/user/appeals/admin（分页 / 待办数 / 处理）、/api/user/admin（封禁 / 解封）
 */
export const appealApi = {
  /** 当前账号封禁信息 */
  banInfo: () => http.get('/user/appeals/ban-info'),
  /** 上传申诉凭证图片，返回 { url } */
  uploadEvidence: (file) => {
    const form = new FormData()
    form.append('file', file)
    return http.post('/user/appeals/evidence', form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  /** 提交申诉 */
  submit: (data) => http.post('/user/appeals/submit', data),
  /** 我的申诉记录 */
  mine: () => http.get('/user/appeals/mine'),

  /** 管理员分页查看申诉 */
  adminPage: (params) => http.get('/user/appeals/admin', { params }),
  /** 管理后台分页查询用户：params { keyword?, status?, page, size } */
  adminUsers: (params) => http.get('/user/admin/users', { params }),
  /** 待处理申诉数量 */
  pendingCount: () => http.get('/user/appeals/admin/pending-count'),
  /** 处理申诉 { approve, rejectReason } */
  handle: (id, data) => http.post(`/user/appeals/${id}/handle`, data),
  /** 封禁用户 { userId, days, reason } */
  ban: (data) => http.post('/user/admin/ban', data),
  /** 解封用户 */
  unban: (userId) => http.post(`/user/admin/${userId}/unban`),
  /** 某用户的封禁/解封记录 */
  banRecords: (userId) => http.get(`/user/admin/${userId}/ban-records`)
}

export default appealApi
