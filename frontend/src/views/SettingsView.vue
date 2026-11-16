<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { userApi } from '@/api/user'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import { useVipStore } from '@/stores/vip'
import UserAvatar from '@/components/UserAvatar.vue'
import AppIcon from '@/components/AppIcon.vue'
import ToggleSwitch from '@/components/ToggleSwitch.vue'

const userStore = useUserStore()
const toast = useToastStore()
const vip = useVipStore()

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const PHONE_RE = /^1[3-9]\d{9}$/
const CODE_RE = /^\d{6}$/
const RESEND_SECONDS = 60

const passwordSaving = ref(false)
const passwordError = ref('')
const showPassword = reactive({ oldPassword: false, newPassword: false, confirm: false })
const passwordForm = reactive({ oldPassword: '', newPassword: '', confirm: '' })

// 短信 / 邮箱验证码登录自动建号的账号从没设置过密码（后端 hasPassword=false），
// 这类账号第一次只需要「新密码 + 确认」，不应要求原密码
const passwordSet = computed(() => userStore.user?.hasPassword !== false)

function createBinding() {
  return {
    target: '',
    code: '',
    devCode: '',
    hint: '',
    error: '',
    sending: false,
    saving: false,
    countdown: 0
  }
}

const bindings = reactive({
  PHONE: createBinding(),
  EMAIL: createBinding()
})

const channels = [
  {
    key: 'PHONE',
    icon: 'phone',
    title: '换绑手机号',
    fieldLabel: '新手机号',
    placeholder: '11 位手机号',
    maxlength: 11,
    current: () => userStore.user?.phone || '',
    validate: (value) => (PHONE_RE.test(value) ? '' : '手机号格式不正确，请输入 11 位大陆手机号')
  },
  {
    key: 'EMAIL',
    icon: 'mail',
    title: '换绑邮箱',
    fieldLabel: '新邮箱',
    placeholder: 'you@example.com',
    maxlength: 100,
    current: () => userStore.user?.email || '',
    validate: (value) => (EMAIL_RE.test(value) ? '' : '邮箱格式不正确')
  }
]

const user = computed(() => userStore.user || {})
const maskedPhone = computed(() => maskPhone(user.value.phone))
const maskedEmail = computed(() => maskEmail(user.value.email))

const NOTIFY_KEYS = ['notifyComment', 'notifyLike', 'notifyFollow', 'notifyMsg', 'notifySystem']
const notifyLoading = ref(true)
const notifySaving = ref(false)
const notifyError = ref('')
const notify = ref({
  notifyComment: true,
  notifyLike: true,
  notifyFollow: true,
  notifyMsg: true,
  notifySystem: true,
  preferredQuality: 'STANDARD'
})
/** 默认音质（ACC-03）：STANARD / HQ / LOSSLESS */
const QUALITY_OPTIONS = [
  { value: 'STANDARD', label: '标准音质', need: '' },
  { value: 'HQ', label: '高品音质', need: 'VIP' },
  { value: 'LOSSLESS', label: '无损音质', need: 'SVIP' }
]
const qualitySaving = ref(false)
const notifyItems = [
  { key: 'notifyComment', icon: 'message', title: '评论与回复', desc: '有人评论我的歌单、或在评论区回复我时提醒我' },
  { key: 'notifyLike', icon: 'heart', title: '点赞', desc: '我的歌单、评论被其他听众点赞时提醒我' },
  { key: 'notifyFollow', icon: 'user', title: '新增关注', desc: '有新的听众关注我时提醒我' },
  { key: 'notifyMsg', icon: 'mail', title: '私信', desc: '收到新的私信时提醒我（消息中心上线后生效）' },
  { key: 'notifySystem', icon: 'bell', title: '系统与公告', desc: '账号安全提醒、平台活动与版本更新公告' }
]

function pickFlags(data) {
  const flags = {}
  for (const key of NOTIFY_KEYS) {
    if (typeof data[key] === 'boolean') flags[key] = data[key]
  }
  return flags
}

async function loadNotificationSettings() {
  notifyLoading.value = true
  notifyError.value = ''
  try {
    const data = await userApi.notificationSettings()
    if (data) {
      notify.value = { ...notify.value, ...pickFlags(data) }
      if (data.preferredQuality) notify.value.preferredQuality = data.preferredQuality
    }
  } catch (e) {
    notifyError.value = e.message || '通知偏好加载失败'
  } finally {
    notifyLoading.value = false
  }
}

/** 保存默认音质（ACC-03）：与通知偏好同一接口，payload 增加 preferredQuality */
async function saveQuality(value) {
  const previous = notify.value.preferredQuality
  notify.value.preferredQuality = value
  qualitySaving.value = true
  notifyError.value = ''
  try {
    const data = await userApi.updateNotificationSettings({ preferredQuality: value })
    if (data?.preferredQuality) notify.value.preferredQuality = data.preferredQuality
    toast.success('默认音质已保存')
  } catch (e) {
    notify.value.preferredQuality = previous
    notifyError.value = e.message || '保存失败，请稍后再试'
    toast.error(notifyError.value)
  } finally {
    qualitySaving.value = false
  }
}

async function toggleNotify(item) {
  if (notifySaving.value) return
  const previous = notify.value[item.key]
  const next = !previous
  notify.value[item.key] = next
  notifySaving.value = true
  notifyError.value = ''
  try {
    const data = await userApi.updateNotificationSettings({ [item.key]: next })
    if (data) notify.value = { ...notify.value, ...pickFlags(data) }
    toast.success(`${item.title}通知已${next ? '开启' : '关闭'}`)
  } catch (e) {
    notify.value[item.key] = previous
    notifyError.value = e.message || '保存失败，请稍后再试'
    toast.error(notifyError.value)
  } finally {
    notifySaving.value = false
  }
}

async function setAllNotify(value) {
  if (notifySaving.value) return
  const backup = { ...notify.value }
  const patch = {}
  for (const key of NOTIFY_KEYS) {
    notify.value[key] = value
    patch[key] = value
  }
  notifySaving.value = true
  notifyError.value = ''
  try {
    const data = await userApi.updateNotificationSettings(patch)
    if (data) notify.value = { ...notify.value, ...pickFlags(data) }
    toast.success(value ? '已开启全部通知' : '已关闭全部通知')
  } catch (e) {
    notify.value = backup
    notifyError.value = e.message || '保存失败，请稍后再试'
    toast.error(notifyError.value)
  } finally {
    notifySaving.value = false
  }
}

let countdownTimer = null

function startCountdownTimer() {
  if (countdownTimer) return
  countdownTimer = setInterval(() => {
    let active = false
    for (const key of ['PHONE', 'EMAIL']) {
      const binding = bindings[key]
      if (binding.countdown > 0) {
        binding.countdown -= 1
        if (binding.countdown > 0) active = true
      }
    }
    if (!active) {
      clearInterval(countdownTimer)
      countdownTimer = null
    }
  }, 1000)
}

function startCountdown(key, seconds) {
  bindings[key].countdown = seconds > 0 ? seconds : RESEND_SECONDS
  startCountdownTimer()
}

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

function validatePassword() {
  if (passwordSet.value && !passwordForm.oldPassword) return '请输入原密码'
  // ACC-04：8-20 位且同时包含字母和数字
  if (!/^(?=.*[A-Za-z])(?=.*\d)[\S]{8,20}$/.test(passwordForm.newPassword)) {
    return '新密码需为 8-20 位，且同时包含字母和数字'
  }
  if (passwordSet.value && passwordForm.newPassword === passwordForm.oldPassword) return '新密码不能与原密码相同'
  if (passwordForm.newPassword !== passwordForm.confirm) return '两次输入的新密码不一致'
  return ''
}

async function savePassword() {
  passwordError.value = ''
  const message = validatePassword()
  if (message) {
    passwordError.value = message
    return
  }
  passwordSaving.value = true
  try {
    await userApi.changePassword(
      passwordSet.value
        ? { oldPassword: passwordForm.oldPassword, newPassword: passwordForm.newPassword }
        : { newPassword: passwordForm.newPassword }
    )
    passwordForm.oldPassword = ''
    passwordForm.newPassword = ''
    passwordForm.confirm = ''
    toast.success(passwordSet.value ? '密码修改成功，请使用新密码登录' : '登录密码设置成功，下次可用密码登录')
    // 设置成功后刷新用户信息，卡片从「设置密码」切回「修改密码」
    await userStore.fetchMe()
  } catch (e) {
    passwordError.value = e.message || '修改失败，请稍后再试'
  } finally {
    passwordSaving.value = false
  }
}

/* -------------------------------------------------- 实名认证（ACC-05） */
const realName = ref({ verified: false, realName: '', maskedIdCardNo: '' })
const realNameLoading = ref(true)
const realNameSaving = ref(false)
const realNameError = ref('')
const realNameForm = reactive({ realName: '', idCardNo: '' })

async function loadRealName() {
  realNameLoading.value = true
  try {
    const data = await userApi.realNameStatus()
    realName.value = {
      verified: Boolean(data?.verified),
      realName: data?.realName || '',
      maskedIdCardNo: data?.maskedIdCardNo || ''
    }
  } catch (e) {
    realNameError.value = e.message || '实名状态加载失败'
  } finally {
    realNameLoading.value = false
  }
}

async function submitRealName() {
  realNameError.value = ''
  const name = realNameForm.realName.trim()
  const idCard = realNameForm.idCardNo.trim()
  if (!name) {
    realNameError.value = '请输入真实姓名'
    return
  }
  if (!/^\d{17}[\dXx]$/.test(idCard)) {
    realNameError.value = '请输入正确的 18 位身份证号'
    return
  }
  realNameSaving.value = true
  try {
    const data = await userApi.submitRealName({ realName: name, idCardNo: idCard })
    realName.value = {
      verified: Boolean(data?.verified ?? true),
      realName: data?.realName || name,
      maskedIdCardNo: data?.maskedIdCardNo || ''
    }
    realNameForm.realName = ''
    realNameForm.idCardNo = ''
    toast.success('实名认证成功')
  } catch (e) {
    realNameError.value = e.message || '实名认证失败'
  } finally {
    realNameSaving.value = false
  }
}

async function sendCode(channel) {
  const binding = bindings[channel.key]
  binding.error = ''
  binding.hint = ''
  const target = binding.target.trim()
  if (!target) {
    binding.error = `请输入${channel.fieldLabel}`
    return
  }
  if (channel.current() && target.toLowerCase() === channel.current().toLowerCase()) {
    binding.error = `${channel.fieldLabel.replace('新', '')}与当前绑定相同，无需换绑`
    return
  }
  const invalid = channel.validate(target)
  if (invalid) {
    binding.error = invalid
    return
  }
  binding.sending = true
  try {
    const result = await userApi.sendBindCode({ channel: channel.key, target })
    binding.devCode = result?.devCode || ''
    if (binding.devCode) {
      binding.code = binding.devCode
      binding.hint = `演示环境验证码 ${binding.devCode} 已自动填入（后端日志同样可查）`
    } else {
      binding.hint = `验证码已发送至 ${result?.target || target}，5 分钟内有效`
    }
    startCountdown(channel.key, result?.resendAfter || RESEND_SECONDS)
    toast.success('验证码已发送')
  } catch (e) {
    binding.error = e.message || '验证码发送失败'
  } finally {
    binding.sending = false
  }
}

async function submitBinding(channel) {
  const binding = bindings[channel.key]
  binding.error = ''
  const target = binding.target.trim()
  if (!target) {
    binding.error = `请输入${channel.fieldLabel}`
    return
  }
  const invalid = channel.validate(target)
  if (invalid) {
    binding.error = invalid
    return
  }
  if (!CODE_RE.test(binding.code.trim())) {
    binding.error = '请输入 6 位数字验证码'
    return
  }
  binding.saving = true
  try {
    const updated = await userApi.bindContact({
      channel: channel.key,
      target,
      code: binding.code.trim()
    })
    if (updated) userStore.applyUser(updated)
    toast.success(`${channel.title}成功`)
    Object.assign(binding, {
      target: '',
      code: '',
      devCode: '',
      hint: '',
      error: '',
      countdown: 0
    })
  } catch (e) {
    binding.error = e.message || '绑定失败，请稍后再试'
  } finally {
    binding.saving = false
  }
}

onMounted(async () => {
  await Promise.all([userStore.fetchMe(), loadNotificationSettings(), loadRealName()])
})

onBeforeUnmount(() => {
  if (countdownTimer) {
    clearInterval(countdownTimer)
    countdownTimer = null
  }
})
</script>

<template>
  <div class="settings-page page">
    <div class="container">
      <header class="settings-head">
        <p class="eyebrow">SETTINGS · 账号设置</p>
        <h1>隐私与安全</h1>
        <p class="head-sub">更换登录密码、换绑手机号与邮箱。敏感操作都会经过验证码确认，保障账号安全。</p>
      </header>

      <div class="settings-grid">
        <aside class="side-card glass">
          <UserAvatar :src="userStore.avatar" :name="userStore.displayName" :size="76" ring :vip-type="vip.active ? (vip.status?.vipType || userStore.user?.vipType) : ''" />
          <h2>{{ userStore.displayName }}</h2>
          <p class="side-username">@{{ user.username || '—' }}</p>

          <div class="side-rows">
            <div class="side-row">
              <span><AppIcon name="phone" :size="14" /> 手机号</span>
              <strong>{{ maskedPhone }}</strong>
            </div>
            <div class="side-row">
              <span><AppIcon name="mail" :size="14" /> 邮箱</span>
              <strong>{{ maskedEmail }}</strong>
            </div>
            <div class="side-row">
              <span><AppIcon name="shield" :size="14" /> 账号状态</span>
              <strong class="ok">正常</strong>
            </div>
          </div>

          <p class="side-tip">
            修改绑定后，新的手机号 / 邮箱可用于登录与找回密码，请务必确认填写正确。
          </p>

          <router-link to="/profile" class="btn btn-ghost btn-sm side-back">
            <AppIcon name="chevron-left" :size="14" />
            返回个人中心
          </router-link>
        </aside>

        <div class="settings-main">
          <section class="card glass">
            <header class="card-head">
              <div class="card-title">
                <span class="card-icon"><AppIcon name="lock" :size="17" /></span>
                <div>
                  <h3>{{ passwordSet ? '登录密码' : '设置登录密码' }}</h3>
                  <p v-if="passwordSet">定期更换密码，避免在其他站点重复使用同一密码</p>
                  <p v-else>你是用验证码登录创建的账号，还没有设置登录密码；设置后即可用账号密码登录，无需原密码</p>
                </div>
              </div>
            </header>

            <div class="form-grid">
              <div v-if="passwordSet" class="field full">
                <label class="field-label">原密码</label>
                <div class="input-wrap">
                  <input
                    v-model="passwordForm.oldPassword"
                    class="input"
                    :type="showPassword.oldPassword ? 'text' : 'password'"
                    autocomplete="current-password"
                    placeholder="请输入当前密码"
                  />
                  <button class="eye" type="button" @click="showPassword.oldPassword = !showPassword.oldPassword">
                    <AppIcon :name="showPassword.oldPassword ? 'eye-off' : 'eye'" :size="16" />
                  </button>
                </div>
              </div>
              <div class="field">
                <label class="field-label">新密码</label>
                <div class="input-wrap">
                  <input
                    v-model="passwordForm.newPassword"
                    class="input"
                    :type="showPassword.newPassword ? 'text' : 'password'"
                    autocomplete="new-password"
                    placeholder="8-20 位，含字母和数字"
                  />
                  <button class="eye" type="button" @click="showPassword.newPassword = !showPassword.newPassword">
                    <AppIcon :name="showPassword.newPassword ? 'eye-off' : 'eye'" :size="16" />
                  </button>
                </div>
              </div>
              <div class="field">
                <label class="field-label">确认新密码</label>
                <div class="input-wrap">
                  <input
                    v-model="passwordForm.confirm"
                    class="input"
                    :type="showPassword.confirm ? 'text' : 'password'"
                    autocomplete="new-password"
                    placeholder="再次输入新密码"
                  />
                  <button class="eye" type="button" @click="showPassword.confirm = !showPassword.confirm">
                    <AppIcon :name="showPassword.confirm ? 'eye-off' : 'eye'" :size="16" />
                  </button>
                </div>
              </div>
            </div>

            <p v-if="passwordError" class="form-error">{{ passwordError }}</p>

            <div class="form-actions">
              <button class="btn btn-primary btn-sm" :disabled="passwordSaving" @click="savePassword">
                {{ passwordSaving ? '提交中…' : (passwordSet ? '保存新密码' : '设置密码') }}
              </button>
            </div>
          </section>

          <section v-for="channel in channels" :key="channel.key" class="card glass">
            <header class="card-head">
              <div class="card-title">
                <span class="card-icon"><AppIcon :name="channel.icon" :size="17" /></span>
                <div>
                  <h3>{{ channel.title }}</h3>
                  <p>
                    当前绑定：
                    <strong class="current">{{ channel.key === 'PHONE' ? maskedPhone : maskedEmail }}</strong>
                    ，换绑需验证新账号
                  </p>
                </div>
              </div>
            </header>

            <div class="form-grid">
              <div class="field">
                <label class="field-label">{{ channel.fieldLabel }}</label>
                <input
                  v-model="bindings[channel.key].target"
                  class="input"
                  :maxlength="channel.maxlength"
                  :placeholder="channel.placeholder"
                  autocomplete="off"
                />
              </div>
              <div class="field">
                <label class="field-label">验证码</label>
                <div class="code-row">
                  <input
                    v-model="bindings[channel.key].code"
                    class="input"
                    maxlength="6"
                    inputmode="numeric"
                    placeholder="6 位数字"
                    autocomplete="one-time-code"
                  />
                  <button
                    class="btn btn-ghost btn-sm code-btn"
                    :disabled="bindings[channel.key].sending || bindings[channel.key].countdown > 0"
                    @click="sendCode(channel)"
                  >
                    {{
                      bindings[channel.key].countdown > 0
                        ? `${bindings[channel.key].countdown}s 后重发`
                        : bindings[channel.key].sending
                          ? '发送中…'
                          : '发送验证码'
                    }}
                  </button>
                </div>
              </div>
            </div>

            <p v-if="bindings[channel.key].hint" class="form-hint">
              <AppIcon name="send" :size="13" />
              {{ bindings[channel.key].hint }}
            </p>
            <p v-if="bindings[channel.key].error" class="form-error">{{ bindings[channel.key].error }}</p>

            <div class="form-actions">
              <button
                class="btn btn-primary btn-sm"
                :disabled="bindings[channel.key].saving"
                @click="submitBinding(channel)"
              >
                {{ bindings[channel.key].saving ? '提交中…' : `确认${channel.title}` }}
              </button>
            </div>
          </section>

          <section class="card glass">
            <header class="card-head">
              <div class="card-title">
                <span class="card-icon"><AppIcon name="shield" :size="17" /></span>
                <div>
                  <h3>实名认证</h3>
                  <p>绑定收款账户前需完成实名，收款人姓名须与实名一致</p>
                </div>
              </div>
            </header>

            <div v-if="realNameLoading" class="notify-skeleton">
              <div class="skeleton notify-skeleton-row" />
            </div>
            <template v-else>
              <div v-if="realName.verified" class="realname-verified">
                <span class="realname-badge"><AppIcon name="shield" :size="16" /> 已实名</span>
                <div class="realname-info">
                  <strong>{{ realName.realName }}</strong>
                  <em>{{ realName.maskedIdCardNo }}</em>
                </div>
              </div>
              <div v-else class="form-grid">
                <div class="field">
                  <label class="field-label">真实姓名</label>
                  <input v-model="realNameForm.realName" class="input" maxlength="30" placeholder="与身份证一致" autocomplete="off" />
                </div>
                <div class="field">
                  <label class="field-label">身份证号</label>
                  <input v-model="realNameForm.idCardNo" class="input" maxlength="18" placeholder="18 位身份证号" autocomplete="off" />
                </div>
              </div>

              <p v-if="realNameError" class="form-error">{{ realNameError }}</p>

              <div v-if="!realName.verified" class="form-actions">
                <button class="btn btn-primary btn-sm" :disabled="realNameSaving" @click="submitRealName">
                  {{ realNameSaving ? '提交中…' : '提交实名认证' }}
                </button>
              </div>
            </template>
          </section>

          <section class="card glass">
            <header class="card-head with-actions">
              <div class="card-title">
                <span class="card-icon"><AppIcon name="bell" :size="17" /></span>
                <div>
                  <h3>消息通知偏好</h3>
                  <p>选择想接收的消息类型，关闭后不再生成对应的通知</p>
                </div>
              </div>
              <div class="notify-actions">
                <button class="btn btn-ghost btn-sm" :disabled="notifySaving || notifyLoading" @click="setAllNotify(true)">
                  全部开启
                </button>
                <button class="btn btn-ghost btn-sm" :disabled="notifySaving || notifyLoading" @click="setAllNotify(false)">
                  全部关闭
                </button>
              </div>
            </header>

            <div v-if="notifyLoading" class="notify-skeleton">
              <div v-for="i in 3" :key="i" class="skeleton notify-skeleton-row" />
            </div>
            <div v-else class="notify-list">
              <div v-for="item in notifyItems" :key="item.key" class="notify-row">
                <span class="notify-icon"><AppIcon :name="item.icon" :size="16" /></span>
                <div class="notify-text">
                  <strong>{{ item.title }}</strong>
                  <p>{{ item.desc }}</p>
                </div>
                <ToggleSwitch
                  :model-value="notify[item.key]"
                  :disabled="notifySaving"
                  :label="item.title"
                  @update:model-value="toggleNotify(item)"
                />
              </div>
            </div>

            <p v-if="notifyError" class="form-error">{{ notifyError }}</p>

            <div class="quality-row">
              <div class="quality-text">
                <strong><AppIcon name="disc" :size="15" /> 默认音质</strong>
                <p>播放时优先使用的音质档位；会员专享音质需对应会员身份</p>
              </div>
              <select
                class="input quality-select"
                :value="notify.preferredQuality"
                :disabled="qualitySaving || notifyLoading"
                @change="saveQuality($event.target.value)"
              >
                <option v-for="q in QUALITY_OPTIONS" :key="q.value" :value="q.value">
                  {{ q.label }}{{ q.need ? '（' + q.need + '）' : '（免费）' }}
                </option>
              </select>
            </div>

            <p class="notify-foot">
              <AppIcon name="shield" :size="13" />
              偏好设置实时保存；关闭后仍可在消息中心查看历史记录。
            </p>
          </section>

          <p class="foot-note">
            <AppIcon name="shield" :size="13" />
            验证码 5 分钟内有效，60 秒内不可重复获取；连续输错 5 次需重新获取。
          </p>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.settings-head {
  padding: 22px 0 30px;
}

.eyebrow {
  font-size: 10.5px;
  letter-spacing: 0.32em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.settings-head h1 {
  margin-top: 14px;
  font-size: clamp(26px, 3.2vw, 36px);
  font-weight: 800;
  letter-spacing: -0.02em;
}

.head-sub {
  margin-top: 12px;
  font-size: 13px;
  line-height: 1.9;
  color: var(--text-faint);
  max-width: 640px;
}

.settings-grid {
  display: grid;
  grid-template-columns: 300px 1fr;
  gap: 26px;
  align-items: start;
}

.side-card {
  padding: 28px 22px 22px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  position: sticky;
  top: calc(var(--header-height) + 24px);
}

.side-card h2 {
  margin-top: 16px;
  font-size: 17px;
  font-weight: 700;
}

.side-username {
  margin-top: 5px;
  font-size: 12px;
  color: var(--text-faint);
}

.side-rows {
  width: 100%;
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--line);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.side-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: 12.5px;
}

.side-row span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--text-faint);
}

.side-row strong {
  font-weight: 500;
  word-break: break-all;
  text-align: right;
}

.side-row .ok {
  color: var(--green);
}

.side-tip {
  margin-top: 18px;
  font-size: 11.5px;
  line-height: 1.9;
  color: var(--text-faint);
  text-align: left;
  padding: 12px 14px;
  border-radius: 12px;
  background: rgba(125, 211, 252, 0.06);
  border: 1px solid rgba(125, 211, 252, 0.16);
}

.side-back {
  margin-top: 18px;
  width: 100%;
}

.settings-main {
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.card {
  padding: 24px 26px;
}

.card-head {
  margin-bottom: 20px;
}

.card-title {
  display: flex;
  align-items: flex-start;
  gap: 14px;
}

.card-icon {
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  border-radius: 11px;
  display: grid;
  place-items: center;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.1);
  border: 1px solid rgba(125, 211, 252, 0.22);
}

.card-title h3 {
  font-size: 16px;
  font-weight: 700;
}

.card-title p {
  margin-top: 5px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--text-faint);
}

.card-title .current {
  color: var(--cyan);
  font-weight: 600;
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px 18px;
}

.form-grid .full {
  grid-column: 1 / -1;
}

.input-wrap {
  position: relative;
}

.input-wrap .input {
  padding-right: 44px;
}

.eye {
  position: absolute;
  right: 8px;
  top: 50%;
  transform: translateY(-50%);
  width: 30px;
  height: 30px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  color: var(--text-faint);
}

.eye:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.06);
}

.code-row {
  display: flex;
  gap: 10px;
}

.code-row .input {
  flex: 1;
  min-width: 0;
}

.code-btn {
  flex-shrink: 0;
  height: 46px;
  border-radius: 12px;
  font-variant-numeric: tabular-nums;
}

.form-hint {
  margin-top: 14px;
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  color: var(--cyan);
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(125, 211, 252, 0.07);
  border: 1px dashed rgba(125, 211, 252, 0.28);
}

.form-error {
  margin-top: 14px;
  font-size: 12.5px;
  color: #fca5a5;
}

.form-actions {
  margin-top: 22px;
  display: flex;
  justify-content: flex-end;
}

.card-head.with-actions {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.notify-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.notify-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.notify-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 12px 16px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.025);
  transition: border-color 0.2s, background 0.2s;
}

.notify-row:hover {
  border-color: rgba(167, 139, 250, 0.28);
  background: rgba(255, 255, 255, 0.04);
}

.notify-icon {
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  border-radius: 9px;
  display: grid;
  place-items: center;
  color: var(--violet);
  background: rgba(167, 139, 250, 0.1);
  border: 1px solid rgba(167, 139, 250, 0.22);
}

.notify-text {
  flex: 1;
  min-width: 0;
}

.notify-text strong {
  font-size: 13.5px;
  font-weight: 600;
}

.notify-text p {
  margin-top: 4px;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--text-faint);
}

.notify-skeleton {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.notify-skeleton-row {
  height: 62px;
  border-radius: 12px;
}

.notify-foot {
  margin-top: 16px;
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 11.5px;
  color: var(--text-faint);
}

.quality-row {
  margin-top: 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.025);
  flex-wrap: wrap;
}

.quality-text {
  min-width: 0;
}

.quality-text strong {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 13.5px;
  font-weight: 600;
}

.quality-text p {
  margin-top: 5px;
  font-size: 11.5px;
  color: var(--text-faint);
}

.quality-select {
  width: auto;
  min-width: 160px;
  flex-shrink: 0;
}

.realname-verified {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px 18px;
  border-radius: 12px;
  border: 1px solid rgba(125, 211, 252, 0.22);
  background: rgba(125, 211, 252, 0.06);
}

.realname-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  padding: 5px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: var(--green);
  background: rgba(74, 222, 128, 0.1);
  border: 1px solid rgba(74, 222, 128, 0.28);
}

.realname-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.realname-info strong {
  font-size: 14px;
  font-weight: 600;
}

.realname-info em {
  font-style: normal;
  font-size: 12px;
  color: var(--text-faint);
  word-break: break-all;
}

.foot-note {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 11.5px;
  color: var(--text-faint);
  padding-left: 2px;
}

@media (max-width: 960px) {
  .settings-grid {
    grid-template-columns: 1fr;
  }

  .side-card {
    position: static;
    flex-direction: row;
    flex-wrap: wrap;
    align-items: center;
    text-align: left;
    gap: 14px;
  }

  .side-card h2,
  .side-username {
    margin-top: 0;
  }

  .side-rows {
    margin-top: 0;
    padding-top: 0;
    border-top: none;
    flex: 1 1 100%;
  }

  .side-tip,
  .side-back {
    margin-top: 0;
    flex: 1 1 100%;
  }

  .form-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .quality-row {
    flex-direction: column;
    align-items: stretch;
  }

  .quality-select {
    width: 100%;
    min-width: 0;
  }
}
</style>
