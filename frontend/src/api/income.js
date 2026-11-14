import http from './http'

/**
 * 创作者收益与提现（SRS SET-02 / SET-03）。
 * 歌手身份由登录态推导，不需要传 singerId。
 */
export const incomeApi = {
  summary: () => http.get('/music/creator/income/summary'),
  list: (params) => http.get('/music/creator/income', { params }),
  withdraw: (data) => http.post('/music/creator/withdraw', data),
  withdrawals: (params) => http.get('/music/creator/withdrawals', { params }),
  // 管理员
  runSettlement: (month) => http.post('/music/admin/settlement/run', null, { params: { month } }),
  settlementPreview: (month) => http.get('/music/admin/settlement/preview', { params: { month } }),
  shareRules: () => http.get('/music/admin/share-rules'),
  updateShareRule: (ruleType, data) => http.put(`/music/admin/share-rules/${ruleType}`, data),
  adminWithdrawals: (params) => http.get('/music/admin/withdrawals', { params }),
  handle: (id, data) => http.post(`/music/admin/withdrawals/${id}/handle`, data)
}
