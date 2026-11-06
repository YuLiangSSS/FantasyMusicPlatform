import http from './http'

/**
 * 内容举报接口（SRS SOC-05 提交举报 / ADM-06 举报处理）。
 * targetType：SONG 歌曲 / COMMENT 评论 / USER 用户。
 */
export const reportApi = {
  submit: (data) => http.post('/library/reports', data),
  mine: (params) => http.get('/library/reports/mine', { params }),
  adminPage: (params) => http.get('/library/reports/admin', { params }),
  pendingCount: () => http.get('/library/reports/admin/pending-count'),
  handle: (id, data) => http.post(`/library/reports/admin/${id}/handle`, data)
}

/** 举报原因选项（与后端 ReportServiceImpl 保持一致） */
export const REPORT_REASONS = [
  { value: 'INFRINGE', label: '侵权 / 版权问题' },
  { value: 'PORN', label: '色情低俗' },
  { value: 'ABUSE', label: '辱骂攻击' },
  { value: 'SPAM', label: '垃圾广告' },
  { value: 'ILLEGAL', label: '违法违规' },
  { value: 'OTHER', label: '其他' }
]
