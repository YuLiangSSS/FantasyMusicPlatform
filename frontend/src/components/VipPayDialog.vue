<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import QRCode from 'qrcode'
import { vipApi } from '@/api/vip'
import { walletApi } from '@/api/wallet'
import { useVipStore } from '@/stores/vip'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import AppIcon from './AppIcon.vue'
import VipBadge from './VipBadge.vue'

const props = defineProps({
  /** 由 App.vue 全局挂载，推荐写法：<VipPayDialog v-model="vip.payOpen" /> */
  modelValue: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'success', 'close'])

const router = useRouter()
const vip = useVipStore()
const userStore = useUserStore()
const toast = useToastStore()

/** 同时兼容 modelValue 与 store 驱动（即使漏传 v-model 也能打开） */
const visible = computed(() => Boolean(props.modelValue) || vip.payOpen)

const step = ref(1)
const selectedId = ref(null)
const order = ref(null)
const payResult = ref(null)
const creating = ref(false)
const paying = ref(false)
const error = ref('')

/** 支付方式：默认模拟（演示环境一定可用），可选支付宝沙箱；微信支付需要商户号，暂列出来但不建议选 */
const PAY_METHODS = [
  { value: 'COIN', label: '星币支付' }
]
const payMethod = ref('COIN')
const payButtonText = computed(() => (orderCoins.value ? '确认支付 ' + orderCoins.value + ' 星币' : '确认支付'))
const payBusyText = computed(() => '支付中…')
/** 支付宝二维码（data URL）与收银台链接；MOCK 时都为空 */
const orderCoins = computed(() => planCoins(order.value?.price))
const walletBalance = ref(0)
/** 星币是否够付这一单；不够时引导去充值 */
const coinEnough = computed(() => walletBalance.value >= orderCoins.value)
const qrSize = ref(0)
const qrModules = ref([])
const payLink = ref('')
/** 是否是支付宝官方付款码（NATIVE）；false 表示只是收银台链接的降级二维码 */
const qrNative = ref(false)
const payMethodLabel = computed(
  () => PAY_METHODS.find((item) => item.value === payMethod.value)?.label || '模拟支付'
)

const steps = [
  { id: 1, label: '选套餐' },
  { id: 2, label: '支付' },
  { id: 3, label: '完成' }
]

const selectedPlan = computed(() => vip.plans.find((plan) => plan.id === selectedId.value) || null)
/** 选中的套餐价格（星币） */
const selectedCoins = computed(() => planCoins(selectedPlan.value?.price))
const payVip = computed(() => payResult.value?.vip || vip.status || null)
const successExpire = computed(() => payVip.value?.vipExpireTime || '—')
const successRemaining = computed(() => payVip.value?.remainingText || '')
const successBadge = computed(() => {
  const status = payVip.value
  if (!status) return 'VIP'
  if (status.expired) return 'EXPIRED'
  if (status.vipType === 'SVIP') return 'SVIP'
  return status.vipType === 'EXPERIENCE' ? 'EXPERIENCE' : 'VIP'
})

/** 平台星币与人民币固定 1 元 = 100 星币：套餐价格统一按星币展示 */
function planCoins(value) {
  const number = Number(value)
  return Number.isFinite(number) ? Math.round(number * 100) : 0
}

/** 每天折算星币 */
function perDayCoins(plan) {
  const days = Number(plan?.days)
  const price = Number(plan?.price)
  if (!days || !Number.isFinite(price)) return '—'
  return Math.round((price * 100) / days)
}

/** 默认选中：store 预选的套餐 → 推荐套餐 → 最短周期套餐 */
function pickDefaultPlan() {
  const plans = vip.plans
  if (!plans.length) {
    selectedId.value = null
    return
  }
  if (vip.payPlanId != null && plans.some((plan) => plan.id === vip.payPlanId)) {
    selectedId.value = vip.payPlanId
    return
  }
  // 默认推荐当前等级或更高等级的套餐，避免 SVIP 用户误买普通套餐
  const tier = vip.level >= 2 ? 'SVIP' : vip.level === 1 ? 'VIP' : null
  const pool = tier ? plans.filter((plan) => (plan.tier || 'VIP') === tier) : plans
  const recommended = pool.find((plan) => plan.recommended)
  const sorted = [...pool].sort((a, b) => Number(a.days) - Number(b.days))
  selectedId.value = (recommended || sorted[0] || plans[0]).id
}

function resetSteps() {
  step.value = 1
  selectedId.value = null
  order.value = null
  payResult.value = null
  creating.value = false
  paying.value = false
  error.value = ''
}

async function loadWalletBalance() {
  try {
    const data = await walletApi.overview()
    walletBalance.value = Number(data?.balance || 0)
  } catch {
    walletBalance.value = 0
  }
}

async function prepare() {
  resetSteps()
  await loadWalletBalance()
  // 从「最近订单 → 继续支付」进来：直接带着待支付订单进支付步骤
  const resume = vip.resumeOrder
  if (resume) {
    order.value = resume
    if (resume.planId != null) selectedId.value = resume.planId
    step.value = 2
    resetPayArtifacts()
    if (payMethod.value === 'ALIPAY') {
      await startAlipay()
    }
    return
  }
  if (!vip.plans.length) await vip.fetchPlans()
  if (!visible.value) return
  pickDefaultPlan()
}

watch(visible, (open) => {
  if (open) prepare()
  else resetSteps()
})

onMounted(() => {
  if (visible.value) prepare()
  document.addEventListener('keydown', onKey)
})

onBeforeUnmount(() => document.removeEventListener('keydown', onKey))

/** 余额不足：关掉弹窗并跳到个人中心的星币钱包 */
function goRecharge() {
  close()
  router.push({ path: '/profile', query: { wallet: '1' } })
}

function pickPlan(plan) {
  if (creating.value || paying.value) return
  if (vip.active && vip.level >= 2 && (plan.tier || 'VIP') !== 'SVIP') {
    toast.info('超级会员生效中，暂不支持购买普通会员；到期后可开通普通 VIP')
    return
  }
  selectedId.value = plan.id
}

function close() {
  if (paying.value || creating.value) return
  emit('update:modelValue', false)
  vip.closePay()
  emit('close')
}

/** 换个支付方式或关掉弹窗时，把上一张二维码和收银台链接清掉，避免误扫旧码 */
function resetPayArtifacts() {
  qrSize.value = 0
  qrModules.value = []
  payLink.value = ''
  qrNative.value = false
}

watch(payMethod, async () => {
  resetPayArtifacts()
  // 停在支付步骤时切换通道，支付宝也自动出码
  if (step.value === 2 && payMethod.value === 'ALIPAY' && order.value) {
    await startAlipay()
  }
})

/** 在电脑上打开支付宝收银台（扫码不方便时用） */
function openCashier() {
  if (payLink.value) {
    window.open(payLink.value, '_blank', 'noopener')
  }
}

function onBackdrop(event) {
  if (event.target === event.currentTarget) close()
}

function onKey(event) {
  if (event.key === 'Escape' && visible.value) close()
}

async function retryPlans() {
  error.value = ''
  await vip.fetchPlans()
  pickDefaultPlan()
}

/** 步骤 1 → 2：创建 PENDING 订单 */
async function createOrder() {
  if (creating.value || paying.value) return
  if (!selectedPlan.value) {
    error.value = vip.plans.length ? '请先选择一个套餐' : '套餐加载失败，请重新加载'
    return
  }
  error.value = ''
  creating.value = true
  try {
    order.value = await vipApi.createOrder(selectedPlan.value.id)
    resetPayArtifacts()
    step.value = 2
    // 支付宝：进入这一步就自动出二维码，不用用户再点一次
    if (payMethod.value === 'ALIPAY') {
      await startAlipay()
    }
  } catch (e) {
    error.value = e.message || '创建订单失败，请稍后再试'
    toast.error(error.value)
  } finally {
    creating.value = false
  }
}

/** 步骤 2 → 3：按所选通道支付
 *  - MOCK   ：后端直接置为已支付
 *  - ALIPAY ：自动向后端要一个支付二维码并开始轮询（不需要用户再点一次）
 *  - WXPAY  ：需要商户号，后端未配置时返回 4007（提示用支付宝或模拟）
 */
async function confirmPay() {
  if (!order.value || paying.value) return
  if (payMethod.value === 'ALIPAY') {
    await startAlipay()
    return
  }
  if (payMethod.value === 'COIN') {
    // 余额不足不提前禁用按钮：点支付时再提示去充值星币，并给出差额
    if (!coinEnough.value) {
      const gap = Math.max(orderCoins.value - walletBalance.value, 0)
      error.value = `星币余额不足，还差 ${gap} 星币，请先充值星币后再支付`
      toast.error(error.value)
      return
    }
    await payWithCoins()
    return
  }
  error.value = ''
  paying.value = true
  try {
    const result = await vipApi.payOrder(order.value.id, payMethod.value)
    payResult.value = result
    if (result?.vip) vip.applyStatus(result.vip)
    step.value = 3
    toast.success(`支付成功，${result?.vip?.remainingText || '会员权益已生效'}`)
    emit('success', result)
    // 后台刷新 user 与 vip 状态，让 AppHeader / 我的页的铭牌立即联动
    userStore.fetchMe()
    vip.fetchStatus()
  } catch (e) {
    error.value = e.message || '支付失败，请重试'
    toast.error(error.value)
  } finally {
    paying.value = false
  }
}

/**
 * 支付宝：向后端要支付内容 → 渲染二维码 → 轮询等待异步回调。
 * 进入「支付」这一步时会自动调用一次，不需要用户手动点按钮。
 */
async function startAlipay() {
  if (!order.value || paying.value) return
  error.value = ''
  paying.value = true
  try {
    const result = await vipApi.payOrder(order.value.id, 'ALIPAY')
    payLink.value = result?.payUrl || ''
    qrNative.value = result?.qrMode === 'NATIVE'
    if (result?.qrCode) {
      // 直接把二维码矩阵渲染成 CSS 格子：不依赖 svg 注入 / 图片加载
      const qr = QRCode.create(result.qrCode, { errorCorrectionLevel: 'M' })
      qrSize.value = qr.modules.size
      qrModules.value = Array.from(qr.modules.data, (v) => v === 1)
    }
    if (!qrSize.value) {
      error.value = '二维码生成失败，请稍后重试'
      return
    }
    toast.success(qrNative.value ? '二维码已生成，用支付宝 App 扫码支付' : '二维码已生成')
    await waitForPaid(order.value.id)
  } catch (e) {
    error.value = e.message || '发起支付宝支付失败'
    toast.error(error.value)
  } finally {
    paying.value = false
  }
}

/** 星币支付：后端直接扣币并置为已支付（1 元 = 100 星币） */
async function payWithCoins() {
  if (!order.value || paying.value) return
  error.value = ''
  paying.value = true
  try {
    const result = await vipApi.payOrder(order.value.id, 'COIN')
    payResult.value = result
    if (result?.vip) vip.applyStatus(result.vip)
    step.value = 3
    toast.success('星币支付成功，会员已生效')
    await loadWalletBalance()
    emit('success', result)
    userStore.fetchMe()
    vip.fetchStatus()
  } catch (e) {
    error.value = e.message || '星币支付失败'
    toast.error(error.value)
  } finally {
    paying.value = false
  }
}
/** 轮询订单状态：支付宝支付完成后由异步回调改状态，这里最多等 2 分钟 */
async function waitForPaid(orderId) {
  for (let i = 0; i < 40; i++) {
    await new Promise((resolve) => setTimeout(resolve, 3000))
    try {
      const list = await vipApi.orders(5)
      const latest = (list || []).find((item) => item.id === orderId)
      if (latest && latest.status === 'PAID') {
        await vip.fetchStatus()
        payResult.value = { orderId, orderNo: latest.orderNo, status: 'PAID', payMethod: 'ALIPAY' }
        step.value = 3
        toast.success('支付成功，会员权益已生效')
        emit('success', { status: 'PAID' })
        userStore.fetchMe()
        return
      }
    } catch (e) {
      // 轮询期间的网络抖动忽略，继续等
    }
  }
  error.value = '未收到支付结果：如果你已经付款，请稍后在「最近订单」里查看；未付款可关闭窗口重试'
}

function finish() {
  close()
}

function goVipCenter() {
  close()
  if (router.currentRoute.value.path !== '/vip') router.push('/vip')
}

/* ---------------------------------------------------------------- 二维码占位 */
const QR_SIZE = 21

/** 由订单号生成确定性的 21×21 方块矩阵，模拟二维码观感（纯 CSS 渲染） */
const qrCells = computed(() => {
  if (step.value !== 2 || !order.value) return []
  const seedText = String(order.value.orderNo || order.value.id || 'fantasy-vip')
  let state = 7
  for (let i = 0; i < seedText.length; i++) {
    state = (Math.imul(state, 31) + seedText.charCodeAt(i)) >>> 0
  }
  const nextBit = () => {
    state = (Math.imul(state, 1103515245) + 12345) >>> 0
    return (state >>> 16) & 1
  }
  const finderBit = (originX, originY, x, y) => {
    if (x < originX || x >= originX + 7 || y < originY || y >= originY + 7) return null
    const localX = x - originX
    const localY = y - originY
    const border = localX === 0 || localX === 6 || localY === 0 || localY === 6
    const core = localX >= 2 && localX <= 4 && localY >= 2 && localY <= 4
    return border || core
  }
  const cells = []
  for (let y = 0; y < QR_SIZE; y++) {
    for (let x = 0; x < QR_SIZE; x++) {
      const finder =
        finderBit(0, 0, x, y) ??
        finderBit(QR_SIZE - 7, 0, x, y) ??
        finderBit(0, QR_SIZE - 7, x, y)
      let dark
      if (finder !== null) dark = finder
      else if (x === 6 || y === 6) dark = (x + y) % 2 === 0
      else dark = nextBit() === 1
      cells.push(dark)
    }
  }
  return cells
})
</script>

<template>
  <teleport to="body">
    <transition name="vip-dialog">
      <div v-if="visible" class="vip-dialog-backdrop" @click="onBackdrop">
        <section class="vip-dialog" role="dialog" aria-modal="true" aria-label="开通 VIP 会员">
          <header class="vd-head">
            <div class="vd-title">
              <span class="vd-mark"><AppIcon name="crown" :size="19" /></span>
              <div class="vd-title-text">
                <h3>开通会员</h3>
                <p>课程演示 · 模拟支付，不产生真实扣款</p>
              </div>
            </div>
            <button class="vd-close" :disabled="paying || creating" aria-label="关闭" @click="close">
              <AppIcon name="close" :size="16" />
            </button>
          </header>

          <ol class="vd-steps">
            <li
              v-for="item in steps"
              :key="item.id"
              class="vd-step"
              :class="{ active: step === item.id, done: step > item.id }"
            >
              <span class="vd-step-dot">
                <AppIcon v-if="step > item.id" name="check" :size="11" :stroke-width="2.6" />
                <template v-else>{{ item.id }}</template>
              </span>
              <em>{{ item.label }}</em>
            </li>
          </ol>

          <div class="vd-body">
            <!-- 步骤 1：选择套餐 -->
            <template v-if="step === 1">
              <div v-if="!vip.plans.length" class="vd-plans-empty">
                <span class="vd-empty-icon"><AppIcon name="gem" :size="22" /></span>
                <p>{{ error || '套餐加载失败，请稍后重试' }}</p>
                <button class="btn btn-ghost btn-sm" @click="retryPlans">重新加载</button>
              </div>
              <div v-else class="vd-plan-list">
                <button
                  v-for="plan in vip.plans"
                  :key="plan.id"
                  class="vd-plan"
                  :class="{ selected: plan.id === selectedId, recommended: plan.recommended }"
                  @click="pickPlan(plan)"
                >
                  <span class="vd-plan-radio" :class="{ checked: plan.id === selectedId }" />
                  <span class="vd-plan-main">
                    <span class="vd-plan-name">
                      <span class="vd-tier" :class="{ 'is-svip': plan.tier === 'SVIP' }">{{ plan.tier === 'SVIP' ? 'SVIP' : 'VIP' }}</span>
                      {{ plan.name }}
                      <span v-if="plan.badge" class="vd-plan-tag">{{ plan.badge }}</span>
                    </span>
                    <span class="vd-plan-desc">
                      {{ plan.days }} 天 · 约 {{ perDayCoins(plan) }} 星币/天
                      <template v-if="plan.desc"> · {{ plan.desc }}</template>
                    </span>
                  </span>
                  <span class="vd-plan-price">
                    <strong>{{ planCoins(plan.price) }} 星币</strong>
                    <em>{{ planCoins(plan.originPrice) }} 星币</em>
                  </span>
                </button>
              </div>
            </template>

            <!-- 步骤 2：模拟支付 -->
            <template v-else-if="step === 2">
              <div class="vd-order">
                <div class="vd-order-row">
                  <span>订单号</span>
                  <strong class="mono">{{ order?.orderNo || '—' }}</strong>
                </div>
                <div class="vd-order-row">
                  <span>套餐</span>
                  <strong>{{ order?.tier === 'SVIP' ? 'SVIP' : 'VIP' }} · {{ order?.planName || '—' }} · {{ order?.days || 0 }} 天</strong>
                </div>
                <div class="vd-order-row">
                  <span>应付星币</span>
                  <strong class="amount">{{ orderCoins }} 星币</strong>
                </div>
                <div class="vd-order-row">
                  <span>支付方式</span>
                  <strong>{{ payMethodLabel }}</strong>
                </div>
              </div>

              <div class="vd-coin">
                <div class="vd-coin-row">
                  <span>应付</span>
                  <strong class="amount">{{ orderCoins }} 星币</strong>
                </div>
                <div class="vd-coin-row">
                  <span>当前余额</span>
                  <strong>{{ walletBalance }} 星币</strong>
                </div>
                <p class="vd-coin-note">
                  1 元 = 100 星币，充值支持支付宝/微信。
                </p>
                <p v-if="!coinEnough" class="vd-coin-warn">
                  星币不足，还差 {{ orderCoins - walletBalance }} 星币
                </p>
                <button v-if="!coinEnough" class="vd-pay-link" @click="goRecharge">去充值星币</button>
              </div>
            </template>

            <!-- 步骤 3：支付成功 -->
            <template v-else>
              <div class="vd-success">
                <span class="vd-success-icon"><AppIcon name="check" :size="30" :stroke-width="2.6" /></span>
                <h3>支付成功</h3>
                <p>会员权益已生效，祝你听歌愉快</p>
                <VipBadge :type="successBadge" size="md" />
                <div class="vd-success-card">
                  <div>
                    <em>新到期时间</em>
                    <strong>{{ successExpire }}</strong>
                  </div>
                  <div>
                    <em>会员剩余</em>
                    <strong>{{ successRemaining || '已生效' }}</strong>
                  </div>
                </div>
              </div>
            </template>

            <p v-if="error && step !== 1" class="vd-error">{{ error }}</p>
          </div>

          <footer class="vd-foot">
            <template v-if="step === 1">
              <button class="btn btn-ghost" @click="close">取消</button>
              <button class="btn btn-gold" :disabled="!selectedPlan || creating" @click="createOrder">
                {{ creating ? '创建订单…' : `立即支付 ${selectedCoins} 星币` }}
              </button>
            </template>
            <template v-else-if="step === 2">
              <div class="vd-pay-methods">
                <button
                  v-for="item in PAY_METHODS"
                  :key="item.value"
                  class="vd-pay-method"
                  :class="{ active: payMethod === item.value }"
                  :disabled="paying"
                  @click="payMethod = item.value"
                >
                  {{ item.label }}
                </button>
              </div>
              <button class="btn btn-ghost" :disabled="paying" @click="close">取消</button>
              <button class="btn btn-gold" :disabled="paying" @click="confirmPay">
                {{ paying ? payBusyText : payButtonText }}
              </button>
            </template>
            <template v-else>
              <button class="btn btn-ghost" @click="goVipCenter">查看会员中心</button>
              <button class="btn btn-gold" @click="finish">完成</button>
            </template>
          </footer>
        </section>
      </div>
    </transition>
  </teleport>
</template>

<style scoped>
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

/* ---------------------------------------------------------------- 弹窗外壳 */
.vip-dialog-backdrop {
  position: fixed;
  inset: 0;
  z-index: 230;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(3, 4, 10, 0.74);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
}

.vip-dialog {
  position: relative;
  width: 560px;
  max-width: 100%;
  max-height: 88vh;
  max-height: 88dvh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-radius: 22px;
  border: 1px solid rgba(245, 215, 110, 0.32);
  background:
    radial-gradient(120% 90% at 100% 0%, rgba(245, 215, 110, 0.14), transparent 55%),
    radial-gradient(90% 70% at 0% 100%, rgba(251, 191, 36, 0.08), transparent 60%),
    rgba(13, 14, 24, 0.97);
  box-shadow:
    0 40px 120px -40px rgba(0, 0, 0, 1),
    0 0 0 1px rgba(245, 215, 110, 0.06),
    0 0 80px -30px rgba(245, 215, 110, 0.4);
}

.vd-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding: 22px 24px 0;
}

.vd-title {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.vd-mark {
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 13px;
  color: #f5d76e;
  background: linear-gradient(135deg, rgba(245, 215, 110, 0.22), rgba(251, 191, 36, 0.08));
  border: 1px solid rgba(245, 215, 110, 0.4);
  box-shadow: 0 0 24px -6px rgba(245, 215, 110, 0.5);
}

.vd-title-text {
  min-width: 0;
}

.vd-title-text h3 {
  font-size: 18px;
  font-weight: 800;
  letter-spacing: 0.01em;
}

.vd-title-text p {
  margin-top: 5px;
  font-size: 12px;
  color: var(--text-faint);
}

.vd-close {
  width: 30px;
  height: 30px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.06);
  transition: all 0.2s;
}

.vd-close:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.13);
}

.vd-close:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

/* ---------------------------------------------------------------- 步骤条 */
.vd-steps {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 18px 24px 0;
}

.vd-step {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}

.vd-step + .vd-step::before {
  content: '';
  flex: 1;
  height: 1px;
  min-width: 12px;
  margin-right: 3px;
  background: var(--line);
}

.vd-step-dot {
  width: 22px;
  height: 22px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 50%;
  font-size: 11px;
  font-weight: 700;
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--line);
  transition: all 0.25s var(--ease);
}

.vd-step em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
  white-space: nowrap;
  transition: color 0.25s;
}

.vd-step.active .vd-step-dot {
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #fbbf24);
  border-color: transparent;
  box-shadow: 0 0 16px -2px rgba(245, 215, 110, 0.65);
}

.vd-step.active em {
  color: #f5d76e;
  font-weight: 600;
}

.vd-step.done .vd-step-dot {
  color: #f5d76e;
  border-color: rgba(245, 215, 110, 0.5);
  background: rgba(245, 215, 110, 0.12);
}

.vd-step.done em {
  color: var(--text-dim);
}

/* ---------------------------------------------------------------- 主体 */
.vd-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 18px 24px 6px;
}

.vd-error {
  margin-top: 14px;
  font-size: 12.5px;
  color: #fca5a5;
}

/* 套餐列表 */
.vd-plans-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 36px 16px;
  text-align: center;
  color: var(--text-faint);
  font-size: 13px;
}

.vd-empty-icon {
  width: 48px;
  height: 48px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.1);
  border: 1px solid rgba(245, 215, 110, 0.28);
}

.vd-plan-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.vd-plan {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  padding: 14px 16px;
  border-radius: 14px;
  text-align: left;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  transition: border-color 0.2s, background 0.2s, transform 0.2s, box-shadow 0.2s;
}

.vd-plan:hover {
  border-color: rgba(245, 215, 110, 0.4);
  background: rgba(245, 215, 110, 0.05);
}

.vd-plan.recommended {
  border-color: rgba(245, 215, 110, 0.34);
  background: linear-gradient(120deg, rgba(245, 215, 110, 0.1), rgba(255, 255, 255, 0.025));
}

.vd-plan.selected {
  border-color: rgba(245, 215, 110, 0.75);
  background: linear-gradient(120deg, rgba(245, 215, 110, 0.16), rgba(255, 255, 255, 0.04));
  box-shadow: 0 8px 28px -14px rgba(245, 215, 110, 0.6);
}

.vd-plan-radio {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  border-radius: 50%;
  border: 1.5px solid var(--line-strong);
  transition: all 0.2s;
}

.vd-plan-radio.checked {
  border-color: #f5d76e;
  background: radial-gradient(circle, #f5d76e 0 4px, transparent 5px);
  box-shadow: 0 0 12px -2px rgba(245, 215, 110, 0.8);
}

.vd-plan-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.vd-plan-name {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 700;
  color: var(--text);
}

.vd-plan-tag {
  padding: 1px 7px;
  border-radius: 99px;
  font-size: 10px;
  font-weight: 600;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #fbbf24);
}

.vd-plan-desc {
  font-size: 11.5px;
  color: var(--text-faint);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.vd-plan-price {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 3px;
  flex-shrink: 0;
}

.vd-plan-price strong {
  font-size: 18px;
  font-weight: 800;
  color: #f5d76e;
  font-variant-numeric: tabular-nums;
}

.vd-plan-price em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
  text-decoration: line-through;
}

/* 订单信息 */
.vd-order {
  border-radius: 14px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  padding: 6px 16px;
}

.vd-order-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 10px 0;
  font-size: 12.5px;
}

.vd-order-row + .vd-order-row {
  border-top: 1px dashed var(--line);
}

.vd-order-row span {
  color: var(--text-faint);
  flex-shrink: 0;
}

.vd-order-row strong {
  font-weight: 600;
  color: var(--text-dim);
  text-align: right;
  word-break: break-all;
}

.vd-order-row strong.mono {
  font-family: 'SFMono-Regular', Consolas, 'Liberation Mono', monospace;
  font-size: 12px;
  letter-spacing: 0.02em;
}

.vd-order-row strong.amount {
  font-size: 18px;
  font-weight: 800;
  color: #f5d76e;
}

/* 支付区 */
.vd-pay {
  display: flex;
  align-items: center;
  gap: 20px;
  margin-top: 16px;
  padding: 16px;
  border-radius: 16px;
  border: 1px solid rgba(245, 215, 110, 0.2);
  background: linear-gradient(140deg, rgba(245, 215, 110, 0.08), rgba(255, 255, 255, 0.02));
}

.vd-qr {
  position: relative;
  width: 156px;
  height: 156px;
  flex-shrink: 0;
  display: grid;
  grid-template-columns: repeat(21, 1fr);
  grid-template-rows: repeat(21, 1fr);
  padding: 9px;
  border-radius: 13px;
  background: #f7f8ff;
  box-shadow: 0 10px 30px -16px rgba(0, 0, 0, 0.9);
}

.vd-qr-cell {
  background: transparent;
}

.vd-qr-cell.dark {
  background: #0b0d18;
}

.vd-qr-center {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 32px;
  height: 32px;
  transform: translate(-50%, -50%);
  display: grid;
  place-items: center;
  border-radius: 9px;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #fbbf24);
  border: 2px solid #f7f8ff;
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.35);
}

.vd-pay-side {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.vd-pay-tip {
  font-size: 14px;
  font-weight: 700;
  color: var(--text);
}

.vd-pay-note {
  font-size: 11.5px;
  line-height: 1.75;
  color: var(--text-faint);
}

.vd-pay-safe {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  align-self: flex-start;
  padding: 5px 10px;
  border-radius: 99px;
  font-size: 11px;
  color: #f5d76e;
  background: rgba(245, 215, 110, 0.1);
  border: 1px solid rgba(245, 215, 110, 0.28);
}

/* 成功页 */
.vd-success {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 10px;
  padding: 14px 0 6px;
}

.vd-success-icon {
  width: 64px;
  height: 64px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #f5d76e 50%, #fbbf24);
  box-shadow:
    0 0 0 6px rgba(245, 215, 110, 0.12),
    0 18px 44px -16px rgba(245, 215, 110, 0.75);
}

.vd-success h3 {
  margin-top: 4px;
  font-size: 19px;
  font-weight: 800;
  letter-spacing: 0.01em;
}

.vd-success > p {
  font-size: 12.5px;
  color: var(--text-faint);
}

.vd-success-card {
  width: 100%;
  margin-top: 10px;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1px;
  border-radius: 14px;
  overflow: hidden;
  border: 1px solid rgba(245, 215, 110, 0.22);
  background: rgba(245, 215, 110, 0.12);
}

.vd-success-card div {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 14px 16px;
  background: rgba(13, 14, 24, 0.92);
}

.vd-success-card em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.vd-success-card strong {
  font-size: 13.5px;
  font-weight: 700;
  color: #f5d76e;
  word-break: break-all;
}

/* ---------------------------------------------------------------- 底部按钮 */
.vd-foot {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 14px 24px 20px;
  border-top: 1px solid rgba(245, 215, 110, 0.12);
  background: rgba(9, 10, 18, 0.6);
}

/* ---------------------------------------------------------------- 动画 */
.vip-dialog-enter-active,
.vip-dialog-leave-active {
  transition: opacity 0.24s var(--ease);
}

.vip-dialog-enter-active .vip-dialog,
.vip-dialog-leave-active .vip-dialog {
  transition: transform 0.32s var(--ease), opacity 0.24s;
}

.vip-dialog-enter-from,
.vip-dialog-leave-to {
  opacity: 0;
}

.vip-dialog-enter-from .vip-dialog,
.vip-dialog-leave-to .vip-dialog {
  transform: translateY(14px) scale(0.985);
  opacity: 0;
}

/* ---------------------------------------------------------------- 手机端：底部弹出式近全屏 */
@media (max-width: 640px) {
  .vip-dialog-backdrop {
    padding: 0;
    align-items: flex-end;
  }

  .vip-dialog {
    width: 100%;
    max-width: 100%;
    max-height: 92vh;
    max-height: 92dvh;
    border-radius: 24px 24px 0 0;
    border-left: none;
    border-right: none;
    border-bottom: none;
    padding-bottom: env(safe-area-inset-bottom, 0px);
  }

  .vip-dialog-enter-from .vip-dialog,
  .vip-dialog-leave-to .vip-dialog {
    transform: translateY(100%);
    opacity: 1;
  }

  .vd-head {
    padding: 18px 18px 0;
  }

  .vd-title-text h3 {
    font-size: 17px;
  }

  .vd-steps {
    padding: 14px 18px 0;
  }

  .vd-body {
    padding: 14px 18px 4px;
  }

  .vd-plan {
    padding: 13px 14px;
  }

  .vd-plan-desc {
    white-space: normal;
    line-height: 1.5;
  }

  .vd-pay {
    flex-direction: column;
    gap: 14px;
    padding: 16px;
  }

  .vd-qr {
    width: 148px;
    height: 148px;
  }

  .vd-pay-side {
    text-align: center;
    align-items: center;
  }

  .vd-pay-safe {
    align-self: center;
  }

  .vd-foot {
    padding: 12px 18px calc(14px + env(safe-area-inset-bottom, 0px));
  }

  .vd-foot .btn {
    flex: 1;
    height: 46px;
  }

  .vd-success-card {
    grid-template-columns: 1fr;
  }
}
</style>

<style scoped>
/* 支付方式切换：模拟 / 支付宝沙箱 / 微信支付 */
.vd-pay-methods {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-right: auto;
}
.vd-pay-method {
  padding: 6px 14px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  background: transparent;
  color: inherit;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.2s ease;
}
.vd-pay-method.active {
  border-color: rgba(240, 200, 120, 0.9);
  background: rgba(240, 200, 120, 0.14);
  color: #f0c878;
}
.vd-pay-method:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
</style>

<style scoped>
/* 支付宝真实二维码 */
.vd-qr-img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  border-radius: 8px;
  background: #fff;
}
/* 「在电脑上打开收银台」链接按钮 */
.vd-pay-link {
  margin-top: 8px;
  padding: 0;
  border: none;
  background: none;
  color: #f0c878;
  font-size: 13px;
  text-decoration: underline;
  cursor: pointer;
}
</style>

<style scoped>
.vd-qr-svg {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;
  border-radius: 8px;
  overflow: hidden;
}
.vd-qr-svg :deep(svg) {
  width: 100%;
  height: 100%;
  display: block;
}
</style>

<style scoped>
.vd-qr.is-real {
  background: #fff;
  padding: 8px;
  gap: 1px;
}
.vd-qr.is-real .vd-qr-cell {
  background: transparent;
}
.vd-qr.is-real .vd-qr-cell.dark {
  background: #0b0d18;
}
</style>

<style scoped>
.vd-coin-warn { color: #f7b955; font-size: 13px; margin: 6px 0 2px; }

.vd-tier {
  display: inline-flex;
  align-items: center;
  height: 17px;
  padding: 0 6px;
  margin-right: 5px;
  border-radius: 99px;
  font-size: 9.5px;
  font-weight: 800;
  letter-spacing: 0.06em;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #fbbf24);
}

.vd-tier.is-svip {
  color: #1a102b;
  background: linear-gradient(120deg, #f8e7a8, #d8a7ff 60%, #85e6ff);
}
</style>
