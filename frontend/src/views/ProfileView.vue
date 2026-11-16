<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { vipApi } from '@/api/vip'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { useVipStore } from '@/stores/vip'
import { useToastStore } from '@/stores/toast'
import { formatDate } from '@/utils/format'
import { getApiBase, isApiBaseLocked, isNative } from '@/utils/platform'
import QRCode from 'qrcode'
import { walletApi } from '@/api/wallet'
import { socialApi } from '@/api/social'
import { musicApi } from '@/api/music'
import AppIcon from '@/components/AppIcon.vue'
import SignInCard from '@/components/SignInCard.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import VipBadge from '@/components/VipBadge.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import FollowListModal from '@/components/FollowListModal.vue'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const library = useLibraryStore()
const vip = useVipStore()
const toast = useToastStore()

const savingProfile = ref(false)
const uploading = ref(false)
const fileInput = ref(null)
const error = ref('')

const form = ref({
  nickname: '',
  signature: '',
  gender: 'UNKNOWN',
  birthday: ''
})

const stats = computed(() => library.stats)
const joinedAt = computed(() => formatDate(userStore.user?.createTime))

/* ------------------------------------------------------------ 关注 / 粉丝 */
const social = ref({ following: 0, followers: 0, artists: 0, followingTotal: 0 })
const followModal = ref({ open: false, tab: 'following' })

async function loadSocial() {
  // 歌手关注在曲库服务（cre_singer_follow），用户关注在 user 服务，两个接口各取一次
  const [summary, followedArtists] = await Promise.all([
    socialApi.summary().catch(() => null),
    musicApi.followingArtists().catch(() => [])
  ])
  const artistCount = Array.isArray(followedArtists) ? followedArtists.length : 0
  const following = Number(summary?.following || 0)
  social.value = {
    following,
    followers: Number(summary?.followers || 0),
    artists: artistCount,
    // 后端已按人去重（音乐人账号在两张表里都有关注记录时只算一次）
    followingTotal: Number(summary?.followingTotal ?? following + artistCount)
  }
}

/** 名片上的「关注」：关注的人 + 关注的歌手，同一个音乐人只算一次 */
const followingTotal = computed(() => social.value.followingTotal)

/** 点名片上的「关注」「粉丝」数字：打开列表弹窗 */
function openFollows(tab) {
  followModal.value = { open: true, tab }
}
/* ------------------------------------------------------------ 星币钱包 */
const wallet = ref({ balance: 0, transactions: [] })
/* SVC-06 交易：充值订单与退款 */
const walletOrders = ref([])
const refundDialog = ref({ orderId: null, reason: '' })
const refundBusy = ref(false)
const rechargeYuan = ref(6)
const withdrawCoins = ref(100)
const withdrawChannel = ref('ALIPAY')
const withdrawConfirmOpen = ref(false)
const withdrawPending = ref(0)
const walletBusy = ref(false)
const rechargeQr = ref({ text: '', yuan: 0, payAmount: 0, fixedPay: false, payUrl: '', channel: '', orderId: null })
const qrCanvas = ref(null)
const isSandboxAlipay = computed(() => rechargeQr.value.channel === 'ALIPAY'
  && (String(rechargeQr.value.text || '').includes('alipaydev') || String(rechargeQr.value.payUrl || '').includes('alipaydev')))
const walletYuan = computed(() => (Number(wallet.value.balance || 0) / 100).toFixed(2))

/* 签到收益账户（SRS 2.12）：与星币钱包分开记账，只能从这里提现 */
const reward = ref({ balance: 0, totalEarned: 0, transactions: [] })
const rewardYuan = computed(() => (Number(reward.value.balance || 0) / 100).toFixed(2))

async function loadReward() {
  try {
    const data = await walletApi.rewardAccount()
    reward.value = {
      balance: Number(data?.balance || 0),
      totalEarned: Number(data?.totalEarned || 0),
      transactions: Array.isArray(data?.transactions) ? data.transactions : []
    }
  } catch {
    // 未登录或接口异常时保持原值
  }
}

async function loadWallet() {
  loadPromotions()
  loadReward()
  try {
    const data = await walletApi.overview()
    wallet.value = {
      balance: Number(data?.balance || 0),
      transactions: Array.isArray(data?.transactions) ? data.transactions : []
    }
    await loadWalletOrders()
  } catch {
    // 未登录或接口异常时保持原值
  }
}

/** 充值订单（SVC-06）：用于展示状态与申请退款 */
async function loadWalletOrders() {
  try {
    const data = await walletApi.rechargeOrders({ limit: 5 })
    walletOrders.value = Array.isArray(data) ? data : []
  } catch {
    walletOrders.value = []
  }
}

/** 申请退款：7 天内、星币未消费的已支付充值单 */
async function submitRefund() {
  if (refundBusy.value || !refundDialog.value.orderId) return
  refundBusy.value = true
  try {
    await walletApi.refund(refundDialog.value.orderId, refundDialog.value.reason.trim() || undefined)
    toast.success('退款成功，星币已扣回、款项原路退回')
    refundDialog.value = { orderId: null, reason: '' }
    await loadWallet()
  } catch (e) {
    toast.error(e.message || '退款失败')
  } finally {
    refundBusy.value = false
  }
}


/* SRS VIP-01：当前生效的充值赠送活动 */
const rechargePromos = ref([])

async function loadPromotions() {
  try {
    rechargePromos.value = (await walletApi.rechargePromotions()) || []
  } catch {
    rechargePromos.value = []
  }
}
function orderStatusLabel(order) {
  if (order.status === 'PAID') return order.refundStatus === 'SUCCESS' ? '已退款' : '已支付'
  if (order.status === 'REFUNDED') return '已退款'
  if (order.status === 'PENDING') return '待支付'
  return '已取消'
}

async function doRecharge(method) {
  if (walletBusy.value) return
  const yuan = Number(rechargeYuan.value)
  if (!Number.isFinite(yuan) || yuan <= 0) {
    toast.error('请输入正确的充值金额')
    return
  }
  const coins = Math.round(yuan * 100)
  walletBusy.value = true
  try {
    const result = await walletApi.recharge(coins, method)
    // 支付页已生成：先解锁按钮，等待付款期间仍可继续支付 / 取消 / 演示支付
    walletBusy.value = false
    if (method === 'MOCK') {
      toast.success(`充值成功，${coins} 星币已到账`)
      await loadWallet()
      return
    }
    if (result?.qrCode) {
      await presentPayment(result, yuan, method)
      return
    }
    toast.error('未拿到支付地址，请稍后重试')
  } catch (e) {
    toast.error(e.message || '充值失败')
  } finally {
    walletBusy.value = false
  }
}

/** 展示支付方式（二维码 / 沙箱收银台按钮），并开始轮询订单状态 */
async function presentPayment(result, yuan, method) {
  rechargeQr.value = {
    text: result.qrCode,
    yuan,
    // 微信演示模式：实际只扣固定小额（后端下发），订单/星币仍按套餐走
    payAmount: Number(result.payAmount ?? yuan),
    fixedPay: Boolean(result.fixedPayAmount),
    payUrl: result.payUrl || '',
    channel: result.payMethod || method,
    orderId: result.orderId
  }
  await nextTick()
  await drawQr(result.qrCode)
  toast.success(result.payMethod === 'WXPAY' ? '二维码已生成，用微信扫码支付' : '支付页面已生成')
  await waitRechargeArrived(Math.round(yuan * 100), result.orderId)
}

/** 继续支付一笔待支付订单（重新签发支付链接/二维码） */
async function resumePayment(order) {
  if (walletBusy.value) return
  const method = order.channel || 'ALIPAY'
  walletBusy.value = true
  try {
    const result = await walletApi.payRecharge(order.id, method)
    walletBusy.value = false
    if (!result?.qrCode) {
      toast.error('订单已失效，请重新充值')
      await loadWallet()
      return
    }
    await presentPayment(result, Number(order.amount || 0), method)
  } catch (e) {
    toast.error(e.message || '继续支付失败')
  } finally {
    walletBusy.value = false
  }
}

/** 沙箱演示支付：直接把这笔待支付订单置为已支付（仅沙箱环境可用） */
async function sandboxDemoPay(order) {
  if (walletBusy.value) return
  walletBusy.value = true
  try {
    const result = await walletApi.sandboxSettle(order.id)
    const got = result?.coins || order.coins
    toast.success('演示支付成功，' + got + ' 星币已到账')
    rechargeQr.value = { text: '', yuan: 0, payAmount: 0, fixedPay: false, payUrl: '', channel: '', orderId: null }
    await loadWallet()
  } catch (e) {
    toast.error(e.message || '演示支付失败')
  } finally {
    walletBusy.value = false
  }
}
/** 取消一笔待支付订单 */
async function cancelOrder(order) {
  if (walletBusy.value) return
  walletBusy.value = true
  try {
    await walletApi.cancelRecharge(order.id)
    toast.success('订单已取消')
    if (rechargeQr.value.orderId === order.id) rechargeQr.value = { text: '', yuan: 0, payAmount: 0, fixedPay: false, payUrl: '', channel: '', orderId: null }
    await loadWallet()
  } catch (e) {
    toast.error(e.message || '取消失败')
  } finally {
    walletBusy.value = false
  }
}

/**
 * 用 canvas 精确绘制二维码。
 *
 * <p>之前是用 CSS grid 铺 span（每个格子之间还有 1px gap、总宽 148px 导致模块尺寸不是整数），
 * 画出来的图案格子宽窄不一，微信/支付宝扫不出来。canvas 按模块整数像素绘制，
 * 再加 2 个模块宽的白边（静区），才能保证真机可扫。</p>
 */
async function drawQr(text) {
  const canvas = qrCanvas.value
  if (!canvas) return
  try {
    const dpr = window.devicePixelRatio || 1
    // 目标显示尺寸：手机窄屏时缩小，桌面 180px 左右
    const targetCss = Math.min(180, Math.max(120, Math.round(window.innerWidth * 0.42)))
    const modules = QRCode.create(text, { errorCorrectionLevel: 'M' }).modules.size
    const total = modules + 4 // margin=2 各边，共 4 个模块
    // 关键：模块必须落在整数像素上，否则缩放后格子宽窄不一，扫码器识别不了
    const scale = Math.max(2, Math.floor((targetCss * dpr) / total))
    const px = total * scale
    await QRCode.toCanvas(canvas, text, {
      errorCorrectionLevel: 'M',
      margin: 2,
      width: px,
      color: { dark: '#0b0d18ff', light: '#ffffffff' }
    })
    // 覆盖 toCanvas 写入的内联 300px，按整数比例显示
    canvas.style.width = Math.round(px / dpr) + 'px'
    canvas.style.height = Math.round(px / dpr) + 'px'
  } catch (e) {
    toast.error('二维码绘制失败：' + (e.message || '未知错误'))
  }
}

async function waitRechargeArrived(coins, orderId) {
  const before = Number(wallet.value.balance || 0)
  for (let i = 0; i < 40; i++) {
    await new Promise((resolve) => setTimeout(resolve, 3000))
    // 优先查订单状态：微信单会由后端主动查单补单（本机没有公网回调也能到账）
    if (orderId) {
      try {
        const status = await walletApi.rechargeStatus(orderId)
        if (status?.status === 'PAID') {
          rechargeQr.value = { text: '', yuan: 0, payAmount: 0, fixedPay: false, payUrl: '', channel: '', orderId: null }
          toast.success(`充值成功，${coins} 星币已到账`)
          await loadWallet()
          return
        }
      } catch {
        // 查单失败不影响继续轮询余额
      }
    }
    await loadWallet()
    if (Number(wallet.value.balance || 0) >= before + coins) {
      rechargeQr.value = { text: '', yuan: 0, payAmount: 0, fixedPay: false, payUrl: '', channel: '', orderId: null }
      toast.success(`充值成功，${coins} 星币已到账`)
      return
    }
  }
  toast.error('还没收到充值结果，稍后在流水里确认')
}

async function doWithdraw() {
  if (walletBusy.value) return
  const coins = Number(withdrawCoins.value)
  if (!Number.isFinite(coins) || coins <= 0) {
    toast.error('请输入正确的提现星币数')
    return
  }
  if (coins < 100) {
    toast.error('签到收益提现至少 100 星币（≈ ¥1.00）')
    return
  }
  if (coins % 100 !== 0) {
    toast.error('提现数量必须是 100 星币的整数倍')
    return
  }
  if (coins > Number(reward.value.balance || 0)) {
    toast.error('签到收益余额不足（充值星币不能提现）')
    return
  }
  // 提现前先确认已绑定收款账户；没有则提醒并滚动到绑定表单
  if (!payoutAccounts.value.length) await loadPayoutAccounts()
  if (!payoutAccounts.value.length) {
    toast.error('请先绑定收款账户，再申请提现')
    setTimeout(() => {
      document.getElementById('payout-card')?.scrollIntoView({ behavior: 'smooth', block: 'center' })
    }, 100)
    return
  }
  withdrawPending.value = coins
  withdrawConfirmOpen.value = true
}

/** 确认提现：扣签到收益余额并生成提现单 */
async function confirmWithdraw() {
  if (walletBusy.value || !withdrawPending.value) return
  walletBusy.value = true
  try {
    await walletApi.withdraw(withdrawPending.value, withdrawChannel.value)
    toast.success('提现申请已提交（从签到收益扣减），等待平台打款')
    withdrawConfirmOpen.value = false
    await loadWallet()
  } catch (e) {
    toast.error(e.message || '提现失败')
  } finally {
    walletBusy.value = false
  }
}
const isNativeApp = isNative()
const apiBase = getApiBase()
// release 版 APK 内置并锁定服务器地址，这里不给修改入口
const serverLocked = isApiBaseLocked()

/* ---------------------------------------------------------------- VIP 会员 */
const vipBadgeType = computed(() => vip.badgeType)
const roleLabel = computed(() => {
  const role = userStore.user?.role
  if (role === 'ADMIN') return '管理员'
  if (role === 'TESTER') return '内测账号'
  // 歌手就是多了一个音乐人身份的平台用户
  if (role === 'ARTIST') return '歌手'
  return '普通用户'
})
const vipStatusText = computed(() => {
  if (vip.active) return vip.isExperience ? '体验 VIP' : 'VIP 会员'
  if (vip.isExpired) return 'VIP 已过期'
  return '未开通 VIP'
})
const vipExpireLabel = computed(() => vip.expireTime || '未开通')
const vipDaysLabel = computed(() => {
  if (vip.active) return `${vip.remainingDays} 天`
  if (vip.isExpired) return `已过期 ${vip.expiredDays} 天`
  return '—'
})

/* ------------------------------------------------- 内测：免费续费 / 模拟过期 */
const TESTER_PRESETS = [1, 7, 30, 90, 365]
const testerDays = ref(30)
const testerRenewing = ref(false)
const testerExpiring = ref(false)
const testerDaysText = computed(() => {
  const value = Math.round(Number(testerDays.value))
  if (!Number.isFinite(value)) return 30
  return Math.min(3650, Math.max(1, value))
})

function normalizeTesterDays() {
  testerDays.value = testerDaysText.value
}

function pickTesterDays(days) {
  testerDays.value = days
}

async function renewForTest() {
  if (testerRenewing.value || testerExpiring.value) return
  normalizeTesterDays()
  testerRenewing.value = true
  try {
    const status = await vipApi.testRenew(testerDaysText.value)
    if (status) vip.applyStatus(status)
    toast.success(`已免费续费 ${testerDaysText.value} 天，${status?.remainingText || '会员权益已更新'}`)
    await userStore.fetchMe()
    await vip.fetchStatus()
  } catch (e) {
    toast.error(e.message || '续费测试失败')
  } finally {
    testerRenewing.value = false
  }
}

async function expireForTest() {
  if (testerRenewing.value || testerExpiring.value) return
  testerExpiring.value = true
  try {
    const status = await vipApi.testExpire()
    if (status) vip.applyStatus(status)
    await userStore.fetchMe()
    await vip.fetchStatus()
    // 强制弹出全局「VIP 已过期」询问弹窗（App.vue 挂载 VipExpiryPrompt）
    vip.maybePromptExpired(true)
    toast.info('已模拟 VIP 过期，已弹出续费询问')
  } catch (e) {
    toast.error(e.message || '模拟过期失败')
  } finally {
    testerExpiring.value = false
  }
}

const maskedPhone = computed(() => maskPhone(userStore.user?.phone))
const maskedEmail = computed(() => maskEmail(userStore.user?.email))

function maskPhone(phone) {
  if (!phone) return '未绑定'
  return phone.length >= 7 ? `${phone.slice(0, 3)}****${phone.slice(-4)}` : phone
}

function maskEmail(email) {
  if (!email) return '未绑定'
  const at = email.indexOf('@')
  if (at <= 0) return email
  const name = email.slice(0, at)
  return `${name.length <= 2 ? name.slice(0, 1) : name.slice(0, 2)}***${email.slice(at)}`
}

// 用验证码登录自动建号的账号从没设置过密码（后端 hasPassword === false）。
// 这里必须和「隐私与安全设置」页用同一判定，否则会一直显示“已设置”。
const passwordSet = computed(() => userStore.user?.hasPassword !== false)
const passwordLabel = computed(() => {
  if (!userStore.user) return '加载中…'
  return passwordSet.value ? '已设置 · 建议定期更换' : '未设置 · 建议设置登录密码'
})

function changeServer() {
  if (serverLocked) return
  userStore.clear()
  library.reset()
  vip.reset()
  router.push('/setup')
}

function fillForm(user) {
  if (!user) return
  form.value = {
    nickname: user.nickname || '',
    signature: user.signature || '',
    gender: user.gender || 'UNKNOWN',
    birthday: user.birthday || ''
  }
}

async function saveProfile() {
  error.value = ''
  if (!form.value.nickname.trim()) {
    error.value = '昵称不能为空'
    return
  }
  savingProfile.value = true
  try {
    await userStore.updateProfile({
      nickname: form.value.nickname.trim(),
      signature: form.value.signature.trim(),
      gender: form.value.gender,
      birthday: form.value.birthday || null
    })
    toast.success('个人资料已更新')
  } catch (e) {
    error.value = e.message || '保存失败'
  } finally {
    savingProfile.value = false
  }
}

function pickAvatar() {
  fileInput.value?.click()
}

async function onFileChange(event) {
  const file = event.target.files?.[0]
  if (!file) return
  if (!/^image\/(jpeg|png|webp|gif)$/.test(file.type)) {
    toast.error('仅支持 jpg / png / webp / gif 图片')
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    toast.error('图片大小不能超过 5MB')
    return
  }
  uploading.value = true
  try {
    await userStore.uploadAvatar(file)
    toast.success('头像已更新')
  } catch (e) {
    toast.error(e.message || '上传失败')
  } finally {
    uploading.value = false
    event.target.value = ''
  }
}

async function logout() {
  await userStore.logout()
  library.reset()
  vip.reset()
  toast.success('已退出登录')
  router.push('/')
}

/* ------------------------------------------------- 收款账户绑定（SVC-01） */
const PAYOUT_CHANNELS = [
  { value: 'ALIPAY', label: '支付宝' },
  { value: 'WECHAT', label: '微信' },
  { value: 'BANK', label: '银行卡' }
]
const payoutAccounts = ref([])
const payoutForm = ref({ channel: 'ALIPAY', accountName: '', accountNo: '', bankName: '' })
const payoutBusy = ref(false)

function payoutChannelLabel(value) {
  return PAYOUT_CHANNELS.find((c) => c.value === value)?.label || value
}

async function loadPayoutAccounts() {
  try {
    payoutAccounts.value = (await walletApi.payoutAccounts()) || []
  } catch {
    /* 未登录或异常时静默 */
  }
}

async function bindPayout() {
  if (payoutBusy.value) return
  const form = payoutForm.value
  if (!form.accountName.trim()) {
    toast.error('请填写收款人姓名')
    return
  }
  if (!form.accountNo.trim()) {
    toast.error('请填写收款账号')
    return
  }
  if (form.channel === 'BANK' && !form.bankName.trim()) {
    toast.error('请填写开户行（演示用途，随便填也行）')
    return
  }
  payoutBusy.value = true
  try {
    await walletApi.bindPayoutAccount({
      channel: form.channel,
      accountName: form.accountName.trim(),
      accountNo: form.accountNo.trim(),
      bankName: form.channel === 'BANK' ? form.bankName.trim() : ''
    })
    toast.success('收款账户绑定成功')
    payoutForm.value = { channel: form.channel, accountName: '', accountNo: '', bankName: '' }
    await loadPayoutAccounts()
  } catch (e) {
    toast.error(e.message || '绑定失败')
  } finally {
    payoutBusy.value = false
  }
}

async function unbindPayout(account) {
  if (payoutBusy.value) return
  payoutBusy.value = true
  try {
    await walletApi.removePayoutAccount(account.id)
    toast.success('已解绑收款账户')
    await loadPayoutAccounts()
  } catch (e) {
    toast.error(e.message || '解绑失败')
  } finally {
    payoutBusy.value = false
  }
}

onMounted(async () => {
  loadWallet()
  // 从支付弹窗「去充值星币」跳过来时，自动滚到星币钱包
  if (route.query.wallet) {
    setTimeout(() => document.getElementById('wallet-card')?.scrollIntoView({ behavior: 'smooth', block: 'start' }), 300)
  }
  loadPayoutAccounts()
  loadSocial()
  const user = await userStore.fetchMe()
  fillForm(user || userStore.user)
  library.loadStats()
  // 先用用户信息本地推导 VIP 状态，再拉取精确状态（剩余天数/过期天数/内测身份）
  vip.applyStatusFromUser(user || userStore.user)
  vip.fetchStatus()
})
</script>

<template>
  <div class="profile-page page">
    <div class="container">
      <header class="profile-head">
        <p class="eyebrow">PROFILE · 个人中心</p>
        <h1>管理你的音乐身份</h1>
      </header>

      <div class="profile-grid">
        <!-- 左侧名片 -->
        <aside class="profile-card glass">
          <div class="avatar-wrap" :class="{ 'is-vip': vip.active && vip.level < 2 }" @click="pickAvatar">
            <UserAvatar :src="userStore.avatar" :name="userStore.displayName" :size="112" ring :vip-type="vip.active ? (vip.status?.vipType || userStore.user?.vipType) : ''" />
            <span class="avatar-mask">
              <AppIcon name="camera" :size="20" />
              <em>{{ uploading ? '上传中…' : '更换头像' }}</em>
            </span>
            <input id="avatar-file" name="avatar" ref="fileInput" type="file" accept="image/jpeg,image/png,image/webp,image/gif" hidden @change="onFileChange" />
          </div>

          <div class="card-name-row">
            <h2 class="card-name">{{ userStore.displayName }}</h2>
            <VipBadge v-if="vipBadgeType" :type="vipBadgeType" size="md" />
          </div>
          <p class="card-username">@{{ userStore.user?.username }}</p>
          <p class="card-signature">{{ userStore.user?.signature || '这个人还没有留下签名，先听首歌吧～' }}</p>

          <div class="card-stats">
            <div>
              <strong>{{ stats.favoriteCount }}</strong>
              <em>收藏</em>
            </div>
            <div>
              <strong>{{ stats.playlistCount }}</strong>
              <em>歌单</em>
            </div>
            <div>
              <strong>{{ stats.playlistSongCount }}</strong>
              <em>收录</em>
            </div>
            <button type="button" class="stat-click" title="查看我关注的人和歌手" @click="openFollows('following')">
              <strong>{{ followingTotal }}</strong>
              <em>关注</em>
            </button>
            <button type="button" class="stat-click" title="查看我的粉丝" @click="openFollows('followers')">
              <strong>{{ social.followers }}</strong>
              <em>粉丝</em>
            </button>
          </div>

          <div class="card-meta">
            <div><span>用户 ID</span><strong>{{ userStore.user?.userNo || '—' }}</strong></div>
            <div><span>用户名</span><strong>{{ userStore.user?.username }}</strong></div>
            <div><span>角色</span><strong>{{ roleLabel }}</strong></div>
            <div><span>加入时间</span><strong>{{ joinedAt || '—' }}</strong></div>
            <div><span>账号状态</span><strong class="ok">正常</strong></div>
          </div>

          <button class="btn btn-ghost btn-sm card-logout" @click="logout">
            <AppIcon name="logout" :size="15" />
            退出登录
          </button>
        </aside>

        <!-- 右侧表单 -->
        <div class="profile-forms">
          <!-- 每日签到（SRS 2.12 UC-MSG-02） -->
          <SignInCard @signed="loadWallet" />
          <section class="form-card glass">
            <header class="form-head">
              <div>
                <h3>基础资料</h3>
                <p>修改昵称、签名与生日，让主页更像你</p>
              </div>
              <AppIcon name="edit" :size="18" class="form-icon" />
            </header>

            <div class="form-grid">
              <div class="field">
                <label class="field-label" for="profile-nickname">昵称</label>
                <input id="profile-nickname" name="nickname" v-model="form.nickname" class="input" maxlength="20" placeholder="展示在主页的名字" />
              </div>
              <div class="field">
                <label class="field-label" for="profile-gender">性别</label>
                <select id="profile-gender" name="gender" v-model="form.gender" class="input">
                  <option value="UNKNOWN">保密</option>
                  <option value="MALE">男</option>
                  <option value="FEMALE">女</option>
                </select>
              </div>
              <div class="field full">
                <label class="field-label" for="profile-signature">个性签名</label>
                <textarea id="profile-signature" name="signature" v-model="form.signature" class="input" rows="2" maxlength="200" placeholder="一句话介绍自己" />
              </div>
              <div class="field">
                <label class="field-label" for="profile-birthday">生日</label>
                <input id="profile-birthday" name="birthday" v-model="form.birthday" class="input" type="date" />
              </div>
            </div>

            <p v-if="error" class="form-error">{{ error }}</p>

            <div class="form-actions">
              <button class="btn btn-primary btn-sm" :disabled="savingProfile" @click="saveProfile">
                {{ savingProfile ? '保存中…' : '保存修改' }}
              </button>
            </div>
          </section>

          <!-- VIP 会员信息卡 -->
          <section class="form-card glass vip-info-card">
            <header class="form-head">
              <div>
                <h3>VIP 会员</h3>
                <p>会员身份、到期时间与续费入口</p>
              </div>
              <AppIcon name="crown" :size="18" class="form-icon form-icon-gold" />
            </header>

            <div class="vip-info-body">
              <div class="vip-info-status">
                <span class="vip-info-mark"><AppIcon name="crown" :size="20" /></span>
                <div class="vip-info-meta">
                  <div class="vip-info-title">
                    <strong>{{ vipStatusText }}</strong>
                    <VipBadge v-if="vipBadgeType" :type="vipBadgeType" size="sm" />
                  </div>
                  <p>{{ vip.remainingText }}</p>
                </div>
              </div>

              <div class="vip-info-grid">
                <div>
                  <em>到期时间</em>
                  <strong>{{ vipExpireLabel }}</strong>
                </div>
                <div>
                  <em>会员剩余</em>
                  <strong>{{ vipDaysLabel }}</strong>
                </div>
              </div>

              <button class="btn btn-gold vip-info-btn" @click="router.push('/vip')">
                <AppIcon name="gem" :size="16" />
                {{ vip.active ? '立即续费' : '开通 VIP' }}
              </button>
            </div>
          </section>

          <!-- 好友与私信 -->
          <section class="form-card glass">
            <header class="form-head">
              <div>
                <h3>好友与私信</h3>
                <p>互相关注即为好友，好友私信无限制；还能开个房间一起听歌</p>
              </div>
              <AppIcon name="heart" :size="18" class="form-icon" />
            </header>
            <div class="form-actions">
              <button class="btn btn-primary btn-sm" @click="router.push('/social')">
                <AppIcon name="heart" :size="15" />
                进入好友与私信
              </button>
              <button class="btn btn-ghost btn-sm" @click="router.push('/together')">
                <AppIcon name="music" :size="15" />
                一起听歌
              </button>
            </div>
          </section>

          <!-- 星币钱包 -->
          <section id="wallet-card" class="form-card glass">
            <header class="form-head">
              <div>
                <h3>星币钱包</h3>
                <p>1 元 = 100 星币 · 支付宝/微信充值，星币可用于开通会员</p>
            <p v-if="rechargePromos.length" class="wallet-promo">
              <AppIcon name="sparkles" :size="13" />
              {{ rechargePromos.map((p) => `充 ${p.minCoins} 送 ${p.bonusCoins}`).join(' · ') }}
            </p>
              </div>
              <AppIcon name="gem" :size="18" class="form-icon form-icon-gold" />
            </header>
            <div class="wallet-balance">
              <span class="wallet-coin">✦</span>
              <strong>{{ wallet.balance }}</strong>
              <em>星币 ≈ ¥{{ walletYuan }}</em>
            </div>
            <div class="wallet-balance reward-balance">
              <span class="wallet-coin">🎁</span>
              <strong>{{ reward.balance }}</strong>
              <em>签到收益（可提现）≈ ¥{{ rewardYuan }} · 累计 {{ reward.totalEarned }}</em>
            </div>
            <p class="wallet-hint faint">星币余额仅用于消费（会员 / 打赏 / 购曲），不能提现；签到收益单独记账，只能从收益余额提现。</p>
            <div v-if="rechargeQr.text" class="wallet-qr-box">
              <!-- 沙箱环境下二维码扫不动（沙箱 App 不认这类链接），直接给收银台按钮 -->
              <canvas v-if="!isSandboxAlipay" ref="qrCanvas" class="wallet-qr-canvas" width="300" height="300" />
              <div class="wallet-qr-side">
                <strong>
                  {{ rechargeQr.channel === 'WXPAY' ? '用微信扫码支付' : isSandboxAlipay ? '支付宝沙箱收银台' : '用支付宝扫码支付' }}
                  ¥{{ (rechargeQr.payAmount || rechargeQr.yuan).toFixed(2) }}
                </strong>
                <p v-if="rechargeQr.channel === 'WXPAY'">
                  <span v-if="rechargeQr.fixedPay" class="wallet-fixed-pay">
                    演示模式：微信固定支付 ¥{{ rechargeQr.payAmount.toFixed(2) }}，{{ Math.round(rechargeQr.yuan * 100) }} 星币照常到账。
                  </span>
                  付完星币自动到账；用手机微信扫一扫，电脑端不能直接付款。
                </p>
                <p v-else-if="isSandboxAlipay">点下面按钮打开收银台，用沙箱买家账号 + 支付密码付款。</p>
                <p v-else>付完星币自动到账；不方便扫码可以点下面的链接在电脑上打开收银台。</p>
                <a
                  v-if="rechargeQr.payUrl"
                  class="wallet-pay-link"
                  :class="{ primary: isSandboxAlipay }"
                  :href="rechargeQr.payUrl"
                  target="_blank"
                  rel="noopener"
                >
                  {{ isSandboxAlipay ? '打开支付宝收银台付款' : '在电脑上打开收银台' }}
                </a>
                <button
                  v-if="isSandboxAlipay && rechargeQr.orderId"
                  class="btn btn-ghost btn-sm wallet-demo-pay"
                  :disabled="walletBusy"
                  @click="sandboxDemoPay({ id: rechargeQr.orderId, coins: Math.round(rechargeQr.yuan * 100) })"
                >
                  演示：模拟支付成功
                </button>
              </div>
            </div>
            <div class="wallet-row">
              <label for="wallet-recharge-yuan">充值</label>
              <input id="wallet-recharge-yuan" name="rechargeYuan" v-model.number="rechargeYuan" type="number" min="0.01" step="1" class="wallet-input" />
              <span class="wallet-unit">元（={{ Math.round((Number(rechargeYuan) || 0) * 100) }} 星币）</span>
              <button class="btn btn-primary btn-sm" :disabled="walletBusy" @click="doRecharge('ALIPAY')">支付宝</button>
              <button class="btn btn-ghost btn-sm" :disabled="walletBusy" @click="doRecharge('WXPAY')">微信</button>
              <button class="btn btn-ghost btn-sm" :disabled="walletBusy" @click="doRecharge('MOCK')">模拟</button>
            </div>
            <div class="wallet-row">
              <label for="wallet-withdraw-coins">签到收益提现</label>
              <input id="wallet-withdraw-coins" name="withdrawCoins" v-model.number="withdrawCoins" type="number" min="100" step="100" class="wallet-input" />
              <span class="wallet-unit">星币（100 起提、100 的倍数；可提 {{ reward.balance }}，≈¥{{ (Math.max(Number(withdrawCoins) || 0, 0) / 100).toFixed(2) }}）</span>
              <select id="wallet-withdraw-channel" name="withdrawChannel" v-model="withdrawChannel" class="wallet-select">
                <option value="ALIPAY">提到支付宝</option>
                <option value="WXPAY">提到微信</option>
              </select>
              <button class="btn btn-ghost btn-sm" :disabled="walletBusy" @click="doWithdraw">申请提现</button>
            </div>
            <ul v-if="wallet.transactions.length" class="wallet-tx">
              <li v-for="tx in wallet.transactions.slice(0, 5)" :key="tx.id">
                <span>{{ tx.remark || tx.changeType }}</span>
                <em :class="{ plus: tx.coins > 0 }">{{ tx.coins > 0 ? '+' : '' }}{{ tx.coins }}</em>
                <span class="wallet-time">{{ tx.createTime }}</span>
              </li>
            </ul>
            <p v-else class="wallet-empty">还没有星币流水，充值后可用星币开通会员</p>

            <!-- 充值订单与退款（SVC-06） -->
            <div v-if="walletOrders.length" class="wallet-orders">
              <p class="wallet-orders-head">最近充值订单</p>
              <ul class="wallet-tx">
                <li v-for="order in walletOrders" :key="order.id" class="wallet-order">
                  <span>
                    {{ order.coins }} 星币 · ¥{{ Number(order.amount || 0).toFixed(2) }}
                    <em class="wallet-order-status" :class="{ refunded: order.status === 'REFUNDED' }">
                      {{ orderStatusLabel(order) }}
                    </em>
                  </span>
                  <span class="wallet-time">{{ (order.payTime || order.createTime || '').slice(5, 16) }}</span>
                  <template v-if="order.status === 'PENDING'">
                    <button
                      class="btn btn-primary btn-sm wallet-refund"
                      :disabled="walletBusy"
                      @click="resumePayment(order)"
                    >
                      继续支付
                    </button>
                    <button
                      class="btn btn-ghost btn-sm"
                      :disabled="walletBusy"
                      @click="cancelOrder(order)"
                    >
                      取消
                    </button>
                  </template>
                  <button
                    v-else-if="order.refundable"
                    class="btn btn-ghost btn-sm wallet-refund"
                    @click="refundDialog = { orderId: order.id, reason: '' }"
                  >
                    退款
                  </button>
                </li>
              </ul>
            </div>

            <!-- 退款原因 -->
            <div v-if="refundDialog.orderId" class="wallet-refund-box">
              <p>退款会扣回该笔充值的星币，款项原路退回（7 天内、星币未消费才可退）。</p>
              <input
                id="wallet-refund-reason"
                v-model="refundDialog.reason"
                name="refundReason"
                class="wallet-input"
                maxlength="60"
                placeholder="退款原因（可不填）"
              />
              <button class="btn btn-primary btn-sm" :disabled="refundBusy" @click="submitRefund">
                {{ refundBusy ? '退款中…' : '确认退款' }}
              </button>
              <button class="btn btn-ghost btn-sm" @click="refundDialog = { orderId: null, reason: '' }">取消</button>
            </div>
          </section>
          <!-- 收款账户绑定 -->
          <section id="payout-card" class="form-card glass">
            <header class="form-head">
              <div>
                <h3>收款账户</h3>
                <p>绑定支付宝 / 微信 / 银行卡收款账户（每渠道仅一个，账号脱敏展示）</p>
              </div>
              <AppIcon name="user" :size="18" class="form-icon" />
            </header>

            <ul v-if="payoutAccounts.length" class="payout-list">
              <li v-for="account in payoutAccounts" :key="account.id" class="payout-row">
                <span class="payout-channel">{{ payoutChannelLabel(account.channel) }}</span>
                <div class="payout-meta">
                  <strong>{{ account.accountName }} · {{ account.maskedAccountNo }}</strong>
                  <em v-if="account.bankName">{{ account.bankName }}</em>
                </div>
                <span v-if="account.isDefault" class="payout-badge">默认</span>
                <button class="btn btn-ghost btn-sm payout-remove" @click="unbindPayout(account)">解绑</button>
              </li>
            </ul>
            <p v-else class="wallet-empty">还没有绑定收款账户</p>

            <p class="payout-tip">
              <AppIcon name="shield" :size="13" />
              需先完成实名认证，收款人姓名须与实名一致；每个渠道仅可绑定一个账户。
            </p>

            <div class="payout-form">
              <select v-model="payoutForm.channel" class="wallet-select" aria-label="收款渠道">
                <option v-for="channel in PAYOUT_CHANNELS" :key="channel.value" :value="channel.value">
                  {{ channel.label }}
                </option>
              </select>
              <input
                v-model="payoutForm.accountName"
                type="text"
                maxlength="32"
                placeholder="收款人姓名"
                class="wallet-input"
                aria-label="收款人姓名"
              />
              <input
                v-model="payoutForm.accountNo"
                type="text"
                maxlength="64"
                :placeholder="payoutForm.channel === 'BANK' ? '银行卡号' : '账号 / 手机号'"
                class="wallet-input"
                aria-label="收款账号"
              />
              <input
                v-if="payoutForm.channel === 'BANK'"
                v-model="payoutForm.bankName"
                type="text"
                maxlength="64"
                placeholder="开户行（演示用途）"
                class="wallet-input"
                aria-label="开户行"
              />
              <button class="btn btn-primary btn-sm" :disabled="payoutBusy" @click="bindPayout">绑定</button>
            </div>
          </section>
          <section class="form-card glass">
            <header class="form-head">
              <div>
                <h3>账号与安全</h3>
                <p>密码、手机号与邮箱统一在隐私安全设置中管理</p>
              </div>
              <AppIcon name="shield" :size="18" class="form-icon" />
            </header>

            <div class="security-rows">
              <div class="security-row">
                <span class="security-icon"><AppIcon name="phone" :size="15" /></span>
                <div class="security-meta">
                  <em>手机号</em>
                  <strong>{{ maskedPhone }}</strong>
                </div>
              </div>
              <div class="security-row">
                <span class="security-icon"><AppIcon name="mail" :size="15" /></span>
                <div class="security-meta">
                  <em>邮箱</em>
                  <strong>{{ maskedEmail }}</strong>
                </div>
              </div>
              <div class="security-row">
                <span class="security-icon"><AppIcon name="lock" :size="15" /></span>
                <div class="security-meta">
                  <em>登录密码</em>
                  <strong>{{ passwordLabel }}</strong>
                </div>
              </div>
            </div>

            <div class="form-actions">
              <button class="btn btn-primary btn-sm" @click="router.push('/settings')">
                <AppIcon name="settings" :size="15" />
                前往隐私与安全设置
              </button>
            </div>
          </section>

          <section v-if="isNativeApp" class="form-card glass">
            <header class="form-head">
              <div>
                <h3>移动端设置</h3>
                <p>{{ serverLocked ? '服务器地址已随 App 内置，无需配置' : 'App 通过局域网访问电脑上的幻乐服务' }}</p>
              </div>
              <AppIcon name="disc" :size="18" class="form-icon" />
            </header>
            <div class="server-row">
              <div class="server-info">
                <span class="faint">当前服务器</span>
                <strong>{{ apiBase || '未配置' }}</strong>
              </div>
              <button v-if="!serverLocked" class="btn btn-ghost btn-sm" @click="changeServer">修改服务器地址</button>
            </div>
            <p class="server-hint">
              <template v-if="serverLocked">地址由管理员在打包时指定，不能修改；如需更换请联系管理员重新发布 App。</template>
              <template v-else>修改服务器后需要重新登录（登录状态与服务器绑定）。</template>
            </p>
          </section>

          <!-- 内测：VIP 续费测试（仅 TESTER 可见） -->
          <section v-if="vip.status?.isTester" class="form-card glass tester-card">
            <header class="form-head">
              <div>
                <h3>VIP 续费测试（仅内测账号）</h3>
                <p>免费叠加会员天数，或模拟会员过期以验证全局过期提醒；数据会真实写入当前账号</p>
              </div>
              <AppIcon name="settings" :size="18" class="form-icon form-icon-gold" />
            </header>

            <div class="tester-body">
              <div class="tester-field">
                <label class="field-label" for="tester-renew-days">续费天数（1 - 3650）</label>
                <div class="tester-input-line">
                  <input
                  id="tester-renew-days"
                  name="testerRenewDays"
                  v-model.number="testerDays"
                    class="input tester-input"
                    type="number"
                    inputmode="numeric"
                    min="1"
                    max="3650"
                    step="1"
                    @blur="normalizeTesterDays"
                  />
                  <span class="tester-unit">天</span>
                </div>
              </div>

              <div class="tester-chips">
                <button
                  v-for="day in TESTER_PRESETS"
                  :key="day"
                  class="chip"
                  :class="{ active: Number(testerDays) === day }"
                  @click="pickTesterDays(day)"
                >
                  {{ day }} 天
                </button>
              </div>

              <div class="tester-actions">
                <button class="btn btn-gold" :disabled="testerRenewing || testerExpiring" @click="renewForTest">
                  <AppIcon name="plus" :size="16" />
                  {{ testerRenewing ? '续费中…' : `免费续费 ${testerDaysText} 天` }}
                </button>
                <button
                  class="btn btn-tester-danger"
                  :disabled="testerRenewing || testerExpiring"
                  @click="expireForTest"
                >
                  <AppIcon name="clock" :size="16" />
                  {{ testerExpiring ? '处理中…' : '模拟 VIP 过期' }}
                </button>
              </div>

              <p class="tester-hint">
                提示：模拟过期后会强制弹出「VIP 已过期」询问弹窗，用于验证续费引导流程（课程演示，不会产生真实扣费）。
              </p>
            </div>
          </section>
        </div>
      </div>
    </div>
    <FollowListModal
      v-model="followModal.open"
      :user-id="userStore.user?.id"
      :tab="followModal.tab"
      :following-count="followingTotal"
      :follower-count="social.followers"
      @changed="loadSocial"
    />
    <ConfirmDialog
      v-model="withdrawConfirmOpen"
      title="确认提现"
      :message="`确认从签到收益提现 ${withdrawPending} 星币（≈ ¥${(withdrawPending / 100).toFixed(2)}）到${withdrawChannel === 'WXPAY' ? '微信' : '支付宝'}？提交后等待平台打款。`"
      confirm-text="确认提现"
      :loading="walletBusy"
      @confirm="confirmWithdraw"
    />
  </div>
</template>

<style scoped>
.profile-head {
  padding: 22px 0 32px;
}

.eyebrow {
  font-size: 10.5px;
  letter-spacing: 0.32em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.profile-head h1 {
  margin-top: 14px;
  font-size: clamp(26px, 3.2vw, 36px);
  font-weight: 800;
  letter-spacing: -0.02em;
}

.profile-grid {
  display: grid;
  grid-template-columns: 320px 1fr;
  gap: 26px;
  align-items: start;
}

.profile-card {
  padding: 30px 24px 24px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  position: sticky;
  top: calc(var(--header-height) + 24px);
}

.avatar-wrap {
  position: relative;
  border-radius: 50%;
  cursor: pointer;
  /* 不要 hidden：SVIP 极光挂件需要在头像外圈发光 */
  overflow: visible;
}

.avatar-mask {
  position: absolute;
  inset: 0;
  border-radius: 50%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  background: rgba(4, 6, 14, 0.66);
  color: #fff;
  opacity: 0;
  transition: opacity 0.25s;
}

.avatar-mask em {
  font-style: normal;
  font-size: 11px;
}

.avatar-wrap:hover .avatar-mask {
  opacity: 1;
}

.card-name {
  margin-top: 18px;
  font-size: 20px;
  font-weight: 700;
}

.card-username {
  margin-top: 5px;
  font-size: 12px;
  color: var(--text-faint);
}

.card-signature {
  margin-top: 14px;
  font-size: 12.5px;
  line-height: 1.8;
  color: var(--text-dim);
  min-height: 44px;
}

.card-stats {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 4px;
  width: 100%;
  margin-top: 22px;
  padding: 16px 0;
  border-top: 1px solid var(--line);
  border-bottom: 1px solid var(--line);
}

.card-stats div {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.card-stats strong {
  font-size: 17px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}

.card-stats em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

/* 关注 / 粉丝：可点开的统计项 */
.stat-click {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 5px 0;
  border-radius: 10px;
  background: transparent;
  border: 1px solid transparent;
  cursor: pointer;
  transition: background 0.2s, border-color 0.2s, transform 0.2s;
}

.stat-click strong {
  color: var(--cyan);
}

.stat-click:hover {
  background: rgba(125, 211, 252, 0.08);
  border-color: rgba(125, 211, 252, 0.22);
  transform: translateY(-1px);
}

.stat-click:hover em {
  color: var(--cyan);
}

.card-meta {
  width: 100%;
  margin-top: 18px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.card-meta div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
}

.card-meta span {
  color: var(--text-faint);
}

.card-meta strong {
  font-weight: 500;
}

.card-meta .ok {
  color: var(--green);
}

.card-logout {
  margin-top: 22px;
  width: 100%;
}

.profile-forms {
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.form-card {
  padding: 26px 28px;
}

.form-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 22px;
}

.form-head h3 {
  font-size: 17px;
  font-weight: 700;
}

.form-head p {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-faint);
}

.form-icon {
  color: var(--text-faint);
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px 18px;
}

.form-grid .full {
  grid-column: 1 / -1;
}

.form-error {
  margin-top: 16px;
  font-size: 12.5px;
  color: #fca5a5;
}

.form-actions {
  margin-top: 22px;
  display: flex;
  justify-content: flex-end;
}

.security-rows {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.security-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 13px 16px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.025);
}

.security-icon {
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  border-radius: 9px;
  display: grid;
  place-items: center;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.09);
  border: 1px solid rgba(125, 211, 252, 0.18);
}

.security-meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.security-meta em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.security-meta strong {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-dim);
  word-break: break-all;
}

.server-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  flex-wrap: wrap;
}

.server-info {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.server-info span {
  font-size: 11.5px;
}

.server-info strong {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--cyan);
  word-break: break-all;
}

.server-hint {
  margin-top: 12px;
  font-size: 11.5px;
  color: var(--text-faint);
}

select.input {
  appearance: none;
  background-image: linear-gradient(45deg, transparent 50%, rgba(255, 255, 255, 0.45) 50%),
    linear-gradient(135deg, rgba(255, 255, 255, 0.45) 50%, transparent 50%);
  background-position: calc(100% - 20px) 20px, calc(100% - 15px) 20px;
  background-size: 5px 5px, 5px 5px;
  background-repeat: no-repeat;
}

@media (max-width: 960px) {
  .profile-grid {
    grid-template-columns: 1fr;
  }

  .profile-card {
    position: static;
  }

  .form-grid {
    grid-template-columns: 1fr;
  }
}

/* ------------------------------------------------------------ VIP 会员 */
.avatar-wrap.is-vip {
  box-shadow:
    0 0 0 2px #f5d76e,
    0 0 0 6px rgba(245, 215, 110, 0.16),
    0 0 34px rgba(245, 215, 110, 0.3);
}

.card-name-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 18px;
}

.card-name-row .card-name {
  margin-top: 0;
}

.form-icon-gold {
  color: #f5d76e;
}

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

/* VIP 信息卡 */
.vip-info-card {
  border-color: rgba(245, 215, 110, 0.28);
  background:
    radial-gradient(110% 90% at 100% 0%, rgba(245, 215, 110, 0.12), transparent 58%),
    rgba(255, 255, 255, 0.035);
}

.vip-info-body {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.vip-info-status {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.vip-info-mark {
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 13px;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #f5d76e 48%, #fbbf24);
  box-shadow:
    0 0 0 1px rgba(255, 255, 255, 0.28) inset,
    0 12px 28px -14px rgba(245, 215, 110, 0.8);
}

.vip-info-meta {
  min-width: 0;
}

.vip-info-title {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.vip-info-title strong {
  font-size: 16px;
  font-weight: 700;
}

.vip-info-meta p {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-faint);
}

.vip-info-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid rgba(245, 215, 110, 0.16);
  background: rgba(245, 215, 110, 0.045);
}

.vip-info-grid div {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.vip-info-grid em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.vip-info-grid strong {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-dim);
  word-break: break-all;
}

.vip-info-btn {
  align-self: flex-start;
  min-width: 168px;
}

/* 内测续费测试 */
.tester-card {
  border-color: rgba(245, 215, 110, 0.2);
  background:
    radial-gradient(110% 90% at 100% 0%, rgba(245, 215, 110, 0.08), transparent 60%),
    rgba(255, 255, 255, 0.03);
}

.tester-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.tester-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.tester-input-line {
  display: flex;
  align-items: center;
  gap: 10px;
  max-width: 260px;
}

.tester-input {
  text-align: center;
  font-weight: 700;
  font-size: 15px;
  font-variant-numeric: tabular-nums;
}

.tester-unit {
  flex-shrink: 0;
  font-size: 12.5px;
  color: var(--text-faint);
}

.tester-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.tester-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.tester-actions .btn {
  height: 44px;
}

.btn-tester-danger {
  color: #fecdd3;
  background: linear-gradient(115deg, rgba(251, 113, 133, 0.2), rgba(244, 114, 182, 0.14));
  border: 1px solid rgba(251, 113, 133, 0.4);
}

.btn-tester-danger:hover:not(:disabled) {
  transform: translateY(-2px);
  background: linear-gradient(115deg, rgba(251, 113, 133, 0.3), rgba(244, 114, 182, 0.2));
}

.tester-hint {
  font-size: 11.5px;
  line-height: 1.75;
  color: var(--text-faint);
}

@media (max-width: 640px) {
  .vip-info-grid {
    grid-template-columns: 1fr;
  }

  .vip-info-btn {
    width: 100%;
    height: 46px;
  }

  .vip-info-title strong {
    font-size: 15px;
  }

  .tester-input-line {
    max-width: 100%;
  }

  .tester-chips .chip {
    height: 40px;
    padding: 0 16px;
  }

  .tester-actions {
    flex-direction: column;
  }

  .tester-actions .btn {
    width: 100%;
    height: 46px;
  }
}
</style>

<style scoped>
.wallet-balance { display: flex; align-items: baseline; gap: 10px; margin-bottom: 12px; }
.wallet-coin { color: #f0c878; font-size: 18px; }
.wallet-balance strong { font-size: 26px; color: #f0c878; }
.wallet-balance em { font-style: normal; opacity: 0.65; font-size: 13px; }
.wallet-balance.reward-balance { margin-top: -4px; }
.wallet-balance.reward-balance strong { font-size: 20px; color: #a7f3d0; }
.wallet-hint { font-size: 12px; line-height: 1.6; margin-bottom: 12px; }
.wallet-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; font-size: 13px; margin-bottom: 10px; }
.wallet-input { width: 92px; padding: 6px 10px; border-radius: 8px; border: 1px solid rgba(255,255,255,0.18); background: rgba(255,255,255,0.04); color: inherit; }
.wallet-select { padding: 6px 10px; border-radius: 8px; border: 1px solid rgba(255,255,255,0.18); background: rgba(0,0,0,0.3); color: inherit; }
.wallet-unit { opacity: 0.6; font-size: 12px; }
.wallet-tx { list-style: none; margin: 6px 0 0; padding: 0; display: flex; flex-direction: column; gap: 6px; }
.wallet-orders { margin-top: 12px; border-top: 1px solid rgba(255, 255, 255, 0.08); padding-top: 10px; }
.wallet-orders-head { font-size: 12px; opacity: 0.6; margin: 0 0 6px; }
.wallet-order { align-items: center; }
.wallet-order-status { font-style: normal; font-size: 11px; color: #7fd4a0; margin-left: 6px; }
.wallet-order-status.refunded { color: #f79678; }
.wallet-refund { margin-left: auto; }
.wallet-refund-box { margin-top: 10px; padding: 10px; border-radius: 10px; background: rgba(255, 255, 255, 0.05); display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.wallet-refund-box p { font-size: 12px; opacity: 0.7; margin: 0; flex-basis: 100%; }.wallet-tx li { display: flex; gap: 10px; font-size: 13px; align-items: center; }
.wallet-tx em { font-style: normal; opacity: 0.85; }
.wallet-tx em.plus { color: #6ee7a8; }
.wallet-time { margin-left: auto; opacity: 0.45; font-size: 12px; }
.wallet-empty { opacity: 0.6; font-size: 13px; }

/* 收款账户绑定 */
.payout-list { list-style: none; margin: 0 0 12px; padding: 0; display: flex; flex-direction: column; gap: 8px; }
.payout-row { display: flex; align-items: center; gap: 12px; padding: 10px 12px; border-radius: 12px; background: var(--surface-glass, rgba(255, 255, 255, 0.05)); }
.payout-channel { flex-shrink: 0; font-size: 12px; padding: 3px 10px; border-radius: 999px; background: rgba(124, 140, 255, 0.18); }
.payout-meta { flex: 1; min-width: 0; }
.payout-meta strong { display: block; font-size: 13px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.payout-meta em { font-style: normal; font-size: 11.5px; opacity: 0.55; }
.payout-badge { flex-shrink: 0; font-size: 11px; padding: 2px 8px; border-radius: 999px; background: rgba(110, 231, 168, 0.16); color: #6ee7a8; }
.payout-remove { color: var(--text-faint, rgba(255, 255, 255, 0.5)); }
.payout-tip { display: flex; align-items: flex-start; gap: 7px; margin: 0 0 12px; padding: 10px 12px; border-radius: 10px; font-size: 11.5px; line-height: 1.6; color: var(--text-faint); background: rgba(125, 211, 252, 0.06); border: 1px solid rgba(125, 211, 252, 0.18); }
.payout-tip :deep(svg) { flex-shrink: 0; margin-top: 1px; color: var(--cyan); }
.payout-form { display: flex; flex-wrap: wrap; gap: 8px; }
.payout-form .wallet-input { flex: 1; min-width: 130px; }
.payout-form .wallet-select { flex-shrink: 0; }
@media (max-width: 640px) {
  .payout-form .wallet-input, .payout-form .wallet-select { width: 100%; flex: 1 1 46%; }
}
</style>

<style scoped>
.wallet-qr-box { display: flex; gap: 16px; align-items: center; margin: 4px 0 14px; }
.wallet-qr-canvas {
  width: 168px; height: 168px; flex-shrink: 0; background: #fff; border-radius: 10px;
  padding: 0; image-rendering: pixelated; box-shadow: 0 0 0 1px rgba(255, 255, 255, 0.12);
}
.wallet-qr-side strong { display: block; margin-bottom: 6px; }
.wallet-qr-side p { font-size: 12px; opacity: 0.7; margin: 0 0 8px; }
.wallet-qr-side a { font-size: 13px; color: #f0c878; }
.wallet-fixed-pay { display: block; margin-bottom: 4px; color: #f0c878; font-weight: 600; }
.wallet-pay-link { display: inline-block; font-size: 13px; color: #f0c878; }
.wallet-pay-link.primary {
  margin-top: 2px; padding: 8px 16px; border-radius: 10px; font-weight: 600; color: #2a1c05;
  background: linear-gradient(135deg, #ffe9a8, #f0b23c); text-decoration: none;
  box-shadow: 0 6px 18px -8px rgba(240, 178, 60, 0.8);
}

.wallet-promo {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin: 2px 0 10px;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  color: #ffd77a;
  background: rgba(240, 178, 60, 0.14);
  border: 1px solid rgba(240, 178, 60, 0.35);
}</style>
