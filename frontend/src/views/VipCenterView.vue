<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { vipApi } from '@/api/vip'
import { useVipStore } from '@/stores/vip'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import VipBadge from '@/components/VipBadge.vue'
import UserAvatar from '@/components/UserAvatar.vue'

const vip = useVipStore()
const userStore = useUserStore()
const toast = useToastStore()

const loading = ref(true)
const ordersLoading = ref(false)
const orders = ref([])
const cancellingId = ref(0)
const error = ref('')

/** 会员权益展示文案（纯展示，不影响后端逻辑） */
const benefits = [
  { icon: 'headphones', title: '无损音质', desc: '解锁母带级音质，听见音乐里的每一层细节' },
  { icon: 'crown', title: '专属铭牌', desc: '头像与昵称旁展示金色铭牌，身份一眼可见' },
  { icon: 'upload', title: '本地导入无限', desc: '本地音乐无限导入，随时离线开听' },
  { icon: 'gem', title: '专属客服', desc: '会员问题优先响应，反馈更快被处理' },
  { icon: 'sparkles', title: '新功能优先体验', desc: '新功能与内测玩法优先开放给会员' },
  { icon: 'heart', title: '身份特权', desc: '个人主页与铭牌随等级升级' },
  { icon: 'gem', title: '头像挂件', desc: 'VIP 解锁鎏金星环，SVIP 解锁极光幻境动态挂件' }
]

const ORDER_STATUS = {
  PENDING: '待支付',
  PAID: '已支付',
  CANCELLED: '已取消'
}

const statusTitle = computed(() => {
  if (vip.active) return vip.isExperience ? '体验 VIP' : vip.isSvip ? '超级 SVIP' : '普通 VIP'
  if (vip.isExpired) return vip.status?.vipType === 'SVIP' ? 'SVIP 已过期' : 'VIP 已过期'
  return '尚未开通会员'
})

const statusDesc = computed(() => {
  if (vip.active) return `到期时间 ${vip.expireTime || '—'}`
  if (vip.isExpired) return `已于 ${vip.expireTime || '—'} 过期，续费即可恢复全部特权`
  return '开通后立即生效，可随时叠加续费，特权持续顺延'
})

const statLabel = computed(() => {
  if (vip.active) return '剩余天数'
  if (vip.isExpired) return '已过期'
  return '可选套餐'
})

const statValue = computed(() => {
  if (vip.active) return vip.remainingDays
  if (vip.isExpired) return vip.expiredDays
  return vip.plans.length || '—'
})

const statUnit = computed(() => {
  if (vip.active || vip.isExpired) return '天'
  return vip.plans.length ? '个' : ''
})

const ctaText = computed(() => (vip.active ? '立即续费' : '立即开通'))
const upgradeHint = computed(() =>
  vip.active && vip.level === 1
    ? `当前是普通 VIP，升级 SVIP 后剩余 ${vip.remainingDays} 天将按 1:1 折算为超级会员天数`
    : ''
)

/** 套餐按钮文案：已开通 SVIP 时禁止购买普通会员，普通 VIP 可升级 SVIP */
function planAction(plan) {
  if (vip.active && vip.level >= 2 && (plan.tier || 'VIP') !== 'SVIP') return 'SVIP 生效中'
  if ((plan.tier || 'VIP') === 'SVIP' && vip.level === 1 && vip.active) return '升级 SVIP'
  return vip.active ? '续费' : '立即开通'
}

function planDisabled(plan) {
  return vip.active && vip.level >= 2 && (plan.tier || 'VIP') !== 'SVIP'
}

function choosePlan(plan) {
  if (planDisabled(plan)) {
    toast.info('超级会员生效中，暂不支持购买普通会员；到期后可开通普通 VIP')
    return
  }
  openPay(plan.id)
}

/** 套餐价格按星币展示（1 元 = 100 星币） */

/** 按月粒度展示（SRS VIP-02）：月卡/季卡/年卡前缀月数 */

/* ---------------- 亲密关系会员（SRS VIP-02） ---------------- */
const shareData = ref({ outgoing: [], incoming: [] })
const shareBusy = ref(false)
const shareCodeInput = ref('')

async function loadShare() {
  try {
    shareData.value = (await vipApi.shareStatus()) || { outgoing: [], incoming: [] }
  } catch {
    shareData.value = { outgoing: [], incoming: [] }
  }
}

async function createInvite() {
  if (shareBusy.value) return
  shareBusy.value = true
  try {
    const data = await vipApi.shareInvite()
    shareCodeInput.value = ''
    await loadShare()
    toast.success('邀请码 ' + (data?.code || '') + '，发给好友即可共享会员')
  } catch (e) {
    toast.error(e.message || '生成邀请码失败')
  } finally {
    shareBusy.value = false
  }
}

async function acceptShare() {
  const code = shareCodeInput.value.trim().toUpperCase()
  if (!code) {
    toast.error('请填写邀请码')
    return
  }
  shareBusy.value = true
  try {
    await vipApi.shareAccept(code)
    toast.success('已接受共享会员，权益立即生效')
    shareCodeInput.value = ''
    await Promise.all([vip.fetchStatus(), loadShare()])
  } catch (e) {
    toast.error(e.message || '接受邀请失败')
  } finally {
    shareBusy.value = false
  }
}

async function revokeShare(item) {
  shareBusy.value = true
  try {
    await vipApi.shareRevoke(item.id)
    toast.success('已撤销共享')
    await loadShare()
  } catch (e) {
    toast.error(e.message || '撤销失败')
  } finally {
    shareBusy.value = false
  }
}
function planMonthsLabel(plan) {
  const months = Number(plan?.months || 0)
  if (!months) return ''
  if (months === 12) return '年卡 · '
  if (months === 3) return '季卡 · '
  if (months === 1) return '月卡 · '
  return months + ' 个月 · '
}

function perDayCoins(plan) {
  const days = Number(plan?.days)
  const price = Number(plan?.price)
  if (!days || !Number.isFinite(price)) return '—'
  return Math.round((price * 100) / days)
}

function orderStatusText(status) {
  return ORDER_STATUS[status] || status || '未知'
}

function orderStatusClass(status) {
  return String(status || '').toLowerCase()
}

async function loadOrders() {
  ordersLoading.value = true
  try {
    const data = await vipApi.orders(5)
    orders.value = Array.isArray(data) ? data : []
  } catch {
    orders.value = []
  } finally {
    ordersLoading.value = false
  }
}

/** 继续支付：把待支付订单交给全局支付弹窗，直接进支付步骤（支付宝会自动出码） */
function continuePay(item) {
  vip.openPayWithOrder(item)
}

/** 取消待支付订单 */
async function cancelOrder(item) {
  if (cancellingId.value) return
  cancellingId.value = item.id
  try {
    await vipApi.cancelOrder(item.id)
    toast.success('订单已取消')
    await loadOrders()
  } catch (e) {
    toast.error(e.message || '取消失败，请稍后重试')
    await loadOrders()
  } finally {
    cancellingId.value = 0
  }
}

async function loadAll() {
  error.value = ''
  loading.value = true
  try {
    const [status] = await Promise.all([vip.fetchStatus(), vip.fetchPlans()])
  loadShare()
    if (!status) error.value = 'VIP 状态加载失败，请检查登录状态或网络后重试'
    await loadOrders()
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  if (!userStore.isLoggedIn) return
  // 先用 user 上的 vipType/vipExpireTime 本地渲染，避免首屏空白
  vip.applyStatusFromUser(userStore.user)
  await loadAll()
})

// 支付弹窗关闭后（可能刚支付成功）刷新状态与订单
watch(
  () => vip.payOpen,
  (open, previous) => {
    if (previous && !open) {
      vip.fetchStatus()
      loadOrders()
    }
  }
)

function refresh() {
  loadAll()
}

function openPay(planId = null) {
  vip.openPay(planId)
}

function notifyTester() {
  toast.info('内测账号可在个人中心使用免费续费测试')
}
</script>

<template>
  <div class="vip-page page">
    <span class="vip-page-glow glow-a" aria-hidden="true" />
    <span class="vip-page-glow glow-b" aria-hidden="true" />

    <div class="container vip-container">
      <header class="vip-hero">
        <p class="vip-eyebrow">
          <span class="vip-eyebrow-dot" />
          FANTASY VIP · 会员中心
        </p>
        <h1>解锁 <span class="gold-text">金色宇宙</span> 的全部声音</h1>
        <p class="vip-hero-sub">
          普通 VIP 解锁会员曲库与鎏金星环；超级 SVIP 再加超级会员曲库、90 天离线与极光幻境挂件
        </p>
      </header>

      <!-- 当前状态 -->
      <section class="status-card" :class="{ 'is-active': vip.active, 'is-expired': vip.isExpired }">
        <span class="status-card-glow" aria-hidden="true" />
        <div class="status-head">
          <div class="status-identity">
            <span class="status-mark"><AppIcon name="crown" :size="26" /></span>
            <div class="status-meta">
              <div class="status-title-row">
                <h2>{{ statusTitle }}</h2>
                <VipBadge v-if="vip.badgeType" :type="vip.badgeType" size="md" />
              </div>
              <p class="status-desc">{{ statusDesc }}</p>
            </div>
          </div>
          <div class="status-side">
            <div class="status-stat">
              <em>{{ statLabel }}</em>
              <strong>{{ statValue }}<i>{{ statUnit }}</i></strong>
            </div>
            <button class="btn btn-gold" @click="openPay()">
              <AppIcon name="crown" :size="16" />
              {{ ctaText }}
            </button>
          </div>
        </div>

        <ul class="status-facts">
          <li>
            <em>当前身份</em>
            <strong>{{ vip.badgeText || '未开通' }}</strong>
          </li>
          <li>
            <em>到期时间</em>
            <strong>{{ vip.expireTime || '—' }}</strong>
          </li>
          <li>
            <em>会员剩余</em>
            <strong>{{ vip.active ? `${vip.remainingDays} 天` : vip.isExpired ? `已过期 ${vip.expiredDays} 天` : '—' }}</strong>
          </li>
          <li v-if="vip.isTester">
            <em>内测身份</em>
            <button class="status-tester" @click="notifyTester">
              <AppIcon name="settings" :size="13" />
              续费测试
            </button>
          </li>
        </ul>

        <p v-if="vip.isExpired" class="status-expired-strip">
          <AppIcon name="clock" :size="14" />
          VIP 已于 {{ vip.expireTime || '—' }} 过期，续费后立即恢复全部特权
        </p>
      </section>

      <p v-if="error" class="vip-error">
        {{ error }}
        <button class="btn btn-ghost btn-sm" @click="refresh">重新加载</button>
      </p>

      <!-- 会员权益 -->
      <section class="vip-section">
        <div class="section-head">
          <h2 class="section-title">会员权益</h2>
          <span class="section-hint">开通后自动生效</span>
        </div>
        <div class="benefit-grid">
          <article v-for="item in benefits" :key="item.title" class="benefit-card glass">
            <span class="benefit-icon"><AppIcon :name="item.icon" :size="18" /></span>
            <h3>{{ item.title }}</h3>
            <p>{{ item.desc }}</p>
          </article>
        </div>
      </section>

      <!-- 头像挂件 -->
      <section class="vip-section">
        <div class="section-head">
          <h2 class="section-title">头像挂件</h2>
          <span class="section-hint">按会员等级自动解锁，无需手动佩戴</span>
        </div>
        <div class="pendant-showcase">
          <article class="pendant-card glass">
            <UserAvatar
              :src="userStore.avatar"
              :name="userStore.displayName"
              :size="74"
              vip-type="VIP"
            />
            <div>
              <h3>鎏金星环</h3>
              <p>普通 VIP 专属：旋转金色光环 + 微光星点，低调但有辨识度。</p>
              <VipBadge type="VIP" size="sm" />
            </div>
          </article>
          <article class="pendant-card is-svip glass">
            <UserAvatar
              :src="userStore.avatar"
              :name="userStore.displayName"
              :size="74"
              vip-type="SVIP"
            />
            <div>
              <h3>极光幻境</h3>
              <p>超级 SVIP 专属：紫金极光旋转环 + 呼吸光晕 + 三颗轨道星点。</p>
              <VipBadge type="SVIP" size="sm" />
            </div>
          </article>
        </div>
      </section>

      <!-- 套餐 -->
      <section class="vip-section">
        <div class="section-head">
          <div>
            <h2 class="section-title">选择套餐</h2>
            <p class="section-sub">演示环境全部套餐均为模拟支付，不产生真实扣费</p>
          </div>
        </div>

        <div v-if="loading && !vip.plans.length" class="plan-grid">
          <div v-for="index in 4" :key="index" class="plan-skeleton skeleton" />
        </div>

        <div v-else-if="!vip.plans.length" class="vip-empty glass">
          <span class="vip-empty-icon"><AppIcon name="gem" :size="22" /></span>
          <p>套餐加载失败，请稍后重试</p>
          <button class="btn btn-ghost btn-sm" @click="refresh">重新加载</button>
        </div>

        <div v-else class="tier-plans">
          <p v-if="upgradeHint" class="upgrade-hint">
            <AppIcon name="sparkles" :size="15" />
            {{ upgradeHint }}
          </p>

          <div class="tier-block">
            <header class="tier-head">
              <div>
                <h3>普通 VIP</h3>
                <p>会员曲库 · 30 天离线 · 鎏金星环头像挂件</p>
              </div>
              <VipBadge type="VIP" size="sm" />
            </header>
            <div class="plan-grid">
              <article
                v-for="plan in vip.vipPlans"
                :key="plan.id"
                class="plan-card glass"
                :class="{ recommended: plan.recommended }"
              >
                <span v-if="plan.recommended" class="plan-flag">推荐</span>
                <header class="plan-head">
                  <h3>{{ plan.name }}</h3>
                  <span v-if="plan.badge" class="plan-tag">{{ plan.badge }}</span>
                </header>
                <div class="plan-price">
                  <strong>{{ Math.round(Number(plan.price) * 100) }} <small>星币</small></strong>
                  <em v-if="Number(plan.originPrice) > Number(plan.price)">{{ Math.round(Number(plan.originPrice) * 100) }} 星币</em>
                </div>
                <p class="plan-days">{{ planMonthsLabel(plan) }}{{ plan.days }} 天 · 约 {{ perDayCoins(plan) }} 星币/天</p>
                <p class="plan-desc">{{ plan.desc }}</p>
                <button class="btn btn-gold plan-btn" :disabled="planDisabled(plan)" @click="choosePlan(plan)">
                  {{ planAction(plan) }}
                </button>
              </article>
            </div>
          </div>

          <div class="tier-block is-svip">
            <header class="tier-head">
              <div>
                <h3>超级 SVIP</h3>
                <p>超级会员曲库 · 90 天离线 · 极光幻境动态头像挂件 · 最高优先级客服</p>
              </div>
              <VipBadge type="SVIP" size="sm" />
            </header>
            <div class="plan-grid">
              <article
                v-for="plan in vip.svipPlans"
                :key="plan.id"
                class="plan-card glass svip-plan"
                :class="{ recommended: plan.recommended }"
              >
                <span v-if="plan.recommended" class="plan-flag">推荐</span>
                <header class="plan-head">
                  <h3>{{ plan.name }}</h3>
                  <span v-if="plan.badge" class="plan-tag">{{ plan.badge }}</span>
                </header>
                <div class="plan-price">
                  <strong>{{ Math.round(Number(plan.price) * 100) }} <small>星币</small></strong>
                  <em v-if="Number(plan.originPrice) > Number(plan.price)">{{ Math.round(Number(plan.originPrice) * 100) }} 星币</em>
                </div>
                <p class="plan-days">{{ planMonthsLabel(plan) }}{{ plan.days }} 天 · 约 {{ perDayCoins(plan) }} 星币/天</p>
                <p class="plan-desc">{{ plan.desc }}</p>
                <button class="btn btn-gold plan-btn svip-btn" @click="choosePlan(plan)">
                  {{ planAction(plan) }}
                </button>
              </article>
            </div>
          </div>
        </div>
      </section>

      <!-- 亲密关系会员（SRS VIP-02） -->
      <section class="vip-share glass">
        <header class="share-head">
          <h2><AppIcon name="heart" :size="18" /> 亲密关系会员</h2>
          <span class="faint">把会员权益共享给好友，好友自己会员过期也能继续享受</span>
        </header>
        <div class="share-grid">
          <div class="share-box">
            <h3>我共享给好友</h3>
            <button class="btn btn-gold btn-sm" :disabled="shareBusy || !vip.active" @click="createInvite">
              {{ shareBusy ? '处理中…' : '生成邀请码' }}
            </button>
            <p v-if="!vip.active" class="faint">开通会员后才可以共享</p>
            <ul v-if="shareData.outgoing.length" class="share-list">
              <li v-for="item in shareData.outgoing" :key="item.id">
                <span class="share-code">{{ item.code }}</span>
                <em>{{ item.status === 'ACTIVE' ? '已共享给 ' + (item.partnerName || '好友') : '待好友接受' }}</em>
                <button class="btn btn-ghost btn-sm" :disabled="shareBusy" @click="revokeShare(item)">撤销</button>
              </li>
            </ul>
          </div>
          <div class="share-box">
            <h3>接受好友的共享</h3>
            <div class="share-accept">
              <input v-model="shareCodeInput" class="input" maxlength="8" placeholder="输入 8 位邀请码" />
              <button class="btn btn-primary btn-sm" :disabled="shareBusy" @click="acceptShare">接受</button>
            </div>
            <ul v-if="shareData.incoming.length" class="share-list">
              <li v-for="item in shareData.incoming" :key="item.id">
                <span>来自 {{ item.ownerName || '好友' }}</span>
                <em>共享生效中</em>
              </li>
            </ul>
            <p v-else class="faint">还没有接受任何共享</p>
          </div>
        </div>
      </section>

      <!-- 最近订单 -->
      <section class="vip-section">
        <div class="section-head">
          <h2 class="section-title">最近订单</h2>
          <span class="section-hint">最多展示 5 条</span>
        </div>
        <div class="order-list glass">
          <p v-if="ordersLoading && !orders.length" class="order-empty">订单加载中…</p>
          <p v-else-if="!orders.length" class="order-empty">还没有订单，开通 VIP 即刻解锁全部特权</p>
          <div v-for="item in orders" :key="item.id" class="order-row">
            <span class="order-icon"><AppIcon name="gem" :size="15" /></span>
            <div class="order-main">
              <div class="order-top">
                <strong>{{ item.planName }}</strong>
                <span class="order-status" :class="orderStatusClass(item.status)">{{ orderStatusText(item.status) }}</span>
              </div>
              <p class="order-sub">{{ item.orderNo }} · {{ item.createTime }}</p>
            </div>
            <div class="order-side">
              <em>{{ item.days }} 天</em>
              <strong>{{ Math.round(Number(item.price) * 100) }} 星币</strong>
              <div v-if="item.status === 'PENDING'" class="order-actions">
                <button class="order-btn pay" @click="continuePay(item)">继续支付</button>
                <button
                  class="order-btn"
                  :disabled="cancellingId === item.id"
                  @click="cancelOrder(item)"
                >
                  {{ cancellingId === item.id ? '取消中…' : '取消订单' }}
                </button>
              </div>
            </div>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.vip-page {
  position: relative;
  overflow: hidden;
}

.vip-page-glow {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
  z-index: 0;
}

.glow-a {
  top: -180px;
  left: 50%;
  width: 760px;
  height: 460px;
  transform: translateX(-52%);
  background: radial-gradient(circle, rgba(245, 215, 110, 0.14), transparent 68%);
}

.glow-b {
  top: 420px;
  right: -240px;
  width: 560px;
  height: 560px;
  background: radial-gradient(circle, rgba(251, 191, 36, 0.09), transparent 70%);
}

.vip-container {
  position: relative;
  z-index: 1;
  max-width: 1180px;
}

/* ---------------------------------------------------------------- 头部 */
.vip-hero {
  padding: 18px 0 34px;
  text-align: center;
}

.vip-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 10.5px;
  letter-spacing: 0.3em;
  text-transform: uppercase;
  color: var(--text-faint);
}

.vip-eyebrow-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: linear-gradient(135deg, #fde68a, #fbbf24);
  box-shadow: 0 0 12px rgba(245, 215, 110, 0.8);
}

.vip-hero h1 {
  margin-top: 16px;
  font-size: clamp(26px, 3.6vw, 40px);
  font-weight: 800;
  letter-spacing: -0.02em;
  line-height: 1.25;
}

.gold-text {
  background: linear-gradient(120deg, #fde68a 0%, #f5d76e 40%, #fbbf24 72%, #fde68a 100%);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.vip-hero-sub {
  margin-top: 12px;
  font-size: 13px;
  color: var(--text-dim);
}

/* ---------------------------------------------------------------- 状态卡 */
.status-card {
  position: relative;
  overflow: hidden;
  padding: 26px 28px 20px;
  border-radius: 22px;
  border: 1px solid rgba(245, 215, 110, 0.26);
  background:
    radial-gradient(120% 100% at 100% 0%, rgba(245, 215, 110, 0.14), transparent 55%),
    linear-gradient(150deg, rgba(245, 215, 110, 0.09), rgba(255, 255, 255, 0.025) 46%, rgba(255, 255, 255, 0.015));
  box-shadow:
    0 26px 70px -40px rgba(0, 0, 0, 0.95),
    inset 0 1px 0 rgba(255, 255, 255, 0.08);
}

.status-card-glow {
  position: absolute;
  top: -110px;
  right: -60px;
  width: 320px;
  height: 240px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(245, 215, 110, 0.22), transparent 70%);
  pointer-events: none;
}

.status-card.is-expired {
  border-color: rgba(245, 215, 110, 0.18);
  background:
    radial-gradient(120% 100% at 100% 0%, rgba(248, 113, 113, 0.1), transparent 55%),
    linear-gradient(150deg, rgba(245, 215, 110, 0.05), rgba(255, 255, 255, 0.02) 46%, rgba(255, 255, 255, 0.01));
}

.status-head {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 26px;
  flex-wrap: wrap;
}

.status-identity {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
}

.status-mark {
  width: 58px;
  height: 58px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 18px;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #f5d76e 48%, #fbbf24);
  box-shadow:
    0 0 0 1px rgba(255, 255, 255, 0.3) inset,
    0 16px 36px -16px rgba(245, 215, 110, 0.8);
}

.status-card.is-expired .status-mark {
  color: #c9bd8e;
  background: linear-gradient(135deg, rgba(245, 215, 110, 0.22), rgba(255, 255, 255, 0.06));
  box-shadow: 0 0 0 1px rgba(245, 215, 110, 0.3) inset;
}

.status-meta {
  min-width: 0;
}

.status-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.status-title-row h2 {
  font-size: 22px;
  font-weight: 800;
  letter-spacing: -0.01em;
}

.status-desc {
  margin-top: 7px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--text-dim);
}

.status-side {
  display: flex;
  align-items: center;
  gap: 22px;
  margin-left: auto;
}

.status-stat {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.status-stat em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.status-stat strong {
  font-size: 30px;
  font-weight: 800;
  line-height: 1.1;
  color: #f5d76e;
  font-variant-numeric: tabular-nums;
}

.status-stat strong i {
  margin-left: 3px;
  font-style: normal;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-faint);
}

.status-facts {
  position: relative;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  margin-top: 22px;
  padding-top: 18px;
  border-top: 1px solid rgba(245, 215, 110, 0.14);
}

.status-facts li {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.status-facts em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.status-facts strong {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-dim);
  word-break: break-all;
}

.status-tester {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  align-self: flex-start;
  padding: 3px 9px;
  border-radius: 99px;
  font-size: 11.5px;
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.1);
  border: 1px solid rgba(245, 215, 110, 0.3);
  transition: background 0.2s;
}

.status-tester:hover {
  background: rgba(245, 215, 110, 0.18);
}

.status-expired-strip {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 16px;
  padding: 10px 14px;
  border-radius: 12px;
  font-size: 12px;
  line-height: 1.6;
  color: #f0c9a0;
  background: rgba(248, 113, 113, 0.09);
  border: 1px solid rgba(248, 113, 113, 0.22);
}

.vip-error {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 16px;
  padding: 12px 16px;
  border-radius: 12px;
  font-size: 12.5px;
  color: #fca5a5;
  background: rgba(248, 113, 113, 0.07);
  border: 1px solid rgba(248, 113, 113, 0.2);
}

/* ---------------------------------------------------------------- 通用区块 */
.vip-section {
  margin-top: 48px;
}

.section-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 20px;
}

.vip-section .section-title::before {
  background: linear-gradient(180deg, #fde68a, #fbbf24);
  box-shadow: 0 0 18px rgba(245, 215, 110, 0.55);
}

.section-hint {
  font-size: 11.5px;
  color: var(--text-faint);
  white-space: nowrap;
}

/* 权益 */
.benefit-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.benefit-card {
  padding: 18px 18px 16px;
  border-radius: 16px;
  transition: transform 0.25s var(--ease), border-color 0.25s, background 0.25s;
}

.benefit-card:hover {
  transform: translateY(-3px);
  border-color: rgba(245, 215, 110, 0.3);
  background: rgba(245, 215, 110, 0.05);
}

.benefit-icon {
  width: 38px;
  height: 38px;
  display: grid;
  place-items: center;
  border-radius: 11px;
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.1);
  border: 1px solid rgba(245, 215, 110, 0.24);
}

.benefit-card h3 {
  margin-top: 14px;
  font-size: 14px;
  font-weight: 700;
}

.benefit-card p {
  margin-top: 7px;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--text-faint);
}

/* 套餐 */
.plan-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.plan-skeleton {
  height: 248px;
  border-radius: 18px;
}

.plan-card {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 20px 20px 18px;
  border-radius: 18px;
  transition: transform 0.28s var(--ease), border-color 0.25s, box-shadow 0.28s;
}

.plan-card:hover {
  transform: translateY(-4px);
  border-color: rgba(245, 215, 110, 0.4);
  box-shadow: 0 24px 60px -34px rgba(245, 215, 110, 0.55);
}

.plan-card.recommended {
  border-color: rgba(245, 215, 110, 0.55);
  background:
    radial-gradient(120% 90% at 100% 0%, rgba(245, 215, 110, 0.16), transparent 58%),
    rgba(255, 255, 255, 0.04);
  box-shadow:
    0 22px 60px -34px rgba(245, 215, 110, 0.6),
    inset 0 1px 0 rgba(255, 255, 255, 0.08);
}

.plan-flag {
  position: absolute;
  top: -1px;
  right: 18px;
  padding: 3px 10px 4px;
  border-radius: 0 0 9px 9px;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.08em;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #fbbf24);
  box-shadow: 0 6px 16px -8px rgba(245, 215, 110, 0.9);
}

.plan-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 6px;
}

.plan-head h3 {
  font-size: 15px;
  font-weight: 700;
}

.plan-tag {
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 10px;
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.1);
  border: 1px solid rgba(245, 215, 110, 0.3);
}

.plan-price {
  display: flex;
  align-items: baseline;
  gap: 3px;
  margin-top: 16px;
  color: #f5d76e;
}

.plan-price strong {
  font-size: 34px;
  font-weight: 800;
  line-height: 1;
  letter-spacing: -0.02em;
  font-variant-numeric: tabular-nums;
}

.plan-price em {
  margin-left: 6px;
  font-style: normal;
  font-size: 12px;
  color: var(--text-faint);
  text-decoration: line-through;
}

.plan-days {
  margin-top: 10px;
  font-size: 12px;
  color: var(--text-dim);
}

.plan-desc {
  margin-top: 8px;
  min-height: 38px;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--text-faint);
}

.plan-btn {
  width: 100%;
  height: 42px;
  margin-top: 16px;
}

/* 订单 */
.order-list {
  padding: 6px 8px;
  border-radius: 16px;
}

.order-empty {
  padding: 30px 16px;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-faint);
}

.order-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 13px 12px;
  border-radius: 12px;
  transition: background 0.2s;
}

.order-row + .order-row {
  border-top: 1px dashed var(--line);
}

.order-row:hover {
  background: rgba(255, 255, 255, 0.03);
}

.order-icon {
  width: 34px;
  height: 34px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 10px;
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.09);
  border: 1px solid rgba(245, 215, 110, 0.22);
}

.order-main {
  flex: 1;
  min-width: 0;
}

.order-top {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.order-top strong {
  font-size: 13.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.order-status {
  flex-shrink: 0;
  padding: 1px 8px;
  border-radius: 99px;
  font-size: 10px;
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid var(--line);
}

.order-status.paid {
  color: #6ee7b7;
  background: rgba(110, 231, 183, 0.08);
  border-color: rgba(110, 231, 183, 0.25);
}

.order-status.pending {
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.08);
  border-color: rgba(245, 215, 110, 0.26);
}

.order-status.cancelled {
  color: #9aa3bf;
}

.order-sub {
  margin-top: 4px;
  font-size: 11px;
  color: var(--text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.order-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 3px;
  flex-shrink: 0;
}

.order-side em {
  font-style: normal;
  font-size: 10.5px;
  color: var(--text-faint);
}

.order-side strong {
  font-size: 13.5px;
  font-weight: 700;
  color: #f5d76e;
  font-variant-numeric: tabular-nums;
}

/* 说明 */
.vip-note {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  margin-top: 44px;
  padding: 20px 22px;
  border-radius: 16px;
  border-color: rgba(245, 215, 110, 0.18);
  background: linear-gradient(140deg, rgba(245, 215, 110, 0.06), rgba(255, 255, 255, 0.02));
}

.vip-note-icon {
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 10px;
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.09);
  border: 1px solid rgba(245, 215, 110, 0.24);
}

.vip-note h3 {
  font-size: 13.5px;
  font-weight: 700;
}

.vip-note p {
  margin-top: 6px;
  font-size: 11.5px;
  line-height: 1.8;
  color: var(--text-faint);
}

/* 空态 */
.vip-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 40px 16px;
  border-radius: 16px;
  font-size: 12.5px;
  color: var(--text-faint);
}

.vip-empty-icon {
  width: 46px;
  height: 46px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.09);
  border: 1px solid rgba(245, 215, 110, 0.24);
}

/* ---------------------------------------------------------------- 金色按钮 */
.btn-gold {
  color: #2a1c02;
  font-weight: 700;
  background: linear-gradient(135deg, #fde68a 0%, #f5d76e 46%, #fbbf24 100%);
  border: 1px solid rgba(255, 255, 255, 0.32);
  box-shadow:
    0 10px 30px -12px rgba(245, 215, 110, 0.7),
    inset 0 1px 0 rgba(255, 255, 255, 0.5);
}

.btn-gold:hover {
  transform: translateY(-2px);
  box-shadow:
    0 16px 40px -14px rgba(245, 215, 110, 0.85),
    inset 0 1px 0 rgba(255, 255, 255, 0.5);
}

/* ---------------------------------------------------------------- 响应式 */
@media (max-width: 980px) {
  .benefit-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .plan-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .vip-hero {
    padding: 10px 0 24px;
    text-align: left;
  }

  .vip-hero h1 {
    font-size: 25px;
  }

  .vip-hero-sub {
    font-size: 12px;
    line-height: 1.7;
  }

  .status-card {
    padding: 20px 18px 16px;
    border-radius: 18px;
  }

  .status-head {
    flex-direction: column;
    align-items: stretch;
    gap: 18px;
  }

  .status-identity {
    gap: 13px;
  }

  .status-mark {
    width: 48px;
    height: 48px;
    border-radius: 15px;
  }

  .status-title-row h2 {
    font-size: 19px;
  }

  .status-side {
    width: 100%;
    justify-content: space-between;
    gap: 14px;
    margin-left: 0;
  }

  .status-stat {
    align-items: flex-start;
  }

  .status-stat strong {
    font-size: 24px;
  }

  .status-side .btn {
    flex: 1;
    max-width: 180px;
    height: 44px;
  }

  .status-facts {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 14px 10px;
  }

  .vip-section {
    margin-top: 34px;
  }

  .benefit-grid {
    grid-template-columns: 1fr;
    gap: 10px;
  }

  .benefit-card {
    display: flex;
    align-items: flex-start;
    gap: 12px;
    padding: 14px;
  }

  .benefit-icon {
    width: 34px;
    height: 34px;
    flex-shrink: 0;
  }

  .benefit-card h3 {
    margin-top: 0;
    font-size: 13.5px;
  }

  .benefit-card p {
    margin-top: 4px;
  }

  .plan-grid {
    grid-template-columns: 1fr;
    gap: 12px;
  }

  .plan-skeleton {
    height: 180px;
  }

  .plan-card {
    padding: 18px;
  }

  .plan-price strong {
    font-size: 30px;
  }

  .plan-desc {
    min-height: 0;
  }

  .plan-btn {
    height: 46px;
  }

  .order-list {
    padding: 4px;
  }

  .order-row {
    gap: 10px;
    padding: 12px 10px;
  }

  .order-sub {
    white-space: normal;
    line-height: 1.5;
  }

  .vip-note {
    margin-top: 30px;
    padding: 16px;
  }

  .section-hint {
    display: none;
  }
}
</style>

<style scoped>
.order-actions {
  display: flex;
  gap: 8px;
  margin-top: 6px;
  justify-content: flex-end;
}
.order-btn {
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  background: transparent;
  color: inherit;
  font-size: 12px;
  cursor: pointer;
}
.order-btn.pay {
  border-color: rgba(240, 200, 120, 0.9);
  color: #f0c878;
}
.order-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
</style>

<style scoped>
.wallet-card { padding: 18px 20px; display: flex; flex-direction: column; gap: 14px; }
.wallet-balance { display: flex; align-items: baseline; gap: 10px; }
.wallet-coin { color: #f0c878; font-size: 20px; }
.wallet-balance strong { font-size: 30px; color: #f0c878; }
.wallet-balance em { font-style: normal; opacity: 0.7; font-size: 13px; }
.wallet-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; font-size: 13px; }
.wallet-input { width: 96px; padding: 6px 10px; border-radius: 8px; border: 1px solid rgba(255,255,255,0.18); background: rgba(255,255,255,0.04); color: inherit; }
.wallet-select { padding: 6px 10px; border-radius: 8px; border: 1px solid rgba(255,255,255,0.18); background: rgba(0,0,0,0.3); color: inherit; }
.wallet-unit { opacity: 0.6; font-size: 12px; }
.wallet-tx { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 8px; }
.wallet-tx li { display: flex; gap: 10px; font-size: 13px; align-items: center; }
.wallet-tx em { font-style: normal; opacity: 0.85; }
.wallet-tx em.plus { color: #6ee7a8; }
.wallet-time { margin-left: auto; opacity: 0.45; font-size: 12px; }

/* 会员分级：普通 VIP / 超级 SVIP 两组套餐 */
.tier-plans {
  display: flex;
  flex-direction: column;
  gap: 26px;
}

.tier-block {
  padding: 18px;
  border-radius: 18px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.025);
}

.tier-block.is-svip {
  border-color: rgba(216, 167, 255, 0.35);
  background: linear-gradient(135deg, rgba(216, 167, 255, 0.07), rgba(133, 230, 255, 0.035));
}

.tier-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.tier-head h3 {
  font-size: 19px;
  font-weight: 800;
}

.tier-head p {
  margin-top: 5px;
  font-size: 12.5px;
  color: var(--text-dim);
}

.upgrade-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  border-radius: 12px;
  font-size: 12.5px;
  color: #f0d9ff;
  background: rgba(216, 167, 255, 0.1);
  border: 1px solid rgba(216, 167, 255, 0.28);
}

.svip-plan {
  border-color: rgba(216, 167, 255, 0.25);
}

.tier-block .plan-price strong {
  font-size: 30px;
  white-space: nowrap;
}

.svip-btn {
  background: linear-gradient(120deg, #f8e7a8, #d8a7ff 55%, #85e6ff);
  color: #1a102b;
}

.plan-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
  filter: grayscale(0.3);
}

@media (max-width: 720px) {
  .tier-block {
    padding: 14px;
  }

  .tier-head {
    align-items: flex-start;
    flex-direction: column;
  }
}

/* 头像挂件展示 */
.pendant-showcase {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.pendant-card {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 20px;
  border-radius: 18px;
}

.pendant-card.is-svip {
  border-color: rgba(216, 167, 255, 0.3);
  background: linear-gradient(135deg, rgba(216, 167, 255, 0.08), rgba(133, 230, 255, 0.04));
}

.pendant-card h3 {
  font-size: 16px;
  font-weight: 800;
}

.pendant-card p {
  margin: 6px 0 8px;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--text-dim);
}

@media (max-width: 720px) {
  .pendant-showcase {
    grid-template-columns: 1fr;
  }
}

.vip-share { margin-top: 18px; padding: 18px 20px; border-radius: 16px; }
.share-head { display: flex; align-items: baseline; gap: 12px; flex-wrap: wrap; margin-bottom: 12px; }
.share-head h2 { display: inline-flex; align-items: center; gap: 8px; font-size: 17px; margin: 0; }
.share-head .faint { font-size: 12px; opacity: 0.6; }
.share-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 14px; }
.share-box { padding: 14px; border-radius: 12px; background: rgba(255, 255, 255, 0.03); border: 1px solid rgba(255, 255, 255, 0.07); }
.share-box h3 { font-size: 14px; margin: 0 0 10px; }
.share-accept { display: flex; gap: 8px; }
.share-accept .input { flex: 1; }
.share-list { list-style: none; margin: 10px 0 0; padding: 0; display: flex; flex-direction: column; gap: 8px; }
.share-list li { display: flex; align-items: center; gap: 10px; font-size: 13px; }
.share-list em { font-style: normal; opacity: 0.65; }
.share-code { font-family: ui-monospace, monospace; letter-spacing: 2px; color: #ffd77a; }</style>
