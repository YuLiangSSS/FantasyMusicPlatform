import http from './http'

/**
 * VIP 会员 / 模拟支付相关接口
 * 契约见 logs/_spec/feature_spec.md 第 1.1 节（网关前缀 /api 由 http 实例统一拼接）
 */
export const vipApi = {
  /** 套餐列表 */
  plans: () => http.get('/user/vip/plans'),
  /** 当前用户 VIP 状态 */
  status: () => http.get('/user/vip/status'),
  /** 创建订单（PENDING） */
  createOrder: (planId) => http.post('/user/vip/orders', { planId }),
  /** 模拟支付（MOCK） */
  payOrder: (orderId) => http.post(`/user/vip/orders/${orderId}/pay`),
  /** 最近订单 */
  orders: (limit = 5) => http.get('/user/vip/orders', { params: { limit } }),
  /** 内测：免费续费 N 天（仅 TESTER） */
  testRenew: (days) => http.post('/user/vip/test/renew', { days }),
  /** 内测：模拟 VIP 过期（仅 TESTER） */
  testExpire: () => http.post('/user/vip/test/expire')
}

export default vipApi
