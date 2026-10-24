<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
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

const registerMode = ref('account')
const loading = ref(false)
const error = ref('')
const showPassword = ref(false)

const form = ref({
  username: '',
  nickname: '',
  email: '',
  password: '',
  confirm: ''
})

const smsNickname = ref('')
const emailNickname = ref('')
const {
  phone: smsPhone,
  code: smsCode,
  sending: smsSending,
  countdown: smsCountdown,
  hint: smsHint,
  error: smsError,
  send: sendSmsCode
} = useSmsCode('REGISTER')

const {
  email: emailValue,
  code: emailCode,
  sending: emailSending,
  countdown: emailCountdown,
  hint: emailHint,
  error: emailError,
  send: sendEmailCode
} = useEmailCode('REGISTER')

function validate() {
  if (!/^[a-zA-Z0-9_]{3,20}$/.test(form.value.username)) {
    return '用户名为 3-20 位字母、数字或下划线'
  }
  if (form.value.nickname.length > 20) return '昵称最多 20 个字符'
  if (form.value.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.value.email)) {
    return '邮箱格式不正确'
  }
  if (form.value.password.length < 6) return '密码至少 6 位'
  if (form.value.password !== form.value.confirm) return '两次输入的密码不一致'
  return ''
}

function switchMode(value) {
  registerMode.value = value
  error.value = ''
  smsError.value = ''
  emailError.value = ''
}

async function submit() {
  error.value = validate()
  if (error.value) return
  loading.value = true
  try {
    await userStore.register({
      username: form.value.username.trim(),
      password: form.value.password,
      nickname: form.value.nickname.trim() || form.value.username.trim(),
      email: form.value.email.trim() || undefined
    })
    toast.success('注册成功，欢迎来到幻乐')
    library.loadAll(true)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    router.replace(redirect)
  } catch (e) {
    error.value = e.message || '注册失败'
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
    await userStore.smsRegister({
      phone,
      code: smsCode.value.trim(),
      nickname: smsNickname.value.trim() || undefined
    })
    toast.success('注册成功，欢迎来到幻乐')
    library.loadAll(true)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    router.replace(redirect)
  } catch (e) {
    error.value = e.message || '注册失败'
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
    await userStore.emailRegister({
      email: target,
      code: emailCode.value.trim(),
      nickname: emailNickname.value.trim() || undefined
    })
    toast.success('注册成功，欢迎来到幻乐')
    library.loadAll(true)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    router.replace(redirect)
  } catch (e) {
    error.value = e.message || '注册失败'
  } finally {
    loading.value = false
  }
}

function submitByMode() {
  if (registerMode.value === 'sms') return submitSms()
  if (registerMode.value === 'email') return submitEmail()
  return submit()
}
</script>

<template>
  <AuthShell title="创建你的幻乐账号" subtitle="只需一分钟，即可拥有属于自己的星海与歌单" badge="JOIN FANTASY">
    <form class="auth-form" @submit.prevent="submitByMode">
      <div class="auth-tabs">
        <button type="button" :class="{ active: registerMode === 'account' }" @click="switchMode('account')">
          账号注册
        </button>
        <button type="button" :class="{ active: registerMode === 'sms' }" @click="switchMode('sms')">
          手机号快捷注册
        </button>
        <button type="button" :class="{ active: registerMode === 'email' }" @click="switchMode('email')">
          邮箱快捷注册
        </button>
      </div>

      <template v-if="registerMode === 'account'">
        <div class="field">
          <label class="field-label">用户名</label>
          <input v-model="form.username" class="input" placeholder="3-20 位字母、数字或下划线" autocomplete="username" />
        </div>

        <div class="field">
          <label class="field-label">昵称（可选）</label>
          <input v-model="form.nickname" class="input" maxlength="20" placeholder="展示在个人主页的名字" />
        </div>

        <div class="field">
          <label class="field-label">邮箱（可选）</label>
          <input v-model="form.email" class="input" placeholder="用于找回密码，例如 you@example.com" autocomplete="email" />
        </div>

        <div class="field">
          <label class="field-label">密码</label>
          <div class="input-wrap">
            <input
              v-model="form.password"
              class="input has-icon"
              :type="showPassword ? 'text' : 'password'"
              placeholder="至少 6 位，建议字母 + 数字"
              autocomplete="new-password"
            />
            <button type="button" class="input-suffix" @click="showPassword = !showPassword">
              {{ showPassword ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>

        <div class="field">
          <label class="field-label">确认密码</label>
          <input v-model="form.confirm" class="input" type="password" placeholder="再次输入密码" autocomplete="new-password" />
        </div>
      </template>

      <template v-else-if="registerMode === 'sms'">
        <div class="field">
          <label class="field-label">手机号</label>
          <div class="input-wrap with-icon">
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

        <div class="field">
          <label class="field-label">昵称（可选）</label>
          <input v-model="smsNickname" class="input" maxlength="20" placeholder="默认是「星友 + 手机尾号」" />
        </div>

        <p v-if="smsHint" class="sms-hint">
          <AppIcon name="send" :size="13" />
          {{ smsHint }}
        </p>
        <p v-if="smsError" class="auth-error">{{ smsError }}</p>
      </template>

      <template v-else>
        <div class="field">
          <label class="field-label">邮箱</label>
          <div class="input-wrap with-icon">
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

        <div class="field">
          <label class="field-label">昵称（可选）</label>
          <input v-model="emailNickname" class="input" maxlength="20" placeholder="默认是邮箱前缀" />
        </div>

        <p v-if="emailHint" class="sms-hint">
          <AppIcon name="send" :size="13" />
          {{ emailHint }}
        </p>
        <p v-if="emailError" class="auth-error">{{ emailError }}</p>
        <p class="sms-tip">测试邮箱 test@fantasy.fm：验证码自动回显，不真正发邮件</p>
      </template>

      <p v-if="error" class="auth-error">{{ error }}</p>

      <button class="btn btn-primary auth-submit" type="submit" :disabled="loading">
        <template v-if="loading">注册中…</template>
        <template v-else>{{ registerMode !== 'account' ? '验证并创建账号' : '创建账号' }}</template>
      </button>

      <div class="auth-links center">
        <span class="muted">已有账号？</span>
        <router-link class="link" :to="{ name: 'login', query: route.query }">去登录</router-link>
      </div>
    </form>
  </AuthShell>
</template>

<style scoped>
.auth-form {
  margin-top: 26px;
  display: flex;
  flex-direction: column;
  gap: 15px;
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
  font-size: 12.5px;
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
}

.input-wrap.with-icon > :deep(svg) {
  position: absolute;
  left: 15px;
  pointer-events: none;
  color: var(--text-faint);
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
  padding: 9px 12px;
  border-radius: 10px;
  font-size: 12px;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.07);
  border: 1px dashed rgba(125, 211, 252, 0.28);
}

.sms-tip {
  margin-top: -4px;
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
  margin-top: 6px;
  font-size: 15px;
  letter-spacing: 0.16em;
}

.auth-links {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 12.5px;
  margin-top: 4px;
}

.link {
  color: var(--cyan);
  font-size: 12.5px;
}

.link:hover {
  text-decoration: underline;
}

@media (max-width: 640px) {
  .auth-form {
    margin-top: 20px;
    gap: 13px;
  }

  .auth-tabs button {
    height: 38px;
    font-size: 12px;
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
    letter-spacing: 0.08em;
  }
}
</style>
