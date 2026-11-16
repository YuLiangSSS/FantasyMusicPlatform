<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { creatorApi } from '@/api/creator'
import { musicApi } from '@/api/music'
import { aiApi } from '@/api/ai'
import { incomeApi } from '@/api/income'
import { walletApi } from '@/api/wallet'
import { momentApi, promotionApi } from '@/api/moments'
import { useToastStore } from '@/stores/toast'
import { useUserStore } from '@/stores/user'
import AppIcon from '@/components/AppIcon.vue'
import BaseModal from '@/components/BaseModal.vue'
import EmptyState from '@/components/EmptyState.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { formatCount } from '@/utils/format'

const toast = useToastStore()
const userStore = useUserStore()

const loading = ref(false)
const dashboard = ref(null)
const songs = ref([])

const enrolled = computed(() => dashboard.value?.enrolled === true)
const profile = computed(() => dashboard.value?.profile || null)
const stats = computed(() => dashboard.value?.stats || {})
const rank = computed(() => dashboard.value?.songRank || [])

/** 看板趋势区间：7/30/90 天（SRS CRE-01） */
const dashboardDays = ref(7)
const dashboardRanges = [7, 30, 90]
const trend = computed(() => dashboard.value?.trend || [])
const trendMax = computed(() => Math.max(1, ...trend.value.map((d) => Number(d.plays) || 0)))

/** 开通 / 编辑资料表单 */
const profileForm = reactive({
  open: false,
  saving: false,
  mode: 'apply',
  name: '',
  region: '',
  genre: '',
  bio: '',
  avatarUrl: '',
  coverUrl: ''
})
const profileError = ref('')

/** 头像 / 封面走本地图片上传，不再让用户手填图片地址 */
const avatarInput = ref(null)
const coverInput = ref(null)
const uploading = reactive({ avatar: false, cover: false })

function pickImage(kind) {
  const target = kind === 'avatar' ? avatarInput.value : coverInput.value
  target?.click()
}

async function onImagePicked(event, kind) {
  const file = event.target.files && event.target.files[0]
  // 同一个文件再次选择也要触发 change
  event.target.value = ''
  if (!file) return
  if (!String(file.type || '').startsWith('image/')) {
    profileError.value = '请选择图片文件（jpg / png / webp / gif）'
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    profileError.value = '图片不能超过 5MB'
    return
  }
  profileError.value = ''
  uploading[kind] = true
  try {
    const data = await creatorApi.uploadImage(file, kind)
    const url = data && data.url ? data.url : data
    if (kind === 'avatar') profileForm.avatarUrl = url
    else profileForm.coverUrl = url
    toast.success(kind === 'avatar' ? '头像已上传' : '封面已上传')
  } catch (e) {
    profileError.value = e.message || '图片上传失败，请稍后再试'
  } finally {
    uploading[kind] = false
  }
}

/** 发布新歌表单 */
const songForm = reactive({
  open: false,
  saving: false,
  title: '',
  genre: '',
  language: '',
  duration: 120,
  audioUrl: '',
  coverUrl: '',
  /** 歌词（LRC 文本，可由 AI 生成或手动填写） */
  lyric: '',
  releaseDate: '',
  /** 曲目级别：0 免费 / 1 会员 / 2 超级会员 / 3 收费单曲（SRS song_level） */
  songLevel: 0,
  /** 收费单曲价格（星币） */
  priceCoin: 0,
  /** 每首歌试听时长（秒，SRS CRE-04） */
  freeTrialSeconds: 30,
  lyricLoading: false
})
const songError = ref('')
/** 新歌音频 / 封面：本地上传，选中文件后立刻上传，表单里只留返回的 URL */
const songAudioInput = ref(null)
const songCoverInput = ref(null)
const songUploading = reactive({ audio: false, cover: false })
const songFiles = reactive({ audio: '', cover: '' })

function pickSongFile(kind) {
  const target = kind === 'audio' ? songAudioInput.value : songCoverInput.value
  target?.click()
}

/** 允许上传的音频扩展名：覆盖主流格式（浏览器/设备不支持的编码会没声音，但文件可上传） */
const AUDIO_EXTENSIONS = ['mp3', 'mp4', 'm4a', 'aac', 'ogg', 'oga', 'opus', 'wav', 'flac', 'webm', 'aiff', 'aif']
const AUDIO_MAX_SIZE = 100 * 1024 * 1024

async function onSongAudioPicked(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) return
  const ext = String(file.name || '').split('.').pop().toLowerCase()
  if (!AUDIO_EXTENSIONS.includes(ext)) {
    songError.value = '请选择常见音频文件（MP3 / M4A / AAC / OGG / WAV / FLAC / WEBM 等）'
    return
  }
  if (file.size > AUDIO_MAX_SIZE) {
    songError.value = '音频文件不能超过 100MB'
    return
  }
  songError.value = ''
  songUploading.audio = true
  try {
    const data = await creatorApi.uploadAudio(file)
    const url = data && data.url ? data.url : data
    songForm.audioUrl = url
    songFiles.audio = file.name
    // 顺手按音频元数据补齐时长，避免用户手填
    try {
      const probe = new Audio(url)
      probe.onloadedmetadata = () => {
        if (Number.isFinite(probe.duration) && probe.duration > 0) {
          songForm.duration = Math.max(1, Math.round(probe.duration))
        }
      }
    } catch {
      /* 读不到时长就保留原值 */
    }
    toast.success('音频已上传')
  } catch (e) {
    songError.value = e.message || '音频上传失败，请稍后再试'
  } finally {
    songUploading.audio = false
  }
}

async function onSongCoverPicked(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) return
  if (!String(file.type || '').startsWith('image/')) {
    songError.value = '请选择图片文件（jpg / png / webp / gif）'
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    songError.value = '封面图片不能超过 5MB'
    return
  }
  songError.value = ''
  songUploading.cover = true
  try {
    const data = await creatorApi.uploadImage(file, 'cover')
    const url = data && data.url ? data.url : data
    songForm.coverUrl = url
    songFiles.cover = file.name
    toast.success('封面已上传')
  } catch (e) {
    songError.value = e.message || '封面上传失败，请稍后再试'
  } finally {
    songUploading.cover = false
  }
}

function clearSongFile(kind) {
  if (kind === 'audio') {
    songForm.audioUrl = ''
    songFiles.audio = ''
  } else {
    songForm.coverUrl = ''
    songFiles.cover = ''
  }
}

/**
 * 从上传的音频文件名里拆出「歌手 - 歌名」。
 * 命名规范时（如「李荣浩 - 不遗憾.mp3」）后端才能按原唱精确检索原版歌词；
 * 拆不出来就只按歌名匹配。
 */
function parseAudioName(filename) {
  if (!filename) return { artist: '', title: '' }
  const base = String(filename).replace(/\.[a-z0-9]{2,5}$/i, '').trim()
  const parts = base.split(/\s*[-–—]\s*/).filter(Boolean)
  if (parts.length >= 2) {
    return { artist: parts[0].trim(), title: parts.slice(1).join(' - ').trim() }
  }
  return { artist: '', title: base }
}

/** 歌词提示语：按来源区分「原版匹配 / AI 原创 / 模板兜底」 */
function lyricToast(data) {
  if (data?.source === 'original') {
    toast.success('已匹配到原版歌词，可直接使用或修改')
  } else if (data?.fallback) {
    toast.info('未找到原版歌词，且大模型未配置，已用模板生成，可手动修改')
  } else {
    toast.success(`未找到原版歌词，已由 AI 创作（${data?.model || 'AI'}），可继续修改`)
  }
}

/** 导入本地 LRC 歌词文件（SRS CRE-02：支持歌词文件上传），读取后填入编辑框 */
function importLyricFile(event, form) {
  const file = event.target.files?.[0]
  if (!file) return
  if (file.size > 2 * 1024 * 1024) {
    toast.error('歌词文件不能超过 2MB')
    event.target.value = ''
    return
  }
  const reader = new FileReader()
  reader.onload = () => {
    form.lyric = String(reader.result || '').replace(/\r\n/g, '\n').slice(0, 6000)
    toast.success(`已导入歌词文件：${file.name}`)
  }
  reader.onerror = () => toast.error('歌词文件读取失败，请确认是 UTF-8 编码的 .lrc / .txt')
  reader.readAsText(file, 'utf-8')
  event.target.value = ''
}

/** AI 生成歌词（LRC，带时间轴）：优先检索原版，查不到再由大模型原创 */
async function generateLyrics() {
  const guessed = parseAudioName(songFiles.audio)
  if (!songForm.title.trim() && guessed.title) {
    songForm.title = guessed.title
  }
  if (!songForm.title.trim()) {
    songError.value = '请先填写歌名，或上传「歌手 - 歌名」格式的音频文件'
    toast.error(songError.value)
    return
  }
  if (songForm.lyricLoading) return
  songError.value = ''
  songForm.lyricLoading = true
  try {
    const data = await aiApi.generateLyrics({
      title: songForm.title.trim(),
      artist: guessed.artist,
      genre: songForm.genre.trim(),
      mood: '',
      duration: Number(songForm.duration) || 0
    })
    songForm.lyric = data?.lyrics || ''
    lyricToast(data)
  } catch (e) {
    songError.value = e.message || '歌词生成失败，请稍后再试'
    toast.error(songError.value)
  } finally {
    songForm.lyricLoading = false
  }
}


/** 曲目级别选项（与后端 CatalogAdminService 一致） */
const SONG_LEVELS = [
  { value: 0, label: '免费' },
  { value: 1, label: '会员' },
  { value: 2, label: '超级会员' },
  { value: 3, label: '收费单曲' }
]

async function load() {
  loading.value = true
  try {
    dashboard.value = await creatorApi.dashboard(dashboardDays.value)
    if (dashboard.value?.enrolled) {
      songs.value = (await creatorApi.songs()) || []
      await Promise.all([loadIncome(), loadContent()])
    }
  } catch (e) {
    toast.error(e.message || '创作者中心加载失败')
  } finally {
    loading.value = false
  }
}

function setDashboardRange(days) {
  if (dashboardDays.value === days) return
  dashboardDays.value = days
  load()
}

/** 收益与提现（SRS SET-02 / SET-03） */
const incomeSummary = ref(null)
const incomeList = ref([])
const withdrawals = ref([])
const withdrawOpen = ref(false)
const withdrawCoins = ref(1000)
const withdrawAccounts = ref([])
const withdrawAccountId = ref(null)
const withdrawAccountsLoading = ref(false)
const withdrawing = ref(false)

/** 最小提现档位（1000 星币），可提现不足时禁用提现按钮 */
const minTier = computed(() => incomeSummary.value?.tiers?.[0]?.coins || 1000)
const canWithdraw = computed(() => (incomeSummary.value?.withdrawable || 0) >= minTier.value)

/** 动态与推广委托（SRS CRE-05 / CRE-06） */
const moments = ref([])
const promotions = ref([])

const momentForm = reactive({
  open: false,
  saving: false,
  content: '',
  mediaType: 'IMAGE',
  images: [],
  uploadingImages: false,
  videoUrl: '',
  uploadingVideo: false,
  songId: '',
  error: ''
})
const promoForm = reactive({ open: false, saving: false, title: '', songId: '', budgetCoin: 500, startDate: '', endDate: '', note: '', error: '' })

/** 推广投放默认日期：今天 ~ 7 天后 */
function defaultPromoDates() {
  const today = new Date()
  const end = new Date(today.getTime() + 7 * 24 * 60 * 60 * 1000)
  const fmt = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  return { start: fmt(today), end: fmt(end) }
}


async function loadContent() {
  try {
    const [momentPage, promoPage] = await Promise.all([
      momentApi.mine({ page: 1, size: 10 }),
      promotionApi.mine({ page: 1, size: 10 })
    ])
    moments.value = momentPage?.records || []
    promotions.value = promoPage?.records || []
  } catch {
    moments.value = []
    promotions.value = []
  }
}

function momentImages(item) {
  return (item.images || '').split(',').map((s) => s.trim()).filter(Boolean)
}

function promotionStatusText(status) {
  return { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }[status] || status || '—'
}

function openMoment() {
  Object.assign(momentForm, {
    open: true,
    saving: false,
    content: '',
    mediaType: 'IMAGE',
    images: [],
    uploadingImages: false,
    videoUrl: '',
    uploadingVideo: false,
    songId: '',
    error: ''
  })
}

/** 动态配图：本机多选上传（最多 9 张，单张 ≤5MB），上传完成把 URL 追加到 images */
async function pickMomentImages(event) {
  const files = Array.from(event.target.files || [])
  event.target.value = ''
  if (!files.length) return
  if (momentForm.images.length + files.length > 9) {
    momentForm.error = '最多 9 张图片'
    return
  }
  momentForm.error = ''
  momentForm.uploadingImages = true
  try {
    for (const file of files) {
      if (!file.type.startsWith('image/')) {
        toast.error(`${file.name} 不是图片文件`)
        continue
      }
      if (file.size > 5 * 1024 * 1024) {
        toast.error(`${file.name} 超过 5MB`)
        continue
      }
      const data = await creatorApi.uploadImage(file, 'moment')
      if (data?.url) momentForm.images.push(data.url)
    }
  } catch (e) {
    momentForm.error = e.message || '图片上传失败，请稍后再试'
  } finally {
    momentForm.uploadingImages = false
  }
}

function removeMomentImage(index) {
  momentForm.images.splice(index, 1)
}

async function pickMomentVideo(event) {
  const file = event.target.files?.[0]
  if (!file) return
  if (file.size > 200 * 1024 * 1024) {
    momentForm.error = '视频文件不能超过 200MB'
    return
  }
  momentForm.uploadingVideo = true
  momentForm.error = ''
  try {
    const data = await creatorApi.uploadVideo(file)
    momentForm.videoUrl = data?.url || ''
    toast.success('视频已上传')
  } catch (e) {
    momentForm.error = e.message || '视频上传失败'
  } finally {
    momentForm.uploadingVideo = false
    event.target.value = ''
  }
}

async function publishMoment() {
  momentForm.error = ''
  if (!momentForm.content.trim()) {
    momentForm.error = '请填写动态正文'
    return
  }
  if (momentForm.content.length > 500) {
    momentForm.error = '正文最多 500 字'
    return
  }
  const images = momentForm.images.slice(0, 9)
  if (momentForm.uploadingImages) {
    momentForm.error = '图片还在上传中，请稍候'
    return
  }
  if (images.length > 9) {
    momentForm.error = '最多 9 张图片'
    return
  }
  if (momentForm.mediaType === 'VIDEO' && !momentForm.videoUrl) {
    momentForm.error = '请先上传视频文件'
    return
  }
  momentForm.saving = true
  try {
    await momentApi.publish({
      content: momentForm.content.trim(),
      images,
      mediaType: momentForm.mediaType,
      videoUrl: momentForm.mediaType === 'VIDEO' ? momentForm.videoUrl : null,
      songId: momentForm.songId || null
    })
    toast.success('动态已发布，已同步到你的歌手主页')
    momentForm.open = false
    await loadContent()
  } catch (e) {
    momentForm.error = e.message || '发布失败'
  } finally {
    momentForm.saving = false
  }
}

async function removeMoment(item) {
  try {
    await momentApi.remove(item.id)
    toast.success('动态已删除')
    await loadContent()
  } catch (e) {
    toast.error(e.message || '删除失败')
  }
}

function openPromotion() {
  const dates = defaultPromoDates()
  Object.assign(promoForm, {
    open: true, saving: false, title: '', songId: '', budgetCoin: 500,
    startDate: dates.start, endDate: dates.end, note: '', error: ''
  })
}

async function submitPromotion() {
  promoForm.error = ''
  if (!promoForm.title.trim()) {
    promoForm.error = '请填写委托标题'
    return
  }
  if (!promoForm.songId) {
    promoForm.error = '请选择要推广的歌曲'
    return
  }
  if (Number(promoForm.budgetCoin) < 500) {
    promoForm.error = '推广预算至少 500 星币'
    return
  }
  if (!promoForm.startDate || !promoForm.endDate) {
    promoForm.error = '请选择投放开始与结束日期'
    return
  }
  if (promoForm.endDate < promoForm.startDate) {
    promoForm.error = '投放结束日期不能早于开始日期'
    return
  }
  promoForm.saving = true
  try {
    await promotionApi.create({
      title: promoForm.title.trim(),
      songId: promoForm.songId,
      budgetCoin: Number(promoForm.budgetCoin),
      startDate: promoForm.startDate,
      endDate: promoForm.endDate,
      note: promoForm.note.trim() || null
    })
    toast.success('推广委托已提交，等待平台审核')
    promoForm.open = false
    await loadContent()
  } catch (e) {
    promoForm.error = e.message || '提交失败'
  } finally {
    promoForm.saving = false
  }
}
async function loadIncome() {
  try {
    const [summary, income, records] = await Promise.all([
      incomeApi.summary(),
      incomeApi.list({ page: 1, size: 10 }),
      incomeApi.withdrawals({ page: 1, size: 10 })
    ])
    incomeSummary.value = summary
    incomeList.value = income?.records || []
    withdrawals.value = records?.records || []
  } catch (e) {
    incomeSummary.value = null
  }
}

async function openWithdraw() {
  withdrawCoins.value = (incomeSummary.value?.tiers?.[0]?.coins) || 1000
  withdrawAccounts.value = []
  withdrawAccountId.value = null
  withdrawOpen.value = true
  withdrawAccountsLoading.value = true
  try {
    withdrawAccounts.value = (await walletApi.payoutAccounts()) || []
    if (withdrawAccounts.value.length) {
      withdrawAccountId.value = withdrawAccounts.value[0].id
    }
  } catch {
    withdrawAccounts.value = []
  } finally {
    withdrawAccountsLoading.value = false
  }
}

async function submitWithdraw() {
  if (!withdrawAccountId.value) {
    toast.info('请先在个人中心绑定收款账户')
    return
  }
  withdrawing.value = true
  try {
    await incomeApi.withdraw({
      coins: withdrawCoins.value,
      accountId: withdrawAccountId.value
    })
    toast.success('提现申请已提交，等待平台打款')
    withdrawOpen.value = false
    await loadIncome()
  } catch (e) {
    toast.error(e?.message || '提现申请失败')
  } finally {
    withdrawing.value = false
  }
}

function payoutChannelText(channel) {
  return { ALIPAY: '支付宝', WECHAT: '微信', BANK: '银行卡' }[channel] || channel || '收款账户'
}

function incomeStatusText(status) {
  return { PENDING: '待结算', SETTLED: '已结算', WITHDRAWN: '已提现' }[status] || status || '—'
}

function bizText(type) {
  return { TIP: '打赏', PURCHASE: '购曲分成', MEMBERSHIP: '会员收听平分', AD: '广告分成' }[type] || type || '—'
}

function withdrawStatusText(status) {
  return { PENDING: '待打款', PAID: '已打款', REJECTED: '已驳回' }[status] || status || '—'
}

function moneyText(yuan) {
  return `¥${Number(yuan || 0).toFixed(0)}`
}
function openApply() {
  profileForm.mode = 'apply'
  profileForm.name = userStore.user?.nickname || userStore.user?.username || ''
  profileForm.region = ''
  profileForm.genre = ''
  profileForm.bio = ''
  profileForm.avatarUrl = userStore.user?.avatarUrl || ''
  profileForm.coverUrl = ''
  profileError.value = ''
  profileForm.open = true
}

function openProfileEdit() {
  profileForm.mode = 'edit'
  profileForm.name = profile.value?.name || ''
  profileForm.region = profile.value?.region || ''
  profileForm.genre = profile.value?.genre || ''
  profileForm.bio = profile.value?.bio || ''
  profileForm.avatarUrl = profile.value?.avatarUrl || ''
  profileForm.coverUrl = profile.value?.coverUrl || ''
  profileError.value = ''
  profileForm.open = true
}

async function saveProfile() {
  profileError.value = ''
  if (!profileForm.name.trim()) {
    profileError.value = '请填写艺名'
    return
  }
  profileForm.saving = true
  try {
    const payload = {
      name: profileForm.name.trim(),
      region: profileForm.region.trim() || null,
      genre: profileForm.genre.trim() || null,
      bio: profileForm.bio.trim() || null,
      avatarUrl: profileForm.avatarUrl.trim() || null,
      coverUrl: profileForm.coverUrl.trim() || null
    }
    if (profileForm.mode === 'apply') {
      await creatorApi.apply(payload)
      toast.success('音乐人身份已开通，开始发布你的第一首作品吧')
      await userStore.fetchMe()
    } else {
      await creatorApi.updateProfile(payload)
      toast.success('歌手资料已更新，前台「音乐人」页已同步')
    }
    profileForm.open = false
    await load()
  } catch (e) {
    profileError.value = e.message || '保存失败'
  } finally {
    profileForm.saving = false
  }
}

function openPublish() {
  songForm.title = ''
  songForm.genre = profile.value?.genre || ''
  songForm.language = ''
  songForm.duration = 120
  songForm.audioUrl = ''
  songForm.coverUrl = profile.value?.coverUrl || ''
  songForm.releaseDate = ''
  songForm.songLevel = 0
  songForm.priceCoin = 0
  songForm.freeTrialSeconds = 30
  songFiles.audio = ''
  songFiles.cover = ''
  songUploading.audio = false
  songUploading.cover = false
  songError.value = ''
  songForm.open = true
}

async function createSong() {
  songError.value = ''
  if (!songForm.title.trim()) {
    songError.value = '请填写歌名'
    return
  }
  if (Number(songForm.songLevel) === 3 && Number(songForm.priceCoin) <= 0) {
    songError.value = '收费单曲必须设置大于 0 的价格（星币）'
    return
  }
  if (Number(songForm.freeTrialSeconds) < 5 || Number(songForm.freeTrialSeconds) > 300) {
    songError.value = '试听时长只能是 5~300 秒'
    return
  }
  songForm.saving = true
  try {
    await creatorApi.createSong({
      title: songForm.title.trim(),
      genre: songForm.genre.trim() || null,
      language: songForm.language || null,
      duration: Number(songForm.duration) || 0,
      audioUrl: songForm.audioUrl.trim() || null,
      coverUrl: songForm.coverUrl.trim() || null,
      lyric: songForm.lyric.trim() || null,
      releaseDate: songForm.releaseDate || null,
      songLevel: Number(songForm.songLevel) || 0,
      priceCoin: Number(songForm.songLevel) === 3 ? Number(songForm.priceCoin) || 0 : 0,
      freeTrialSeconds: Number(songForm.freeTrialSeconds) || 30
    })
    toast.success('歌曲草稿已创建，提交后由 AI 自动审核')
    songForm.open = false
    await load()
  } catch (e) {
    songError.value = e.message || '创建失败'
  } finally {
    songForm.saving = false
  }
}

async function submitSong(song) {
  try {
    const res = await creatorApi.submitSong(song.id)
    if (res?.reviewStatus === 'APPROVED') {
      toast.success('AI 审核通过，作品已自动发布上线')
    } else if (res?.reviewStatus === 'REJECTED') {
      toast.error(res.auditRemark || 'AI 审核未通过，请修改歌词或音频后重新提交')
    } else {
      toast.success('已提交审核，等待平台人工复核')
    }
    await load()
  } catch (e) {
    toast.error(e.message || '提交失败')
  }
}

/** 上下架自己的作品（SRS CRE-03） */
const publishBusy = ref(null)

async function offlineSong(song) {
  if (publishBusy.value) return
  publishBusy.value = song.id
  try {
    await creatorApi.offlineSong(song.id)
    toast.success('作品已下架，可随时重新上架')
    await load()
  } catch (e) {
    toast.error(e.message || '下架失败')
  } finally {
    publishBusy.value = null
  }
}

async function onlineSong(song) {
  if (publishBusy.value) return
  publishBusy.value = song.id
  try {
    await creatorApi.onlineSong(song.id)
    toast.success('作品已重新上架')
    await load()
  } catch (e) {
    toast.error(e.message || '上架失败')
  } finally {
    publishBusy.value = null
  }
}

/** 编辑已有歌曲歌词：保存后重置审核并自动重新提交（AI 审核通过会重新发布） */
const lyricForm = reactive({ open: false, saving: false, generating: false, song: null, lyric: '' })
const lyricError = ref('')

async function openLyric(song) {
  lyricForm.song = song
  lyricForm.lyric = ''
  lyricError.value = ''
  lyricForm.open = true
  try {
    const data = await musicApi.lyric(song.id)
    lyricForm.lyric = data?.lyric || ''
  } catch {
    lyricError.value = '歌词加载失败，可手动填写'
  }
}

async function generateSongLyric() {
  if (!lyricForm.song) return
  lyricForm.generating = true
  lyricError.value = ''
  try {
    // 上传时歌手名可能被写成手机号，这种不拿去做检索，否则一定匹配不到
    const rawArtist = String(lyricForm.song.artistName || '').trim()
    const artist = /^\d{6,}$/.test(rawArtist) ? '' : rawArtist
    const data = await aiApi.generateLyrics({
      title: lyricForm.song.title,
      artist,
      genre: lyricForm.song.genre || '',
      mood: '',
      duration: lyricForm.song.duration || 0
    })
    lyricForm.lyric = data?.lyrics || ''
    lyricToast(data)
  } catch (e) {
    lyricError.value = e.message || '歌词生成失败'
    toast.error(lyricError.value)
  } finally {
    lyricForm.generating = false
  }
}

async function saveSongLyric() {
  const song = lyricForm.song
  if (!song) return
  lyricForm.saving = true
  lyricError.value = ''
  try {
    await creatorApi.updateSong(song.id, {
      title: song.title,
      genre: song.genre,
      language: song.language || null,
      duration: song.duration,
      audioUrl: song.audioUrl,
      coverUrl: song.coverUrl,
      lyric: lyricForm.lyric.trim() || null,
      releaseDate: song.releaseDate,
      songLevel: Number(song.songLevel) || 0,
      priceCoin: Number(song.priceCoin) || 0,
      freeTrialSeconds: Number(song.freeTrialSeconds) || 30
    })
    const res = await creatorApi.submitSong(song.id)
    if (res?.reviewStatus === 'APPROVED') {
      toast.success('歌词已保存，AI 审核通过并重新发布')
    } else if (res?.reviewStatus === 'REJECTED') {
      toast.error(res.auditRemark || '歌词未通过审核，请修改后重试')
    } else {
      toast.success('歌词已保存，等待平台复核')
    }
    lyricForm.open = false
    await load()
  } catch (e) {
    lyricError.value = e.message || '歌词保存失败'
  } finally {
    lyricForm.saving = false
  }
}

/** 删除自己的作品（已发布的会同时从曲库与检索中移除） */
const removeTarget = ref(null)
const removing = ref(false)

function askRemove(song) {
  removeTarget.value = song
}

async function confirmRemove() {
  if (!removeTarget.value) return
  removing.value = true
  try {
    await creatorApi.deleteSong(removeTarget.value.id)
    toast.success('作品已删除')
    removeTarget.value = null
    await load()
  } catch (e) {
    toast.error(e.message || '删除失败')
  } finally {
    removing.value = false
  }
}

function reviewText(status) {
  return { DRAFT: '草稿', PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }[status] || status || '—'
}

function publishText(status) {
  return { DRAFT: '未发布', PUBLISHED: '已发布', OFFLINE: '已下架' }[status] || status || '—'
}

/** 曲目级别展示：免费 / 会员 / 超级会员 / 收费 N 币 */
function levelText(song) {
  const level = song.songLevel ?? (song.vipOnly ? 1 : 0)
  if (level === 3) return `收费 ${song.priceCoin || 0} 币`
  return { 0: '免费', 1: '会员', 2: '超级会员' }[level] || '免费'
}

onMounted(load)
</script>

<template>
  <div class="creator-page page">
    <header class="head">
      <div>
        <p class="eyebrow">CREATOR · 创作者中心</p>
        <h1>{{ enrolled ? profile.name : '成为音乐人' }}</h1>
        <p class="sub">
          {{ enrolled
            ? '查看作品收听数据、维护歌手资料、发布并管理自己的歌曲（发布需平台审核）'
            : '歌手就是平台用户——开通后你会多一个音乐人身份，拥有创作者中心（数据看板 / 歌手资料 / 作品发布），无需重新注册' }}
        </p>
      </div>
      <div class="head-actions">
        <button v-if="enrolled" class="btn btn-ghost btn-sm" @click="openProfileEdit">
          <AppIcon name="edit" :size="14" />
          编辑歌手资料
        </button>
        <button v-if="enrolled" class="btn btn-primary btn-sm" @click="openPublish">
          <AppIcon name="upload" :size="14" />
          发布新歌
        </button>
        <button v-else class="btn btn-primary btn-sm" @click="openApply">
          <AppIcon name="sparkles" :size="14" />
          开通音乐人身份
        </button>
      </div>
    </header>

    <p v-if="loading" class="placeholder">加载中…</p>

    <!-- 未开通：介绍 + 开通入口 -->
    <section v-else-if="!enrolled" class="apply-card glass">
      <h2>开通后你将获得</h2>
      <ul class="benefits">
        <li><AppIcon name="star" :size="15" /> 独立歌手主页（艺名、简介、封面、粉丝数）</li>
        <li><AppIcon name="music" :size="15" /> 在自己的身份下发布歌曲，走平台审核后上线</li>
        <li><AppIcon name="headphones" :size="15" /> 作品播放量 / 收藏量 / 审核状态数据看板</li>
      </ul>
      <button class="btn btn-primary" @click="openApply">立即开通</button>
    </section>

    <template v-else>
      <!-- 歌手资料卡 -->
      <section class="hero glass">
        <div class="hero-cover" :style="profile.coverUrl ? { backgroundImage: `url(${profile.coverUrl})` } : {}" />
        <div class="hero-main">
          <span class="avatar">
            <img v-if="profile.avatarUrl" :src="profile.avatarUrl" :alt="profile.name" />
            <span v-else>{{ (profile.name || '?').slice(0, 1) }}</span>
          </span>
          <div class="hero-meta">
            <h2>
              {{ profile.name }}
              <span class="badge">音乐人</span>
            </h2>
            <p class="tags">
              <span v-if="profile.region">{{ profile.region }}</span>
              <span v-if="profile.genre">{{ profile.genre }}</span>
              <span>{{ formatCount(stats.followerTotal) }} 粉丝</span>
              <span>{{ stats.songTotal || 0 }} 首作品</span>
            </p>
            <p class="bio">{{ profile.bio || '还没有填写简介' }}</p>
          </div>
        </div>
      </section>

      <!-- 数据看板 -->
      <section class="stat-grid">
        <div class="stat-card glass">
          <em>作品数</em>
          <strong>{{ stats.songTotal || 0 }}</strong>
        </div>
        <div class="stat-card glass">
          <em>总播放</em>
          <strong>{{ formatCount(stats.playTotal) }}</strong>
        </div>
        <div class="stat-card glass">
          <em>总收藏</em>
          <strong>{{ formatCount(stats.favoriteTotal) }}</strong>
        </div>
        <div class="stat-card glass">
          <em>已发布</em>
          <strong>{{ stats.publishedTotal || 0 }}</strong>
        </div>
        <div class="stat-card glass">
          <em>待审核</em>
          <strong>{{ stats.pendingTotal || 0 }}</strong>
        </div>
        <div class="stat-card glass">
          <em>粉丝数</em>
          <strong>{{ formatCount(stats.followerTotal) }}</strong>
        </div>
        <div class="stat-card glass">
          <em>有效播放（区间）</em>
          <strong>{{ formatCount(stats.effectivePlays) }}</strong>
          <span class="faint">完播率 {{ stats.completionRate || 0 }}% · 有效播放率 {{ stats.effectiveRate || 0 }}%</span>
        </div>
        <div class="stat-card glass income-card">
          <em>打赏收入（星币）</em>
          <strong>{{ formatCount(dashboard?.income?.tipTotal) }}</strong>
        </div>
      </section>

      <!-- 播放趋势（SRS CRE-01：7/30/90 天） -->
      <section class="panel glass trend-panel">
        <header class="panel-head">
          <h2>近 {{ dashboardDays }} 天播放趋势</h2>
          <div class="range-chips">
            <button
              v-for="day in dashboardRanges"
              :key="day"
              class="range-chip"
              :class="{ active: dashboardDays === day }"
              @click="setDashboardRange(day)"
            >
              近 {{ day }} 天
            </button>
          </div>
        </header>
        <div class="creator-trend">
          <div v-for="point in trend" :key="point.date" class="creator-trend-item">
            <span class="trend-value">{{ point.plays || '' }}</span>
            <div class="trend-bar" :style="{ height: Math.max(6, Math.round(((point.plays || 0) / trendMax) * 100)) + '%' }" />
            <span class="trend-date">{{ point.date.slice(5) }}</span>
          </div>
        </div>
      </section>

      <!-- 收益与提现（SRS SET-02 / SET-03） -->
      <section class="panel glass income-panel">
        <header class="panel-head">
          <h2>收益与提现</h2>
          <button
            class="btn btn-primary btn-sm"
            :disabled="!canWithdraw"
            @click="openWithdraw"
          >
            <AppIcon name="gem" :size="14" />
            申请提现
          </button>
        </header>

        <div class="income-grid">
          <div class="income-item">
            <em>累计收益</em>
            <strong>{{ formatCount(incomeSummary?.total) }}</strong>
          </div>
          <div class="income-item">
            <em>待结算</em>
            <strong>{{ formatCount(incomeSummary?.pending) }}</strong>
          </div>
          <div class="income-item">
            <em>已结算</em>
            <strong>{{ formatCount(incomeSummary?.settled) }}</strong>
          </div>
          <div class="income-item highlight">
            <em>可提现</em>
            <strong>{{ formatCount(incomeSummary?.withdrawable) }}</strong>
          </div>
          <div class="income-item">
            <em>已提现</em>
            <strong>{{ formatCount(incomeSummary?.withdrawn) }}</strong>
          </div>
        </div>

        <p class="income-note">
          <AppIcon name="clock" :size="14" />
          {{ dashboard?.income?.note || '打赏与收费单曲分成计入收益账单，按月结算后才可提现' }}
        </p>

        <div class="income-tables">
          <div class="income-table-block">
            <p class="block-title">收益账单</p>
            <EmptyState
              v-if="!incomeList.length"
              icon="gem"
              title="还没有收益"
              description="收到打赏或有人购买你的收费单曲后，这里会出现账单"
            />
            <div v-else class="table-wrap">
              <table class="table">
                <thead>
                  <tr>
                    <th>账期</th>
                    <th>来源</th>
                    <th class="num">星币</th>
                    <th>状态</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in incomeList" :key="row.id">
                    <td>{{ row.billMonth }}</td>
                    <td>
                      {{ bizText(row.bizType) }}
                      <p v-if="row.remark" class="income-remark">{{ row.remark }}</p>
                    </td>
                    <td class="num">{{ formatCount(row.coins) }}</td>
                    <td><span class="status" :class="{ muted: row.status !== 'SETTLED' }">{{ incomeStatusText(row.status) }}</span></td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>

          <div class="income-table-block">
            <p class="block-title">提现记录</p>
            <EmptyState
              v-if="!withdrawals.length"
              icon="gem"
              title="还没有提现"
              description="收益结算后可按 1000 / 5000 / 10000 星币提现"
            />
            <div v-else class="table-wrap">
              <table class="table">
                <thead>
                  <tr>
                    <th>申请时间</th>
                    <th class="num">星币</th>
                    <th class="num">金额</th>
                    <th>状态</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in withdrawals" :key="row.id">
                    <td>{{ (row.createTime || '').replace('T', ' ').slice(0, 16) }}</td>
                    <td class="num">{{ formatCount(row.coins) }}</td>
                    <td class="num">{{ moneyText(row.amountYuan) }}</td>
                    <td>
                      <span class="status" :class="{ muted: row.status !== 'PAID' }">{{ withdrawStatusText(row.status) }}</span>
                      <p v-if="row.note" class="faint">{{ row.note }}</p>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </section>

      <!-- 播放排行 -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>播放排行 Top 10</h2>
          <span class="faint">按播放量排序</span>
        </header>
        <EmptyState
          v-if="!rank.length"
          icon="music"
          title="还没有作品"
          description="点击右上角「发布新歌」创建第一首作品，提交后 AI 自动审核：通过即上线，违规会说明原因"
        />
        <div v-else class="table-wrap">
          <table class="table">
            <thead>
              <tr>
                <th class="idx">#</th>
                <th>歌曲</th>
                <th class="num">播放</th>
                <th class="num sm-hide">收藏</th>
                <th>状态</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(song, i) in rank" :key="song.id">
                <td class="idx">{{ i + 1 }}</td>
                <td>{{ song.title }}</td>
                <td class="num">{{ formatCount(song.playCount) }}</td>
                <td class="num sm-hide">{{ formatCount(song.favoriteCount) }}</td>
                <td>
                  <span class="status">{{ reviewText(song.reviewStatus) }}</span>
                  <span class="status muted">{{ publishText(song.publishStatus) }}</span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <!-- 我的歌曲 -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>我的歌曲</h2>
          <span class="faint">共 {{ songs.length }} 首</span>
        </header>
        <EmptyState v-if="!songs.length" icon="music" title="还没有作品" description="点「发布新歌」创建草稿，提交后由 AI 自动审核：通过即上线，违规会说明原因" />
        <div v-else class="table-wrap">
          <table class="table">
            <thead>
              <tr>
                <th>歌曲</th>
                <th class="sm-hide">曲风</th>
                <th class="sm-hide">级别</th>
                <th class="num sm-hide">时长</th>
                <th class="num sm-hide">播放</th>
                <th>审核</th>
                <th class="sm-hide">发布</th>
                <th class="ops">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="song in songs" :key="song.id">
                <td>
                  <div>{{ song.title }}</div>
                  <p v-if="song.freezeStatus === 1" class="reject-note frozen-note">
                    平台已冻结：{{ song.freezeReason || '内容违规' }}（不可编辑 / 提交 / 上下架）
                  </p>
                  <p v-if="song.reviewStatus === 'REJECTED' && song.auditRemark" class="reject-note">
                    {{ song.auditRemark }}
                  </p>
                </td>
                <td class="sm-hide">{{ song.genre || '—' }}</td>
                <td class="sm-hide">{{ levelText(song) }}</td>
                <td class="num sm-hide">{{ Math.floor((song.duration || 0) / 60) }}:{{ String((song.duration || 0) % 60).padStart(2, '0') }}</td>
                <td class="num sm-hide">{{ formatCount(song.playCount) }}</td>
                <td>
                  <span class="status">{{ reviewText(song.reviewStatus) }}</span>
                  <span class="status muted xs-only">{{ publishText(song.publishStatus) }}</span>
                </td>
                <td class="sm-hide"><span class="status" :class="{ muted: song.publishStatus !== 'PUBLISHED' }">{{ publishText(song.publishStatus) }}</span></td>
                <td class="ops">
                  <div class="ops-group">
                    <button
                      v-if="song.reviewStatus === 'DRAFT' || song.reviewStatus === 'REJECTED'"
                      class="btn btn-ghost btn-xs"
                      :disabled="song.freezeStatus === 1"
                      @click="submitSong(song)"
                    >
                      <span class="lb-full">提交审核</span>
                      <span class="lb-short">提交</span>
                    </button>
                    <button class="btn btn-ghost btn-xs" :disabled="song.freezeStatus === 1" @click="openLyric(song)">
                      <span class="lb-full">歌词</span>
                      <span class="lb-short">词</span>
                    </button>
                    <button
                      v-if="song.publishStatus === 'PUBLISHED'"
                      class="btn btn-ghost btn-xs"
                      :disabled="publishBusy === song.id || song.freezeStatus === 1"
                      @click="offlineSong(song)"
                    >
                      <span class="lb-full">下架</span>
                      <span class="lb-short">下</span>
                    </button>
                    <button
                      v-else-if="song.publishStatus === 'UNPUBLISHED' && song.reviewStatus === 'APPROVED'"
                      class="btn btn-ghost btn-xs"
                      :disabled="publishBusy === song.id || song.freezeStatus === 1"
                      @click="onlineSong(song)"
                    >
                      <span class="lb-full">上架</span>
                      <span class="lb-short">上</span>
                    </button>
                    <button class="btn btn-ghost btn-xs danger" :disabled="song.freezeStatus === 1" @click="askRemove(song)">
                      <span class="lb-full">删除</span>
                      <span class="lb-short">删</span>
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <!-- 我的动态（SRS CRE-05） -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>我的动态</h2>
          <button class="btn btn-primary btn-sm" @click="openMoment">
            <AppIcon name="plus" :size="14" />
            发布动态
          </button>
        </header>
        <EmptyState
          v-if="!moments.length"
          icon="message"
          title="还没有动态"
          description="发布图文动态，介绍你的新歌或创作日常，会展示在前台歌手主页"
        />
        <div v-else class="moment-list">
          <article v-for="item in moments" :key="item.id" class="moment-item">
            <div class="moment-main">
              <p class="moment-content">{{ item.content }}</p>
              <video
                v-if="item.mediaType === 'VIDEO' && item.videoUrl"
                :src="item.videoUrl"
                class="moment-video"
                controls
                preload="metadata"
              />
              <div v-else-if="momentImages(item).length" class="moment-images">
                <img v-for="(src, i) in momentImages(item)" :key="i" :src="src" :alt="`动态图片 ${i + 1}`" />
              </div>
              <p class="faint moment-meta">
                <span v-if="item.mediaType === 'VIDEO'" class="moment-tag">视频</span>
                {{ (item.createTime || '').replace('T', ' ').slice(0, 16) }}
                <span v-if="item.songTitle"> · 关联《{{ item.songTitle }}》</span>
              </p>
            </div>
            <button class="btn btn-ghost btn-xs danger" @click="removeMoment(item)">删除</button>
          </article>
        </div>
      </section>

      <!-- 推广委托（SRS CRE-06） -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>推广委托</h2>
          <button class="btn btn-primary btn-sm" :disabled="!songs.length" @click="openPromotion">
            <AppIcon name="sparkles" :size="14" />
            新建委托
          </button>
        </header>
        <EmptyState
          v-if="!promotions.length"
          icon="sparkles"
          title="还没有推广委托"
          description="选一首自己的作品、填写预算提交委托，平台审核通过后开始推广（驳回会退还预算）"
        />
        <div v-else class="table-wrap">
          <table class="table">
            <thead>
              <tr>
                <th>委托</th>
                <th>歌曲</th>
                <th class="num">预算</th>
                <th>状态</th>
                <th class="sm-hide">提交时间</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="item in promotions" :key="item.id">
                <td>{{ item.title }}</td>
                <td>{{ item.songTitle || '—' }}</td>
                <td class="num">{{ formatCount(item.budgetCoin) }} 星币</td>
                <td>
                  <span class="status" :class="{ muted: item.status !== 'APPROVED' }">{{ promotionStatusText(item.status) }}</span>
                  <p v-if="item.handleNote" class="faint">{{ item.handleNote }}</p>
                </td>
                <td class="sm-hide">{{ (item.createTime || '').replace('T', ' ').slice(0, 16) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>

    <!-- 开通 / 编辑资料 -->
    <BaseModal
      v-model="profileForm.open"
      :title="profileForm.mode === 'apply' ? '开通音乐人身份' : '编辑歌手资料'"
      subtitle="歌手本质是你的账号多一个音乐人身份，资料会展示在前台歌手主页"
      width="620px"
    >
      <div class="form-grid">
        <div class="field">
          <label class="field-label">艺名 *</label>
          <input v-model="profileForm.name" class="input" maxlength="80" placeholder="例如：星野川" />
        </div>
        <div class="field">
          <label class="field-label">地区</label>
          <input v-model="profileForm.region" class="input" maxlength="40" placeholder="例如：中国 · 上海" />
        </div>
        <div class="field">
          <label class="field-label">曲风</label>
          <input v-model="profileForm.genre" class="input" maxlength="40" placeholder="例如：电子 / 氛围" />
        </div>
        <div class="field full">
          <label class="field-label">歌手头像</label>
          <div class="upload">
            <img v-if="profileForm.avatarUrl" class="upload-thumb avatar" :src="profileForm.avatarUrl" alt="头像预览" />
            <div v-else class="upload-thumb avatar empty"><AppIcon name="camera" :size="18" /></div>
            <div class="upload-meta">
              <div class="upload-actions">
                <button type="button" class="btn btn-ghost btn-xs" :disabled="uploading.avatar" @click="pickImage('avatar')">
                  {{ uploading.avatar ? '上传中…' : (profileForm.avatarUrl ? '更换图片' : '上传图片') }}
                </button>
                <button v-if="profileForm.avatarUrl" type="button" class="btn btn-ghost btn-xs" @click="profileForm.avatarUrl = ''">移除</button>
              </div>
              <span class="upload-hint">jpg / png / webp / gif，≤ 5MB</span>
            </div>
            <input ref="avatarInput" class="upload-input" type="file" accept="image/*" @change="onImagePicked($event, 'avatar')" />
          </div>
        </div>
        <div class="field full">
          <label class="field-label">主页封面</label>
          <div class="upload">
            <img v-if="profileForm.coverUrl" class="upload-thumb cover" :src="profileForm.coverUrl" alt="封面预览" />
            <div v-else class="upload-thumb cover empty"><AppIcon name="camera" :size="18" /></div>
            <div class="upload-meta">
              <div class="upload-actions">
                <button type="button" class="btn btn-ghost btn-xs" :disabled="uploading.cover" @click="pickImage('cover')">
                  {{ uploading.cover ? '上传中…' : (profileForm.coverUrl ? '更换图片' : '上传图片') }}
                </button>
                <button v-if="profileForm.coverUrl" type="button" class="btn btn-ghost btn-xs" @click="profileForm.coverUrl = ''">移除</button>
              </div>
              <span class="upload-hint">用于前台歌手主页顶部横幅，建议 3:1 横图</span>
            </div>
            <input ref="coverInput" class="upload-input" type="file" accept="image/*" @change="onImagePicked($event, 'cover')" />
          </div>
        </div>
        <div v-if="profileForm.mode === 'edit'" class="field full">
          <label class="field-label">简介</label>
          <textarea v-model="profileForm.bio" class="input textarea" rows="4" maxlength="1000" placeholder="介绍一下你的音乐风格、经历…" />
        </div>
      </div>
      <p v-if="profileError" class="form-error">{{ profileError }}</p>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="profileForm.open = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="profileForm.saving" @click="saveProfile">
          {{ profileForm.saving ? '保存中…' : (profileForm.mode === 'apply' ? '开通' : '保存') }}
        </button>
      </template>
    </BaseModal>

    <!-- 发布新歌 -->
    <BaseModal v-model="songForm.open" title="发布新歌" subtitle="先创建草稿，提交后由 AI 自动审核并发布" width="620px">
      <div class="form-grid">
        <div class="field full">
          <label class="field-label">歌名 *</label>
          <input v-model="songForm.title" class="input" maxlength="100" placeholder="例如：星海旅人" />
        </div>
        <div class="field">
          <label class="field-label">曲风</label>
          <input v-model="songForm.genre" class="input" maxlength="40" placeholder="例如：电子" />
        </div>
        <div class="field">
          <label class="field-label">语种</label>
          <select v-model="songForm.language" class="input">
            <option value="">未设置</option>
            <option value="国语">国语</option>
            <option value="粤语">粤语</option>
            <option value="英语">英语</option>
            <option value="日语">日语</option>
            <option value="韩语">韩语</option>
            <option value="纯音乐">纯音乐</option>
          </select>
        </div>
        <div class="field">
          <label class="field-label">时长（秒）</label>
          <input v-model="songForm.duration" class="input" type="number" min="1" max="3600" />
        </div>
        <div class="field">
          <label class="field-label">发行日期</label>
          <input v-model="songForm.releaseDate" class="input" type="date" />
        </div>
        <div class="field">
          <label class="field-label">收听级别</label>
          <select v-model.number="songForm.songLevel" class="input">
            <option v-for="item in SONG_LEVELS" :key="item.value" :value="item.value">{{ item.label }}</option>
          </select>
        </div>
        <div v-if="songForm.songLevel === 3" class="field">
          <label class="field-label">价格（星币）*</label>
          <input v-model.number="songForm.priceCoin" class="input" type="number" min="1" step="1" placeholder="例如：300" />
        </div>
        <div class="field">
          <label class="field-label">试听时长（秒）</label>
          <input v-model.number="songForm.freeTrialSeconds" class="input" type="number" min="5" max="300" step="5" />
        </div>
        <p v-if="songForm.songLevel === 3" class="field-label full level-hint">
          收费单曲：用户需用星币购买后才能完整播放与下载（未购买仅 {{ songForm.freeTrialSeconds || 30 }} 秒试听）
        </p>
        <p v-else-if="songForm.songLevel > 0" class="field-label full level-hint">
          {{ songForm.songLevel === 2 ? '超级会员' : '会员' }}专属：非会员仅 {{ songForm.freeTrialSeconds || 30 }} 秒试听
        </p>
        <div class="field full">
          <label class="field-label">歌曲音频（MP3 / M4A / OGG / WAV / FLAC 等）</label>
          <div class="upload">
            <div class="upload-thumb audio empty"><AppIcon name="music" :size="18" /></div>
            <div class="upload-meta">
              <div class="upload-actions">
                <button type="button" class="btn btn-ghost btn-xs" :disabled="songUploading.audio" @click="pickSongFile('audio')">
                  {{ songUploading.audio ? '上传中…' : (songForm.audioUrl ? '重新上传' : '上传音频') }}
                </button>
                <button v-if="songForm.audioUrl" type="button" class="btn btn-ghost btn-xs" @click="clearSongFile('audio')">移除</button>
              </div>
              <span class="upload-hint">
                {{ songForm.audioUrl ? (songFiles.audio || '已上传音频') : '支持 MP3 / M4A / AAC / OGG / WAV / FLAC / WEBM 等主流格式，≤ 100MB' }}
              </span>
            </div>
            <input ref="songAudioInput" class="upload-input" type="file" accept="audio/*,video/mp4,video/webm,.mp3,.mp4,.m4a,.aac,.ogg,.oga,.opus,.wav,.flac,.webm,.aiff,.aif" @change="onSongAudioPicked" />
          </div>
        </div>
        <div class="field full">
          <div class="lyric-head">
            <label class="field-label">歌词（LRC，可留空）</label>
            <div class="lyric-actions">
              <label class="btn btn-ghost btn-xs">
                导入 LRC 文件
                <input type="file" accept=".lrc,.txt" hidden @change="importLyricFile($event, songForm)" />
              </label>
              <button type="button" class="btn btn-ghost btn-xs" :disabled="songForm.lyricLoading" @click="generateLyrics">
                {{ songForm.lyricLoading ? '生成中…' : 'AI 生成歌词' }}
              </button>
            </div>
          </div>
          <textarea
            v-model="songForm.lyric"
            class="input textarea lyric-input"
            rows="7"
            maxlength="6000"
            placeholder="点右上角「AI 生成歌词」，或粘贴自己的 LRC 歌词（[mm:ss.xx]歌词）"
          />
          <span class="upload-hint">歌词会随歌曲保存，玩家播放时可滚动显示</span>
        </div>
        <div class="field full">
          <label class="field-label">歌曲封面</label>
          <div class="upload">
            <img v-if="songForm.coverUrl" class="upload-thumb cover" :src="songForm.coverUrl" alt="封面预览" />
            <div v-else class="upload-thumb cover empty"><AppIcon name="camera" :size="18" /></div>
            <div class="upload-meta">
              <div class="upload-actions">
                <button type="button" class="btn btn-ghost btn-xs" :disabled="songUploading.cover" @click="pickSongFile('cover')">
                  {{ songUploading.cover ? '上传中…' : (songForm.coverUrl ? '更换封面' : '上传封面') }}
                </button>
                <button v-if="songForm.coverUrl" type="button" class="btn btn-ghost btn-xs" @click="clearSongFile('cover')">移除</button>
              </div>
              <span class="upload-hint">
                {{ songForm.coverUrl ? (songFiles.cover || '沿用歌手主页封面，可点击更换') : '从本机选择 jpg / png / webp / gif，≤ 5MB' }}
              </span>
            </div>
            <input ref="songCoverInput" class="upload-input" type="file" accept="image/*" @change="onSongCoverPicked" />
          </div>
        </div>
      </div>
      <p v-if="songError" class="form-error">{{ songError }}</p>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="songForm.open = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="songForm.saving || songUploading.audio || songUploading.cover || songForm.lyricLoading" @click="createSong">
          {{ songForm.saving ? '创建中…' : '创建草稿' }}
        </button>
      </template>
    </BaseModal>

    <!-- 编辑已有歌曲歌词 -->
    <BaseModal
      v-model="lyricForm.open"
      title="编辑歌词"
      :subtitle="lyricForm.song?.title || ''"
      width="620px"
    >
      <div class="field full">
        <div class="lyric-head">
          <label class="field-label">歌词（LRC）</label>
          <div class="lyric-actions">
            <label class="btn btn-ghost btn-xs">
              导入 LRC 文件
              <input type="file" accept=".lrc,.txt" hidden @change="importLyricFile($event, lyricForm)" />
            </label>
            <button type="button" class="btn btn-ghost btn-xs" :disabled="lyricForm.generating" @click="generateSongLyric">
              {{ lyricForm.generating ? '生成中…' : 'AI 生成歌词' }}
            </button>
          </div>
        </div>
        <textarea
          v-model="lyricForm.lyric"
          class="input textarea lyric-input"
          rows="10"
          maxlength="6000"
          placeholder="点「AI 生成歌词」生成，或粘贴自己的 LRC 歌词（[mm:ss.xx]歌词）"
        />
        <span class="upload-hint">保存后会按平台规则重新提交审核，AI 通过后自动重新上架</span>
      </div>
      <p v-if="lyricError" class="form-error">{{ lyricError }}</p>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="lyricForm.open = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="lyricForm.saving || lyricForm.generating" @click="saveSongLyric">
          {{ lyricForm.saving ? '保存中…' : '保存并重新提交' }}
        </button>
      </template>
    </BaseModal>

    <ConfirmDialog
      :model-value="!!removeTarget"
      title="删除作品"
      :message="removeTarget ? `确定删除《${removeTarget.title}》吗？删除后不可恢复${removeTarget.publishStatus === 'PUBLISHED' ? '，且会立即从曲库与检索中移除' : ''}。` : ''"
      confirm-text="删除"
      danger
      :loading="removing"
      @update:model-value="(v) => { if (!v) removeTarget = null }"
      @confirm="confirmRemove"
    />

    <!-- 发布动态（SRS CRE-05） -->
    <BaseModal
      v-model="momentForm.open"
      title="发布动态"
      subtitle="发布后展示在前台你的歌手主页；可关联自己的作品"
      width="600px"
    >
      <div class="form-grid">
        <div class="field full">
          <label class="field-label">正文 *</label>
          <textarea v-model="momentForm.content" class="input textarea" rows="5" maxlength="500" placeholder="聊聊新歌、创作日常或演出信息…" />
          <span class="level-hint">{{ momentForm.content.length }} / 500</span>
        </div>
        <div class="field full">
          <label class="field-label">动态类型</label>
          <div class="media-switch">
            <button
              type="button"
              class="media-option"
              :class="{ active: momentForm.mediaType === 'IMAGE' }"
              @click="momentForm.mediaType = 'IMAGE'"
            >
              图文
            </button>
            <button
              type="button"
              class="media-option"
              :class="{ active: momentForm.mediaType === 'VIDEO' }"
              @click="momentForm.mediaType = 'VIDEO'"
            >
              视频
            </button>
          </div>
        </div>
        <div v-if="momentForm.mediaType === 'IMAGE'" class="field full">
          <label class="field-label">图片（最多 9 张，从本机选择，单张 ≤5MB）</label>
          <div class="moment-upload-grid">
            <div v-for="(src, i) in momentForm.images" :key="src" class="moment-upload-item">
              <img :src="src" :alt="`动态图片 ${i + 1}`" />
              <button type="button" class="moment-upload-remove" title="移除" @click="removeMomentImage(i)">×</button>
            </div>
            <label v-if="momentForm.images.length < 9" class="moment-upload-add" :class="{ 'is-busy': momentForm.uploadingImages }">
              {{ momentForm.uploadingImages ? '上传中…' : '+ 添加图片' }}
              <input
                type="file"
                accept="image/jpeg,image/png,image/webp,image/gif"
                multiple
                hidden
                :disabled="momentForm.uploadingImages"
                @change="pickMomentImages"
              />
            </label>
          </div>
          <span class="upload-hint">上传后的图片会随动态保存，前台歌手主页按九宫格展示</span>
        </div>
        <div v-else class="field full">
          <label class="field-label">视频文件（MP4 / WebM / MOV，≤ 200MB）</label>
          <div class="video-upload">
            <label class="btn btn-ghost btn-sm video-pick">
              {{ momentForm.uploadingVideo ? '上传中…' : momentForm.videoUrl ? '重新选择视频' : '选择视频' }}
              <input type="file" accept="video/mp4,video/webm,video/quicktime,video/x-m4v,video/ogg" hidden @change="pickMomentVideo" />
            </label>
            <span v-if="momentForm.videoUrl" class="faint video-name">已上传：{{ momentForm.videoUrl.split('/').pop() }}</span>
          </div>
          <video v-if="momentForm.videoUrl" :src="momentForm.videoUrl" class="moment-video preview" controls preload="metadata" />
        </div>
        <div class="field full">
          <label class="field-label">关联歌曲（选填）</label>
          <select v-model="momentForm.songId" class="input">
            <option value="">不关联</option>
            <option v-for="song in songs" :key="song.id" :value="song.id">{{ song.title }}</option>
          </select>
        </div>
      </div>
      <p v-if="momentForm.error" class="form-error">{{ momentForm.error }}</p>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="momentForm.open = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="momentForm.saving" @click="publishMoment">
          {{ momentForm.saving ? '发布中…' : '发布' }}
        </button>
      </template>
    </BaseModal>

    <!-- 新建推广委托（SRS CRE-06） -->
    <BaseModal
      v-model="promoForm.open"
      title="新建推广委托"
      subtitle="委托平台推广你的作品，提交时按预算扣除星币；审核驳回会原路退还"
      width="600px"
    >
      <div class="form-grid">
        <div class="field full">
          <label class="field-label">委托标题 *</label>
          <input v-model="promoForm.title" class="input" maxlength="80" placeholder="例如：新歌首发推广" />
        </div>
        <div class="field">
          <label class="field-label">推广歌曲 *</label>
          <select v-model="promoForm.songId" class="input">
            <option value="">请选择</option>
            <option v-for="song in songs" :key="song.id" :value="song.id">{{ song.title }}</option>
          </select>
        </div>
        <div class="field">
          <label class="field-label">预算（星币，至少 500）*</label>
          <input v-model.number="promoForm.budgetCoin" class="input" type="number" min="500" step="100" />
        </div>
        <div class="field">
          <label class="field-label">投放开始日期 *</label>
          <input v-model="promoForm.startDate" class="input" type="date" />
        </div>
        <div class="field">
          <label class="field-label">投放结束日期 *</label>
          <input v-model="promoForm.endDate" class="input" type="date" />
        </div>
        <p class="field-label full level-hint">同一时间最多 3 个进行中的推广委托；起止日期用于平台排期</p>
        <div class="field full">
          <label class="field-label">说明（选填）</label>
          <textarea v-model="promoForm.note" class="input textarea" rows="3" maxlength="200" placeholder="期望的投放形式、目标人群…" />
        </div>
      </div>
      <p v-if="promoForm.error" class="form-error">{{ promoForm.error }}</p>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="promoForm.open = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="promoForm.saving" @click="submitPromotion">
          {{ promoForm.saving ? '提交中…' : '提交委托' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal
      v-model="withdrawOpen"
      title="申请提现"
      subtitle="仅已结算收益可提现；提交后由平台审核打款"
      width="520px"
    >
      <div class="withdraw-form">
        <p class="field-label">提现档位</p>
        <div class="withdraw-tiers">
          <button
            v-for="tier in incomeSummary?.tiers || []"
            :key="tier.coins"
            type="button"
            class="withdraw-tier"
            :class="{ active: withdrawCoins === tier.coins }"
            @click="withdrawCoins = tier.coins"
          >
            <strong>{{ tier.coins }}</strong>
            <span>星币 ≈ {{ moneyText(tier.amountYuan) }}</span>
          </button>
        </div>
        <p v-if="withdrawAccountsLoading" class="withdraw-hint">正在加载收款账户…</p>
        <template v-else-if="withdrawAccounts.length">
          <label class="field">
            <span class="field-label">收款账户（已绑定）</span>
            <select v-model.number="withdrawAccountId" class="input">
              <option v-for="account in withdrawAccounts" :key="account.id" :value="account.id">
                {{ payoutChannelText(account.channel) }} · {{ account.maskedAccountNo }}（{{ account.accountName }}）
              </option>
            </select>
          </label>
        </template>
        <div v-else class="payout-missing">
          <p>还没有绑定收款账户，请先到个人中心绑定支付宝 / 微信 / 银行卡。</p>
          <router-link class="btn btn-ghost btn-sm" to="/profile">去绑定</router-link>
        </div>
        <p class="withdraw-hint">
          当前可提现 <strong>{{ formatCount(incomeSummary?.withdrawable) }}</strong> 星币，本次申请
          <strong>{{ formatCount(withdrawCoins) }}</strong> 星币
        </p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="withdrawOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="withdrawing || !withdrawAccountId" @click="submitWithdraw">
          {{ withdrawing ? '提交中…' : '提交申请' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
/* 审核未通过原因（AI 自动打回时展示给音乐人） */
.reject-note {
  margin: 2px 0 0;
  max-width: 260px;
  font-size: 12px;
  line-height: 1.4;
  color: #ff9b9b;
  word-break: break-all;
}

/* 动态列表（SRS CRE-05） */
.moment-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.moment-item {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid var(--line-soft);
}

.moment-main {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.moment-content {
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-dim);
  white-space: pre-wrap;
}

.moment-images {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.moment-images img {
  width: 64px;
  height: 64px;
  border-radius: 8px;
  object-fit: cover;
  border: 1px solid var(--line);
}

.moment-meta {
  font-size: 11.5px;
}

.moment-video {
  width: 100%;
  max-width: 420px;
  max-height: 360px;
  border-radius: 12px;
  background: #000;
  border: 1px solid var(--line);
}

.moment-video.preview {
  max-width: 100%;
  margin-top: 8px;
}

.moment-upload-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.moment-upload-item {
  position: relative;
  width: 84px;
  height: 84px;
}

.moment-upload-item img {
  width: 100%;
  height: 100%;
  border-radius: 10px;
  object-fit: cover;
  border: 1px solid var(--line);
}

.moment-upload-remove {
  position: absolute;
  top: -7px;
  right: -7px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  border: none;
  background: rgba(10, 12, 22, 0.9);
  color: #f9a8b4;
  font-size: 14px;
  line-height: 1;
  cursor: pointer;
}

.moment-upload-add {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 84px;
  height: 84px;
  border-radius: 10px;
  border: 1px dashed var(--line-soft);
  color: var(--text-dim);
  font-size: 12px;
  text-align: center;
  cursor: pointer;
  transition: all 0.2s;
}

.moment-upload-add:hover {
  color: var(--text);
  border-color: var(--accent);
}

.moment-upload-add.is-busy {
  opacity: 0.6;
  cursor: wait;
}

.moment-tag {
  display: inline-block;
  margin-right: 6px;
  padding: 1px 7px;
  border-radius: 99px;
  font-size: 10.5px;
  color: #a7f3d0;
  background: rgba(16, 185, 129, 0.14);
}

.media-switch {
  display: flex;
  gap: 8px;
}

.media-option {
  padding: 6px 16px;
  border-radius: 99px;
  font-size: 12.5px;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line);
}

.media-option.active {
  color: #0a0c16;
  font-weight: 700;
  border-color: transparent;
  background: var(--accent-gradient);
}

.video-upload {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.video-pick {
  cursor: pointer;
}

.video-name {
  font-size: 11.5px;
  word-break: break-all;
}

/* 收益与提现（SRS SET-02 / SET-03） */
.income-panel {
  padding-bottom: 18px;
}

.income-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 12px;
}

.income-item {
  padding: 12px 14px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line-soft);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.income-item em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-dim);
}

.income-item strong {
  font-size: 18px;
  font-variant-numeric: tabular-nums;
}

.income-item.highlight strong {
  color: #f5d76e;
}

.income-tables {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  margin-top: 6px;
}

.block-title {
  font-size: 13px;
  color: var(--text-dim);
  margin-bottom: 8px;
}

.income-table-block {
  min-width: 0;
}

.withdraw-form {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.withdraw-tiers {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.withdraw-tier {
  flex: 1;
  min-width: 130px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px 14px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  color: var(--text-dim);
  transition: all 0.2s;
}

.withdraw-tier strong {
  font-size: 16px;
  color: var(--text);
}

.withdraw-tier span {
  font-size: 11.5px;
}

.withdraw-tier:hover {
  border-color: var(--line-strong);
}

.withdraw-tier.active {
  border-color: transparent;
  background: linear-gradient(135deg, rgba(245, 215, 110, 0.22), rgba(251, 191, 36, 0.12));
}

.withdraw-tier.active strong {
  color: #f5d76e;
}

.withdraw-hint {
  font-size: 12.5px;
  color: var(--text-faint);
}

.withdraw-hint strong {
  color: #f5d76e;
}

.payout-missing {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 12px;
  border: 1px dashed rgba(248, 113, 113, 0.35);
  background: rgba(248, 113, 113, 0.06);
  font-size: 12.5px;
  color: var(--text-dim);
}

@media (max-width: 960px) {
  .income-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .income-tables {
    grid-template-columns: minmax(0, 1fr);
  }
}

.creator-page {
  max-width: 1180px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 22px;
}

.eyebrow {
  font-size: 12px;
  letter-spacing: 0.16em;
  color: var(--text-faint);
  margin-bottom: 8px;
}

.head h1 {
  font-size: 28px;
  margin-bottom: 10px;
}

.sub {
  max-width: 720px;
  font-size: 13px;
  line-height: 1.75;
  color: var(--text-dim);
}

.head-actions {
  display: flex;
  gap: 10px;
  flex-shrink: 0;
}

.apply-card {
  border-radius: 20px;
  padding: 30px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  align-items: flex-start;
}

.apply-card h2 {
  font-size: 18px;
}

.benefits {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 10px;
  color: var(--text-dim);
  font-size: 13.5px;
}

.benefits li {
  display: flex;
  align-items: center;
  gap: 8px;
}

.hero {
  position: relative;
  border-radius: 22px;
  overflow: hidden;
  margin-bottom: 18px;
}

.hero-cover {
  height: 120px;
  background: var(--accent-gradient);
  background-size: cover;
  background-position: center;
  opacity: 0.55;
}

.hero-main {
  display: flex;
  gap: 18px;
  align-items: flex-end;
  padding: 0 24px 22px;
  margin-top: -44px;
}

.avatar {
  width: 88px;
  height: 88px;
  border-radius: 50%;
  overflow: hidden;
  display: grid;
  place-items: center;
  background: var(--accent-gradient);
  color: #0a0c16;
  font-size: 30px;
  font-weight: 700;
  border: 3px solid rgba(255, 255, 255, 0.12);
  flex-shrink: 0;
}

.avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.hero-meta h2 {
  font-size: 22px;
  display: flex;
  align-items: center;
  gap: 10px;
}

.badge {
  font-size: 11px;
  padding: 3px 9px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.12);
  color: var(--text);
  font-weight: 500;
}

.tags {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 12.5px;
  color: var(--text-dim);
}

.bio {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-faint);
  max-width: 720px;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 14px;
}

.stat-card.income-card strong {
  color: #f5d76e;
}

.stat-card {
  border-radius: 16px;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.stat-card em {
  font-style: normal;
  font-size: 12px;
  color: var(--text-dim);
}

.stat-card strong {
  font-size: 22px;
  font-variant-numeric: tabular-nums;
}

.income-note {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12.5px;
  color: var(--text-faint);
  margin-bottom: 18px;
}

.income-remark {
  margin-top: 3px;
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--text-faint);
}

.panel {
  border-radius: 20px;
  padding: 18px 20px 10px;
  margin-bottom: 18px;
}

.panel-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 10px;
}

.panel-head h2 {
  font-size: 16px;
}

.range-chips {
  display: inline-flex;
  gap: 4px;
  padding: 4px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
}

.range-chip {
  height: 28px;
  padding: 0 12px;
  border-radius: 99px;
  font-size: 12px;
  color: var(--text-dim);
  transition: color 0.2s, background 0.2s;
}

.range-chip:hover {
  color: var(--text);
}

.range-chip.active {
  color: #080a14;
  font-weight: 700;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
}

.creator-trend {
  display: flex;
  align-items: flex-end;
  gap: 4px;
  height: 140px;
  padding: 8px 4px 0;
  overflow-x: auto;
}

.creator-trend-item {
  flex: 1;
  min-width: 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
  height: 100%;
}

.trend-bar {
  width: 100%;
  max-width: 22px;
  border-radius: 4px 4px 0 0;
  background: linear-gradient(180deg, #a5e5ff, #a78bfa);
  min-height: 4px;
}

.trend-value {
  font-size: 9px;
  color: var(--text-faint);
}

.trend-date {
  font-size: 9px;
  color: var(--text-faint);
  white-space: nowrap;
}

.table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

/* 表格列较多时在卡片内部横向滚动，避免撑破移动端页面 */
.table-wrap {
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
  margin: 0 -6px;
  padding: 0 6px;
}

.table-wrap .table {
  min-width: 470px;
}

/* 窄屏隐藏次要列（曲风 / 时长 / 收藏等），保留核心信息不横滚 */
@media (max-width: 640px) {
  .table-wrap .table {
    min-width: 0;
  }

  .sm-hide {
    display: none;
  }

  .table th,
  .table td {
    padding: 10px 6px;
  }

  .status {
    font-size: 10.5px;
    padding: 1px 6px;
    margin-right: 0;
  }

  .lb-full {
    display: none;
  }

  .lb-short {
    display: inline;
  }

  .ops-group {
    flex-direction: column;
    align-items: flex-end;
    gap: 4px;
  }

  .xs-only {
    display: inline-block;
  }
}

.table th,
.table td {
  padding: 11px 10px;
  text-align: left;
  border-bottom: 1px solid var(--line-soft);
}

.table th {
  font-size: 12px;
  color: var(--text-dim);
  font-weight: 600;
  white-space: nowrap;
}

.table tbody tr:last-child td {
  border-bottom: none;
}

.num {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.idx {
  width: 40px;
  color: var(--text-faint);
}

.ops {
  text-align: right;
  white-space: nowrap;
}

.ops-group {
  display: inline-flex;
  gap: 6px;
  justify-content: flex-end;
}

.btn-xs.danger {
  color: #f9a8b4;
}

.btn-xs.danger:hover {
  color: #ff6b81;
  background: rgba(255, 107, 129, 0.12);
}

.status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  background: rgba(255, 255, 255, 0.08);
  margin-right: 6px;
  white-space: nowrap;
}

.status.muted {
  color: var(--text-faint);
}

.placeholder {
  padding: 40px;
  text-align: center;
  color: var(--text-dim);
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.field.full {
  grid-column: 1 / -1;
}

.field-label {
  font-size: 12.5px;
  color: var(--text-dim);
}

.field-label.full {
  grid-column: 1 / -1;
}

.level-hint {
  color: var(--text-faint);
  line-height: 1.6;
}

.textarea {
  resize: vertical;
  min-height: 84px;
}

/* 头像 / 封面本地图片上传 */
.upload {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 12px;
  border-radius: 14px;
  border: 1px dashed var(--line-strong);
  background: rgba(255, 255, 255, 0.03);
}

.upload-thumb {
  display: grid;
  place-items: center;
  object-fit: cover;
  background: rgba(255, 255, 255, 0.06);
  color: var(--text-faint);
  flex-shrink: 0;
}

.upload-thumb.avatar {
  width: 60px;
  height: 60px;
  border-radius: 50%;
}

.upload-thumb.cover {
  width: 132px;
  height: 60px;
  border-radius: 10px;
}

.upload-thumb.audio {
  width: 60px;
  height: 60px;
  border-radius: 10px;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.12);
}

.upload-thumb.empty {
  border: 1px dashed var(--line-soft);
}

.lyric-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.lyric-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.frozen-note {
  color: #ffd9a8;
}

.lyric-input {
  height: auto;
  padding: 12px 16px;
  line-height: 1.7;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 13px;
  resize: vertical;
}

.upload-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.upload-actions {
  display: flex;
  gap: 8px;
}

.upload-hint {
  font-size: 11.5px;
  color: var(--text-faint);
}

.upload-input {
  display: none;
}

.form-error {
  margin-top: 12px;
  font-size: 12.5px;
  color: #ff9aa8;
}

.btn-xs {
  padding: 5px 10px;
  font-size: 12px;
}

/* 宽屏显示完整「提交审核」；「发布」状态在宽屏有独立列，窄屏才合并到审核列 */
@media (min-width: 641px) {
  .lb-short,
  .xs-only {
    display: none;
  }
}

@media (max-width: 960px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .creator-page {
    padding-left: 16px;
    padding-right: 16px;
  }

  .head {
    flex-direction: column;
  }

  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .hero-main {
    flex-direction: column;
    align-items: flex-start;
  }

  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>


