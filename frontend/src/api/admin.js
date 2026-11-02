import http from './http'

/**
 * 运营管理后台通用接口
 */
export const adminApi = {
  /** 审计日志分页（SVC-01 后台操作留痕）：params { action?, page, size } */
  auditLogs: (params) => http.get('/user/admin/audit-logs', { params })
}

export default adminApi
