import http from './http'

export const authApi = {
  register: (data) => http.post('/auth/register', data),
  login: (data) => http.post('/auth/login', data),
  logout: () => http.post('/auth/logout'),
  forgotPassword: (data) => http.post('/auth/password/forgot', data),
  sendSmsCode: (data) => http.post('/auth/sms/send', data),
  smsLogin: (data) => http.post('/auth/sms/login', data),
  smsRegister: (data) => http.post('/auth/sms/register', data),
  sendEmailCode: (data) => http.post('/auth/email/send', data),
  emailLogin: (data) => http.post('/auth/email/login', data),
  emailRegister: (data) => http.post('/auth/email/register', data)
}

export const userApi = {
  me: () => http.get('/user/me'),
  profile: (id) => http.get(`/user/profile/${id}`),
  updateProfile: (data) => http.put('/user/profile', data),
  changePassword: (data) => http.put('/user/password', data),
  sendBindCode: (data) => http.post('/user/security/code', data),
  bindContact: (data) => http.put('/user/security/bind', data),
  notificationSettings: () => http.get('/user/settings/notifications'),
  updateNotificationSettings: (data) => http.put('/user/settings/notifications', data),
  /** 每日签到：状态（含本月日历）/ 今日签到（奖励星币直接入钱包）/ 月度签到记录 */
  signinStatus: () => http.get('/user/signin/status'),
  signIn: () => http.post('/user/signin'),
  signinRecords: (params) => http.get('/user/signin/records', { params }),
  uploadAvatar: (file) => {
    const form = new FormData()
    form.append('file', file)
    return http.post('/user/avatar', form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  }
}
