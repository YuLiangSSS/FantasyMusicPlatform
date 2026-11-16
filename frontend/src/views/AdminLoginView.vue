<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { authApi } from '@/api/user'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'

const router = useRouter()
const userStore = useUserStore()
const toast = useToastStore()

const form = ref({ account: '', password: '' })
const showPassword = ref(false)
const loading = ref(false)
const error = ref('')

async function submit() {
  error.value = ''
  if (!form.value.account.trim()) {
    error.value = '请输入管理员账号'
    return
  }
  if (!form.value.password) {
    error.value = '请输入密码'
    return
  }
  loading.value = true
  try {
    const data = await authApi.adminLogin({
      account: form.value.account.trim(),
      password: form.value.password
    })
    userStore.setSession(data)
    toast.success(`欢迎回来，${userStore.displayName}`)
    router.replace('/admin/dashboard')
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="admin-login">
    <div class="admin-card glass">
      <div class="admin-brand">
        <span class="brand-mark"><i /></span>
        <div class="brand-text">
          <h1>幻乐 · 运营后台</h1>
          <p>FANTASY MUSIC CONSOLE</p>
        </div>
      </div>

      <p class="admin-sub">仅限平台管理员登录，所有操作将记录审计日志。</p>

      <form class="admin-form" @submit.prevent="submit">
        <div class="field">
          <label class="field-label">管理员账号</label>
          <div class="input-wrap">
            <AppIcon name="user" :size="16" />
            <input
              v-model="form.account"
              class="input has-icon"
              placeholder="请输入管理员账号"
              autocomplete="username"
            />
          </div>
        </div>

        <div class="field">
          <label class="field-label">密码</label>
          <div class="input-wrap">
            <AppIcon name="lock" :size="16" />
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

        <p v-if="error" class="admin-error">{{ error }}</p>

        <button class="btn btn-primary admin-submit" type="submit" :disabled="loading">
          {{ loading ? '登录中…' : '登 录 后 台' }}
        </button>
      </form>

      <p class="admin-foot">
        <AppIcon name="shield" :size="13" />
        非管理员账号无法登录此入口
      </p>
    </div>
  </div>
</template>

<style scoped>
.admin-login {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 20px;
  background:
    radial-gradient(900px 700px at 15% 10%, rgba(37, 74, 140, 0.5), transparent 60%),
    radial-gradient(700px 600px at 90% 90%, rgba(94, 45, 120, 0.45), transparent 60%),
    #06080f;
}

.admin-card {
  width: 100%;
  max-width: 400px;
  padding: 38px 34px 30px;
  border-radius: 20px;
}

.admin-brand {
  display: flex;
  align-items: center;
  gap: 14px;
}

.brand-mark {
  position: relative;
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  border-radius: 50%;
  background: radial-gradient(circle at 30% 25%, rgba(125, 211, 252, 0.95), rgba(167, 139, 250, 0.6) 55%, rgba(5, 6, 13, 0.95));
  box-shadow: 0 0 22px rgba(125, 211, 252, 0.4);
}

.brand-mark i {
  position: absolute;
  inset: 42%;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 10px #fff;
}

.brand-text h1 {
  font-size: 20px;
  font-weight: 800;
  letter-spacing: -0.01em;
}

.brand-text p {
  margin-top: 3px;
  font-size: 9px;
  letter-spacing: 0.28em;
  color: var(--text-faint);
}

.admin-sub {
  margin-top: 20px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--text-faint);
}

.admin-form {
  margin-top: 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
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

.admin-error {
  font-size: 12.5px;
  color: #fca5a5;
  padding: 10px 14px;
  border-radius: 10px;
  background: rgba(248, 113, 113, 0.08);
  border: 1px solid rgba(248, 113, 113, 0.2);
}

.admin-submit {
  height: 48px;
  margin-top: 4px;
  font-size: 15px;
  letter-spacing: 0.14em;
}

.admin-foot {
  margin-top: 20px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  font-size: 11.5px;
  color: var(--text-faint);
}

@media (max-width: 640px) {
  .admin-login {
    padding: 24px 16px calc(24px + env(safe-area-inset-bottom));
  }

  .admin-card {
    padding: 30px 22px 24px;
  }

  .admin-card :deep(.input) {
    font-size: 16px;
  }
}
</style>
