<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { authApi } from '@/api/user'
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
const loading = ref(false)
const error = ref('')
const showPassword = ref(false)

const form = ref({ account: '', password: '' })
const forgot = ref({ account: '', email: '', newPassword: '', confirm: '' })

function afterLogin() {
  library.loadAll(true)
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  router.replace(redirect)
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
      password: form.value.password
    })
    toast.success(`欢迎回来，${userStore.displayName}`)
    afterLogin()
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}

async function submitForgot() {
  error.value = ''
  if (!forgot.value.account.trim() || !forgot.value.email.trim()) {
    error.value = '请填写账号和绑定邮箱'
    return
  }
  if (forgot.value.newPassword.length < 6) {
    error.value = '新密码至少 6 位'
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
      email: forgot.value.email.trim(),
      newPassword: forgot.value.newPassword
    })
    toast.success('密码已重置，请使用新密码登录')
    form.value.account = forgot.value.account.trim()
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
    :subtitle="mode === 'login' ? '登录后即可收藏歌曲、创建歌单，开启你的星海之旅' : '通过账号与绑定邮箱校验身份后重置密码'"
    :badge="mode === 'login' ? 'SIGN IN' : 'RESET PASSWORD'"
  >
    <transition name="swap" mode="out-in">
      <form v-if="mode === 'login'" key="login" class="auth-form" @submit.prevent="submit">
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

        <p v-if="error" class="auth-error">{{ error }}</p>

        <button class="btn btn-primary auth-submit" type="submit" :disabled="loading">
          {{ loading ? '登录中…' : '登 录' }}
        </button>

        <div class="auth-links">
          <button type="button" class="link" @click="mode = 'forgot'; error = ''">忘记密码？</button>
          <router-link class="link" :to="{ name: 'register', query: route.query }">没有账号？立即注册</router-link>
        </div>

        <div class="demo-hint">
          <AppIcon name="sparkles" :size="14" />
          <span>演示账号 <strong>fantasy</strong> / <strong>fantasy123</strong></span>
        </div>
      </form>

      <form v-else key="forgot" class="auth-form" @submit.prevent="submitForgot">
        <div class="field">
          <label class="field-label">账号</label>
          <input v-model="forgot.account" class="input" placeholder="用户名或注册邮箱" />
        </div>
        <div class="field">
          <label class="field-label">绑定邮箱</label>
          <input v-model="forgot.email" class="input" placeholder="用于校验身份的邮箱" />
        </div>
        <div class="field">
          <label class="field-label">新密码</label>
          <input v-model="forgot.newPassword" class="input" type="password" placeholder="至少 6 位" />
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
  margin-top: 34px;
  display: flex;
  flex-direction: column;
  gap: 18px;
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

.swap-enter-active,
.swap-leave-active {
  transition: opacity 0.2s, transform 0.2s;
}

.swap-enter-from,
.swap-leave-to {
  opacity: 0;
  transform: translateX(8px);
}
</style>
