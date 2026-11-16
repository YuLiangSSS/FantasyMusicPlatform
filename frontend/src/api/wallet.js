import http from './http'

/**
 * 星币钱包（平台代币，1 元 = 100 星币）
 */
export const walletApi = {
  /** 总览：余额 + 最近流水 + 最近订单 */
  overview: () => http.get('/user/wallet'),
  /** 流水 */
  transactions: (limit = 10) => http.get('/user/wallet/transactions', { params: { limit } }),
  /**
   * 充值：创建充值单并立即发起支付
   * @param {number} coins 星币数量（1 元 = 100 星币）
   * @param {'ALIPAY'|'WXPAY'|'MOCK'} method 支付宝扫码 / 微信扫码（Native）/ 模拟
   */
  recharge: (coins, method = 'ALIPAY') => http.post('/user/wallet/recharge', { coins, method }),
  /** 当前生效的充值赠送活动（SRS VIP-01） */
  rechargePromotions: () => http.get('/user/wallet/recharge/promotions'),
  /** 继续支付未完成的充值单 */
  payRecharge: (orderId, method = 'ALIPAY') =>
    http.post(`/user/wallet/recharge/${orderId}/pay`, null, { params: { method } }),
  /** 取消一笔未支付的充值单 */
  cancelRecharge: (orderId) => http.post(`/user/wallet/recharge/${orderId}/cancel`),
  /** 沙箱演示支付（仅支付宝沙箱环境可用） */
  sandboxSettle: (orderId) => http.post(`/user/wallet/recharge/${orderId}/sandbox-settle`),
  /** 扫码后轮询：微信单由后端主动查单补单，付完钱立即到账 */
  rechargeStatus: (orderId) => http.get(`/user/wallet/recharge/${orderId}/status`),
  /** 我的充值订单（含退款状态 refundable） */
  rechargeOrders: (params) => http.get('/user/wallet/recharge/orders', { params }),
  /** 申请退款（7 天内、星币未消费的已支付充值单） */
  refund: (orderId, reason) => http.post(`/user/wallet/recharge/${orderId}/refund`, { reason }),
  /** 我的退款记录 */
  refunds: () => http.get('/user/wallet/refunds'),
  /** 提现申请（SRS 2.12：从签到收益账户扣减，充值星币不可提现） */
  withdraw: (coins, channel = 'ALIPAY') => http.post('/user/wallet/withdraw', { coins, channel }),

  /** 签到收益账户（与星币钱包分离）：余额 / 累计获得 / 最近流水 */
  rewardAccount: () => http.get('/user/reward-account'),
  rewardTransactions: (limit = 10) => http.get('/user/reward-account/transactions', { params: { limit } }),

  /** 收款账户绑定（SVC-01）：列表 / 绑定 / 解绑，账号脱敏展示 */
  payoutAccounts: () => http.get('/user/payout-accounts'),
  bindPayoutAccount: (data) => http.post('/user/payout-accounts', data),
  removePayoutAccount: (id) => http.delete(`/user/payout-accounts/${id}`)
}

export default walletApi
