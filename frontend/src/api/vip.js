import http from './http'

/**
 * VIP 会员 / 模拟支付相关接口
 * 契约见 logs/_spec/feature_spec.md 第 1.1 节（网关前缀 /api 由 http 实例统一拼接）
 */
export const vipApi = {
  /** 套餐列表 */
  plans: () => http.get('/user/vip/plans'),
  /** 亲密关系共享会员（SRS VIP-02） */
  shareStatus: () => http.get('/user/vip/share'),
  shareInvite: () => http.post('/user/vip/share/invite'),
  shareAccept: (code) => http.post('/user/vip/share/accept', { code }),
  shareRevoke: (id) => http.post(`/user/vip/share/${id}/revoke`),
  /** 后台：套餐上下架 */
  adminPlans: () => http.get('/user/admin/vip/plans'),
  adminTogglePlan: (id, enabled) => http.post(`/user/admin/vip/plans/${id}/toggle`, null, { params: { enabled } }),
  /** 后台：充值赠送活动 */
  adminPromotions: () => http.get('/user/admin/recharge-promotions'),
  savePromotion: (data) => http.post('/user/admin/recharge-promotions', data),
  togglePromotion: (id, enabled) => http.post(`/user/admin/recharge-promotions/${id}/toggle`, null, { params: { enabled } }),
  deletePromotion: (id) => http.delete(`/user/admin/recharge-promotions/${id}`),
  /** 当前用户 VIP 状态 */
  status: () => http.get('/user/vip/status'),
  /** 创建订单（PENDING） */
  createOrder: (planId) => http.post('/user/vip/orders', { planId }),
  /**
   * 发起支付。
   * @param {number} orderId 订单 id
   * @param {'MOCK'|'ALIPAY'|'WXPAY'} method 支付通道，默认 MOCK（演示用）
   *        ALIPAY 时返回体里带 payUrl，前端打开支付宝收银台后轮询订单状态；
   *        WXPAY 需要商户号，未配置时后端返回 4007。
   */
  payOrder: (orderId, method = 'MOCK') =>
    http.post(`/user/vip/orders/${orderId}/pay`, null, { params: { method } }),
  /** 最近订单 */
  orders: (limit = 5) => http.get('/user/vip/orders', { params: { limit } }),
  /** 取消未支付订单（仅 PENDING、仅本人） */
  cancelOrder: (orderId) => http.post(`/user/vip/orders/${orderId}/cancel`),
  /** 内测：免费续费 N 天（仅 TESTER） */
  testRenew: (days) => http.post('/user/vip/test/renew', { days }),
  /** 内测：模拟 VIP 过期（仅 TESTER） */
  testExpire: () => http.post('/user/vip/test/expire')
}

export default vipApi
