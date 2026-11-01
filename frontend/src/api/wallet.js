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
   * @param {'ALIPAY'|'MOCK'} method 当前微信通道未配置
   */
  recharge: (coins, method = 'ALIPAY') => http.post('/user/wallet/recharge', { coins, method }),
  /** 继续支付未完成的充值单 */
  payRecharge: (orderId, method = 'ALIPAY') =>
    http.post(`/user/wallet/recharge/${orderId}/pay`, null, { params: { method } }),
  /** 提现申请（立即扣星币，等渠道打款） */
  withdraw: (coins, channel = 'ALIPAY') => http.post('/user/wallet/withdraw', { coins, channel })
}

export default walletApi
