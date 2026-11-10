import { defineStore } from 'pinia'
import { vipApi } from '@/api/vip'
import { getToken } from '@/api/http'
import { useUserStore } from './user'

const DAY_MS = 24 * 60 * 60 * 1000

/** 解析后端 "yyyy-MM-dd HH:mm:ss" 时间，兼容 Safari / 移动端 WebView */
function parseDateTime(value) {
  if (!value) return null
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value
  const text = String(value).trim()
  const matched = text.match(/^(\d{4})-(\d{1,2})-(\d{1,2})[ T](\d{1,2}):(\d{1,2})(?::(\d{1,2}))?/)
  if (matched) {
    const date = new Date(
      Number(matched[1]),
      Number(matched[2]) - 1,
      Number(matched[3]),
      Number(matched[4]),
      Number(matched[5]),
      Number(matched[6] || 0)
    )
    return Number.isNaN(date.getTime()) ? null : date
  }
  const parsed = new Date(text)
  return Number.isNaN(parsed.getTime()) ? null : parsed
}

export const useVipStore = defineStore('vip', {
  state: () => ({
    /** 后端 VipStatusVO，null 表示尚未加载 */
    status: null,
    /** 套餐列表 VipPlanVO[] */
    plans: [],
    loading: false,
    /** 模拟支付弹窗开关（App.vue 全局挂载） */
    payOpen: false,
    /** 打开支付弹窗时预选的套餐 id */
    payPlanId: null,
    resumeOrder: null,
    /** 过期询问弹窗开关（App.vue 全局挂载） */
    expiryPromptOpen: false,
    /** 过期提示去重 key：userId + vipExpireTime，会话内内存即可 */
    promptedKey: ''
  }),

  getters: {
    /** 当前会员等级：0 未开通 / 1 普通 VIP（含体验）/ 2 超级 SVIP */
    level: (state) => {
      if (Number.isFinite(Number(state.status?.level))) return Number(state.status.level)
      const type = state.status?.vipType
      return type === 'SVIP' ? 2 : type === 'VIP' || type === 'EXPERIENCE' ? 1 : 0
    },
    /** 会员是否生效中 */
    active: (state) => Boolean(state.status?.active),
    /** 是否为付费会员（普通 VIP 或超级 SVIP，含体验） */
    isVip: (state) => (state.status?.active ? state.status.level >= 1 || ['VIP', 'SVIP', 'EXPERIENCE'].includes(state.status.vipType) : false),
    /** 是否为超级 SVIP */
    isSvip: (state) => (state.status?.active ? state.status.level >= 2 || state.status.vipType === 'SVIP' : false),
    /** 是否为体验 VIP */
    isExperience: (state) => state.status?.vipType === 'EXPERIENCE',
    /** 当前等级展示名 */
    tierName: (state) => state.status?.tierName || (state.status?.vipType === 'SVIP' ? '超级会员' : '普通会员'),
    /** 普通会员套餐 */
    vipPlans: (state) => state.plans.filter((plan) => (plan.tier || 'VIP') !== 'SVIP'),
    /** 超级会员套餐 */
    svipPlans: (state) => state.plans.filter((plan) => plan.tier === 'SVIP'),
    /** 是否已过期 */
    isExpired: (state) => Boolean(state.status?.expired),
    /** 是否内测账号（可看到续费测试区块） */
    isTester: (state) => Boolean(state.status?.isTester),
    /** "未开通" / "剩余 X 天" / "已过期 X 天" */
    remainingText: (state) => state.status?.remainingText || '未开通',
    remainingDays: (state) => Number(state.status?.remainingDays) || 0,
    expiredDays: (state) => Number(state.status?.expiredDays) || 0,
    expireTime: (state) => state.status?.vipExpireTime || '',
    /** VipBadge 使用的类型："VIP" | "EXPERIENCE" | "EXPIRED" | ""（未开通） */
    badgeType: (state) => {
      const type = state.status?.vipType
      if (!type || type === 'NORMAL') return ''
      if (state.status?.expired) return 'EXPIRED'
      if (type === 'SVIP') return 'SVIP'
      return type === 'EXPERIENCE' ? 'EXPERIENCE' : 'VIP'
    },
    badgeText: (state) => {
      const type = state.status?.vipType
      if (!type || type === 'NORMAL') return ''
      if (state.status?.expired) return '已过期'
      if (type === 'SVIP') return '超级会员 SVIP'
      return type === 'EXPERIENCE' ? '体验VIP' : '普通会员 VIP'
    }
  },

  actions: {
    /**
     * 拉取 VIP 状态（未登录直接跳过，失败静默返回 null，不阻塞页面）
     * @returns {Promise<object|null>}
     */
    async fetchStatus() {
      if (!getToken()) {
        this.status = null
        return null
      }
      this.loading = true
      try {
        const data = await vipApi.status()
        if (data) this.status = data
        return data || null
      } catch {
        return null
      } finally {
        this.loading = false
      }
    },

    /** 拉取套餐列表，失败保留旧数据 */
    async fetchPlans() {
      if (!getToken()) return this.plans
      try {
        const data = await vipApi.plans()
        this.plans = Array.isArray(data) ? data : []
      } catch {
        /* 套餐加载失败时保留旧数据，由页面展示重试入口 */
      }
      return this.plans
    },

    /**
     * 登录 / 刷新后统一入口：按需加载状态与套餐
     * 加载完成后做一次「过期提醒」判断（会话内只提示一次）
     */
    async ensureLoaded() {
      if (!getToken()) return
      const jobs = []
      if (!this.status) jobs.push(this.fetchStatus())
      if (!this.plans.length) jobs.push(this.fetchPlans())
      if (jobs.length) await Promise.all(jobs)
      this.maybePromptExpired()
    },

    /** 打开模拟支付弹窗，可预选套餐 */
    openPay(planId = null) {
      this.resumeOrder = null
      this.payPlanId = planId == null ? null : planId
      this.payOpen = true
      if (!this.plans.length) this.fetchPlans()
    },

    /** 关闭模拟支付弹窗并清理预选套餐 */
    openPayWithOrder(order) {
      this.resumeOrder = order || null
      this.payPlanId = order?.planId ?? null
      this.payOpen = true
    },

    closePay() {
      this.payOpen = false
      this.payPlanId = null
      this.resumeOrder = null
    },

    /**
     * 过期提示：仅在 status.expired 时弹出，同一用户同一到期时间只提示一次
     * @param {boolean} force 内测「模拟过期」后强制触发，忽略去重
     * @returns {boolean} 是否打开了提示
     */
    maybePromptExpired(force = false) {
      const status = this.status
      if (!status || !status.expired) return false
      let userId = null
      try {
        userId = useUserStore().userId
      } catch {
        userId = null
      }
      const key = `${userId || status.username || 'guest'}|${status.vipExpireTime || 'none'}`
      if (!force && key === this.promptedKey) return false
      this.promptedKey = key
      this.expiryPromptOpen = true
      return true
    },

    /** 关闭过期询问弹窗 */
    closeExpiryPrompt() {
      this.expiryPromptOpen = false
    },

    /**
     * 根据 user.vipType / user.vipExpireTime 本地推导 VIP 状态，
     * 让铭牌与「我的」页面在 status 接口返回前就能正确展示
     */
    applyStatusFromUser(user) {
      if (!user) return this.status
      const vipType = user.vipType || this.status?.vipType || 'NORMAL'
      const expireText = user.vipExpireTime ?? this.status?.vipExpireTime ?? null
      const expire = parseDateTime(expireText)
      const now = Date.now()
      const typed = vipType !== 'NORMAL'
      const active = typed && expire != null && expire.getTime() > now
      const expired = typed && !active
      const remainingDays = active
        ? Math.max(1, Math.ceil((expire.getTime() - now) / DAY_MS))
        : 0
      let expiredDays = 0
      if (expired) {
        expiredDays = expire ? Math.max(1, Math.ceil((now - expire.getTime()) / DAY_MS)) : 1
      }
      const remainingText = !typed
        ? '未开通'
        : active
          ? `剩余 ${remainingDays} 天`
          : `已过期 ${expiredDays} 天`

      const level = vipType === 'SVIP' ? 2 : vipType === 'VIP' || vipType === 'EXPERIENCE' ? 1 : 0
      const merged = {
        ...(this.status || {}),
        vipType,
        level,
        tierName: user.vipType === 'SVIP' ? '超级会员' : vipType === 'EXPERIENCE' ? '体验会员' : vipType === 'VIP' ? '普通会员' : '未开通',
        vipExpireTime: expireText,
        active,
        expired,
        remainingDays,
        expiredDays,
        remainingText,
        username: user.username || this.status?.username || '',
        nickname: user.nickname || this.status?.nickname || ''
      }
      if (user.role) merged.isTester = user.role === 'TESTER'
      else if (typeof merged.isTester !== 'boolean') merged.isTester = false
      this.status = merged
      return merged
    },

    /** 用接口返回的最新状态覆盖（支付成功 / 内测操作后使用） */
    applyStatus(status) {
      if (status) this.status = status
      return this.status
    },

    /** 退出登录 / 切换服务器时重置 */
    reset() {
      this.status = null
      this.plans = []
      this.loading = false
      this.payOpen = false
      this.payPlanId = null
      this.expiryPromptOpen = false
      this.promptedKey = ''
    }
  }
})

export default useVipStore
