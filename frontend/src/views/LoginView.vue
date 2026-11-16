<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { authApi } from '@/api/user'
import { useSmsCode } from '@/composables/useSmsCode'
import { useEmailCode } from '@/composables/useEmailCode'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { useToastStore } from '@/stores/toast'
import AuthShell from '@/components/AuthShell.vue'
import AppIcon from '@/components/AppIcon.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const library = useLibraryStore()
const toast = useToastStore()

const mode = ref('login')
const loginMode = ref(['sms', 'email'].includes(route.query.mode) ? route.query.mode : 'password')
const loading = ref(false)
const error = ref('')
const showPassword = ref(false)

const form = ref({ account: '', password: '' })
const rememberMe = ref(false)
const forgot = ref({ account: '', newPassword: '', confirm: '' })

const {
  phone: smsPhone,
  code: smsCode,
  sending: smsSending,
  countdown: smsCountdown,
  hint: smsHint,
  error: smsError,
  send: sendSmsCode
} = useSmsCode('LOGIN')

const {
  email: emailValue,
  code: emailCode,
  sending: emailSending,
  countdown: emailCountdown,
  hint: emailHint,
  error: emailError,
  send: sendEmailCode
} = useEmailCode('LOGIN')

// 找回密码同样走邮箱验证码：没有验证码就不能改密（否则知道账号+邮箱即可接管账号）
const {
  email: forgotEmail,
  code: forgotCode,
  sending: forgotSending,
  countdown: forgotCountdown,
  hint: forgotHint,
  error: forgotCodeError,
  send: sendForgotCode
} = useEmailCode('RESET')

function afterLogin() {
  library.loadAll(true)
  // 管理员登录后直接进入运营后台（ACC-01）
  if (userStore.isAdmin) {
    router.replace('/admin/dashboard')
    return
  }
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  router.replace(redirect)
}

function switchLoginMode(value) {
  loginMode.value = value
  error.value = ''
  smsError.value = ''
  emailError.value = ''
}

async function submit() {
  error.value = ''
  if (!form.value.account.trim()) {
    error.value = '请输入用户名 / 邮箱 / 手机号'
    return
  }
  if (!form.value.password) {
    error.value = '请输入密码'
    return
  }
  loading.value = true
  try {
    await userStore.login({
      account: form.value.account.trim(),
      password: form.value.password,
      rememberMe: rememberMe.value
    })
    toast.success(`欢迎回来，${userStore.displayName}`)
    afterLogin()
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}

async function submitSms() {
  error.value = ''
  smsError.value = ''
  const phone = smsPhone.value.trim()
  if (!/^1[3-9]\d{9}$/.test(phone)) {
    error.value = '请输入 11 位手机号'
    return
  }
  if (!/^\d{6}$/.test(smsCode.value.trim())) {
    error.value = '请输入 6 位数字验证码'
    return
  }
  loading.value = true
  try {
    const data = await userStore.smsLogin({ phone, code: smsCode.value.trim() })
    toast.success(data?.newUser ? '已为你创建账号并登录' : `欢迎回来，${userStore.displayName}`)
    afterLogin()
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}

async function submitEmail() {
  error.value = ''
  emailError.value = ''
  const target = emailValue.value.trim()
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(target)) {
    error.value = '请输入有效邮箱'
    return
  }
  if (!/^\d{6}$/.test(emailCode.value.trim())) {
    error.value = '请输入 6 位数字验证码'
    return
  }
  loading.value = true
  try {
    const data = await userStore.emailLogin({ email: target, code: emailCode.value.trim() })
    toast.success(data?.newUser ? '已为你创建账号并登录' : `欢迎回来，${userStore.displayName}`)
    afterLogin()
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}

function submitByMode() {
  if (loginMode.value === 'sms') return submitSms()
  if (loginMode.value === 'email') return submitEmail()
  return submit()
}

async function submitForgot() {
  error.value = ''
  forgotCodeError.value = ''
  if (!forgot.value.account.trim() || !forgotEmail.value.trim()) {
    error.value = '请填写账号和绑定邮箱'
    return
  }
  if (!/^\d{6}$/.test(forgotCode.value.trim())) {
    error.value = '请输入发送到绑定邮箱的 6 位验证码'
    return
  }
  if (!/^(?=.*[A-Za-z])(?=.*\d)[\S]{8,20}$/.test(forgot.value.newPassword)) {
    error.value = '新密码需为 8-20 位，且同时包含字母和数字'
    return
  }
  if (forgot.value.newPassword !== forgot.value.confirm) {
    error.value = '两次输入的新密码不一致'
    return
  }
  loading.value = true
  try {
    await authApi.forgotPassword({
      account: forgot.value.account.trim(),
      email: forgotEmail.value.trim(),
      code: forgotCode.value.trim(),
      newPassword: forgot.value.newPassword
    })
    toast.success('密码已重置，请使用新密码登录')
    form.value.account = forgot.value.account.trim()
    forgot.value.newPassword = ''
    forgot.value.confirm = ''
    forgotCode.value = ''
    mode.value = 'login'
  } catch (e) {
    error.value = e.message || '重置失败'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <AuthShell
    :title="mode === 'login' ? '欢迎回到幻乐' : '找回密码'"
    :subtitle="mode === 'login' ? '登录后即可收藏歌曲、创建歌单，开启你的星海之旅' : '向绑定邮箱发送验证码，验证通过后重置密码'"
    :badge="mode === 'login' ? 'SIGN IN' : 'RESET PASSWORD'"
  >
    <transition name="swap" mode="out-in">
      <form v-if="mode === 'login'" key="login" class="auth-form" @submit.prevent="submitByMode">
        <div class="auth-tabs">
          <button type="button" :class="{ active: loginMode === 'password' }" @click="switchLoginMode('password')">
            密码登录
          </button>
          <button type="button" :class="{ active: loginMode === 'sms' }" @click="switchLoginMode('sms')">
            短信验证码
          </button>
          <button type="button" :class="{ active: loginMode === 'email' }" @click="switchLoginMode('email')">
            邮箱验证码
          </button>
        </div>

        <template v-if="loginMode === 'password'">
          <div class="field">
            <label class="field-label">账号</label>
            <div class="input-wrap">
              <AppIcon name="user" :size="16" />
              <input v-model="form.account" class="input has-icon" placeholder="用户名 / 邮箱 / 手机号" autocomplete="username" />
            </div>
          </div>

          <div class="field">
            <label class="field-label">密码</label>
            <div class="input-wrap">
              <AppIcon name="disc" :size="16" />
              <input
                v-model="form.password"
                class="input has-icon"
                :type="showPassword ? 'text' : 'password'"
                placeholder="请输入密码"
                autocomplete="current-password"
              />
              <button type="button" class="input-suffix" @click="showPassword = !showPassword">
                {{ showPassword ? '隐藏' : '显示' }}
              </button>
            </div>
          </div>

          <label class="remember-row">
            <input v-model="rememberMe" type="checkbox" />
            <span>记住登录（30 天内免登录）</span>
          </label>
        </template>

        <template v-else-if="loginMode === 'sms'">
          <div class="field">
            <label class="field-label">手机号</label>
            <div class="input-wrap">
              <AppIcon name="phone" :size="16" />
              <input
                v-model="smsPhone"
                class="input has-icon"
                maxlength="11"
                inputmode="tel"
                placeholder="11 位手机号"
                autocomplete="tel"
              />
            </div>
          </div>

          <div class="field">
            <label class="field-label">验证码</label>
            <div class="code-row">
              <input
                v-model="smsCode"
                class="input"
                maxlength="6"
                inputmode="numeric"
                placeholder="6 位数字"
                autocomplete="one-time-code"
              />
              <button
                type="button"
                class="btn btn-ghost btn-sm code-btn"
                :disabled="smsSending || smsCountdown > 0"
                @click="sendSmsCode"
              >
                {{ smsCountdown > 0 ? `${smsCountdown}s 后重发` : smsSending ? '发送中…' : '发送验证码' }}
              </button>
            </div>
          </div>

          <p v-if="smsHint" class="sms-hint">
            <AppIcon name="send" :size="13" />
            {{ smsHint }}
          </p>
          <p v-if="smsError" class="auth-error">{{ smsError }}</p>
          <p class="sms-tip">未注册的手机号验证通过后将自动创建账号</p>
        </template>

        <template v-else>
          <div class="field">
            <label class="field-label">邮箱</label>
            <div class="input-wrap">
              <AppIcon name="mail" :size="16" />
              <input
                v-model="emailValue"
                class="input has-icon"
                type="email"
                maxlength="100"
                placeholder="you@example.com"
                autocomplete="email"
              />
            </div>
          </div>

          <div class="field">
            <label class="field-label">验证码</label>
            <div class="code-row">
              <input
                v-model="emailCode"
                class="input"
                maxlength="6"
                inputmode="numeric"
                placeholder="6 位数字"
                autocomplete="one-time-code"
              />
              <button
                type="button"
                class="btn btn-ghost btn-sm code-btn"
                :disabled="emailSending || emailCountdown > 0"
                @click="sendEmailCode"
              >
                {{ emailCountdown > 0 ? `${emailCountdown}s 后重发` : emailSending ? '发送中…' : '发送验证码' }}
              </button>
            </div>
          </div>

          <p v-if="emailHint" class="sms-hint">
            <AppIcon name="send" :size="13" />
            {{ emailHint }}
          </p>
          <p v-if="emailError" class="auth-error">{{ emailError }}</p>
          <p class="sms-tip">未注册的邮箱验证通过后将自动创建账号</p>
        </template>

        <p v-if="error" class="auth-error">{{ error }}</p>

        <button class="btn btn-primary auth-submit" type="submit" :disabled="loading">
          <template v-if="loading">登录中…</template>
          <template v-else>{{ loginMode === 'password' ? '登 录' : '登录 / 注册' }}</template>
        </button>

        <div class="auth-links" :class="{ center: loginMode !== 'password' }">
          <button v-if="loginMode === 'password'" type="button" class="link" @click="mode = 'forgot'; error = ''">
            忘记密码？
          </button>
          <span v-else class="link-placeholder" />
          <router-link class="link" :to="{ name: 'register', query: route.query }">没有账号？立即注册</router-link>
        </div>

        <div class="demo-hint">
          <AppIcon name="sparkles" :size="14" />
          <div class="hint-lines">
            <template v-if="loginMode === 'password'">
              <span>演示账号 <strong>fantasy</strong> / <strong>fantasy123</strong></span>
              <span>歌手账号 <strong>artist_demo</strong> / <strong>artist123456</strong></span>
              <span>管理员账号 <strong>admin</strong> / <strong>admin123456</strong></span>
            </template>
            <span v-else-if="loginMode === 'sms'">本地测试号码 <strong>13800000000</strong>（验证码自动回显，不发短信）</span>
            <span v-else>本地测试邮箱 <strong>test@fantasy.fm</strong>（验证码自动回显，不发邮件）</span>
          </div>
        </div>
      </form>

      <form v-else key="forgot" class="auth-form" @submit.prevent="submitForgot">
        <div class="field">
          <label class="field-label">账号</label>
          <input v-model="forgot.account" class="input" placeholder="用户名或注册邮箱" />
        </div>
        <div class="field">
          <label class="field-label">绑定邮箱</label>
          <div class="code-row">
            <input
              v-model="forgotEmail"
              class="input"
              type="email"
              placeholder="用于接收验证码的邮箱"
              autocomplete="email"
            />
            <button
              type="button"
              class="btn btn-ghost btn-sm code-btn"
              :disabled="forgotSending || forgotCountdown > 0"
              @click="sendForgotCode"
            >
              {{ forgotCountdown > 0 ? `${forgotCountdown}s 后重发` : forgotSending ? '发送中…' : '发送验证码' }}
            </button>
          </div>
        </div>
        <div class="field">
          <label class="field-label">邮箱验证码</label>
          <input
            v-model="forgotCode"
            class="input"
            maxlength="6"
            inputmode="numeric"
            placeholder="6 位数字"
            autocomplete="one-time-code"
          />
        </div>

        <p v-if="forgotHint" class="sms-hint">
          <AppIcon name="send" :size="13" />
          {{ forgotHint }}
        </p>
        <p v-if="forgotCodeError" class="auth-error">{{ forgotCodeError }}</p>
        <div class="field">
          <label class="field-label">新密码</label>
          <input v-model="forgot.newPassword" class="input" type="password" placeholder="8-20 位，含字母和数字" />
        </div>
        <div class="field">
          <label class="field-label">确认新密码</label>
          <input v-model="forgot.confirm" class="input" type="password" placeholder="再次输入新密码" />
        </div>

        <p v-if="error" class="auth-error">{{ error }}</p>

        <button class="btn btn-primary auth-submit" type="submit" :disabled="loading">
          {{ loading ? '提交中…' : '重置密码' }}
        </button>
        <div class="auth-links center">
          <button type="button" class="link" @click="mode = 'login'; error = ''">返回登录</button>
        </div>
      </form>
    </transition>
  </AuthShell>
</template>

<style scoped>
.auth-form {
  margin-top: 26px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.auth-tabs {
  display: flex;
  gap: 6px;
  padding: 4px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.035);
}

.auth-tabs button {
  flex: 1;
  height: 34px;
  border-radius: 9px;
  font-size: 13px;
  color: var(--text-faint);
  transition: all 0.22s var(--ease);
}

.auth-tabs button:hover {
  color: var(--text);
}

.auth-tabs button.active {
  color: #080a14;
  font-weight: 600;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
}

.input-wrap {
  position: relative;
  display: flex;
  align-items: center;
  color: var(--text-faint);
}

.input-wrap > :deep(svg) {
  position: absolute;
  left: 15px;
  pointer-events: none;
}

.input.has-icon {
  padding-left: 42px;
  padding-right: 64px;
}

.input-suffix {
  position: absolute;
  right: 14px;
  font-size: 11.5px;
  color: var(--text-faint);
}

.input-suffix:hover {
  color: var(--text);
}

.code-row {
  display: flex;
  gap: 10px;
}

.remember-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: -6px;
  font-size: 12.5px;
  color: var(--text-dim);
  cursor: pointer;
  user-select: none;
}

.remember-row input {
  width: 15px;
  height: 15px;
  accent-color: #a78bfa;
  flex-shrink: 0;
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

.sms-hint {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-top: -4px;
  padding: 9px 12px;
  border-radius: 10px;
  font-size: 12px;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.07);
  border: 1px dashed rgba(125, 211, 252, 0.28);
}

.sms-tip {
  margin-top: -6px;
  font-size: 11.5px;
  color: var(--text-faint);
}

.auth-error {
  font-size: 12.5px;
  color: #fca5a5;
  padding: 10px 14px;
  border-radius: 10px;
  background: rgba(248, 113, 113, 0.08);
  border: 1px solid rgba(248, 113, 113, 0.2);
}

.auth-submit {
  height: 48px;
  margin-top: 4px;
  font-size: 15px;
  letter-spacing: 0.16em;
}

.auth-links {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12.5px;
}

.auth-links.center {
  justify-content: center;
}

.link {
  color: var(--text-dim);
  transition: color 0.2s;
  font-size: 12.5px;
  padding: 0;
}

.link:hover {
  color: var(--cyan);
}

.link-placeholder {
  width: 1px;
}

.demo-hint {
  margin-top: 6px;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 11px 14px;
  border-radius: 10px;
  border: 1px dashed rgba(125, 211, 252, 0.25);
  background: rgba(125, 211, 252, 0.05);
  font-size: 12px;
  color: var(--text-faint);
}

.demo-hint strong {
  color: var(--cyan);
  font-weight: 600;
}

.hint-lines {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.swap-enter-active,
.swap-leave-active {
  transition: opacity 0.2s, transform 0.2s;
}

.swap-enter-from,
.swap-leave-to {
  opacity: 0;
  transform: translateX(8px);
}

@media (max-width: 640px) {
  .auth-form {
    margin-top: 20px;
    gap: 14px;
  }

  .auth-tabs button {
    height: 38px;
    font-size: 12.5px;
  }

  .code-btn {
    height: 46px;
    min-width: 88px;
    padding: 0 10px;
    font-size: 12px;
    white-space: nowrap;
  }

  .sms-hint {
    font-size: 11.5px;
    line-height: 1.55;
  }

  .sms-tip {
    font-size: 11px;
  }

  .auth-submit {
    height: 46px;
    font-size: 14px;
    letter-spacing: 0.1em;
  }

  .demo-hint {
    padding: 10px 12px;
    font-size: 11.5px;
  }
}
</style>
