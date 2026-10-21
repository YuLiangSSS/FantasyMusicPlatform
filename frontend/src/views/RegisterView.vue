<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { useToastStore } from '@/stores/toast'
import AuthShell from '@/components/AuthShell.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const library = useLibraryStore()
const toast = useToastStore()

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
</script>

<template>
  <AuthShell title="创建你的幻乐账号" subtitle="只需一分钟，即可拥有属于自己的星海与歌单" badge="JOIN FANTASY">
    <form class="auth-form" @submit.prevent="submit">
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

      <p v-if="error" class="auth-error">{{ error }}</p>

      <button class="btn btn-primary auth-submit" type="submit" :disabled="loading">
        {{ loading ? '注册中…' : '创建账号' }}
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
  margin-top: 30px;
  display: flex;
  flex-direction: column;
  gap: 15px;
}

.input-wrap {
  position: relative;
  display: flex;
  align-items: center;
}

.input.has-icon {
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
</style>
