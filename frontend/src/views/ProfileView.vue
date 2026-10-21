<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { userApi } from '@/api/user'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { useToastStore } from '@/stores/toast'
import { formatDate } from '@/utils/format'
import { getApiBase, isNative } from '@/utils/platform'
import AppIcon from '@/components/AppIcon.vue'
import UserAvatar from '@/components/UserAvatar.vue'

const router = useRouter()
const userStore = useUserStore()
const library = useLibraryStore()
const toast = useToastStore()

const savingProfile = ref(false)
const savingPassword = ref(false)
const uploading = ref(false)
const fileInput = ref(null)
const error = ref('')

const form = ref({
  nickname: '',
  signature: '',
  gender: 'UNKNOWN',
  birthday: '',
  email: '',
  phone: ''
})

const passwordForm = ref({ oldPassword: '', newPassword: '', confirm: '' })

const stats = computed(() => library.stats)
const joinedAt = computed(() => formatDate(userStore.user?.createTime))
const isNativeApp = isNative()
const apiBase = getApiBase()

function changeServer() {
  userStore.clear()
  library.reset()
  router.push('/setup')
}

function fillForm(user) {
  if (!user) return
  form.value = {
    nickname: user.nickname || '',
    signature: user.signature || '',
    gender: user.gender || 'UNKNOWN',
    birthday: user.birthday || '',
    email: user.email || '',
    phone: user.phone || ''
  }
}

async function saveProfile() {
  error.value = ''
  if (!form.value.nickname.trim()) {
    error.value = '昵称不能为空'
    return
  }
  if (form.value.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.value.email)) {
    error.value = '邮箱格式不正确'
    return
  }
  if (form.value.phone && !/^1[3-9]\d{9}$/.test(form.value.phone)) {
    error.value = '手机号格式不正确'
    return
  }
  savingProfile.value = true
  try {
    await userStore.updateProfile({
      nickname: form.value.nickname.trim(),
      signature: form.value.signature.trim(),
      gender: form.value.gender,
      birthday: form.value.birthday || null,
      email: form.value.email.trim(),
      phone: form.value.phone.trim()
    })
    toast.success('个人资料已更新')
  } catch (e) {
    error.value = e.message || '保存失败'
  } finally {
    savingProfile.value = false
  }
}

async function savePassword() {
  error.value = ''
  if (!passwordForm.value.oldPassword) {
    error.value = '请输入原密码'
    return
  }
  if (passwordForm.value.newPassword.length < 6) {
    error.value = '新密码至少 6 位'
    return
  }
  if (passwordForm.value.newPassword !== passwordForm.value.confirm) {
    error.value = '两次输入的新密码不一致'
    return
  }
  savingPassword.value = true
  try {
    await userApi.changePassword({
      oldPassword: passwordForm.value.oldPassword,
      newPassword: passwordForm.value.newPassword
    })
    passwordForm.value = { oldPassword: '', newPassword: '', confirm: '' }
    toast.success('密码修改成功，请牢记新密码')
  } catch (e) {
    error.value = e.message || '修改失败'
  } finally {
    savingPassword.value = false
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
  toast.success('已退出登录')
  router.push('/')
}

onMounted(async () => {
  const user = await userStore.fetchMe()
  fillForm(user || userStore.user)
  library.loadStats()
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
          <div class="avatar-wrap" @click="pickAvatar">
            <UserAvatar :src="userStore.avatar" :name="userStore.displayName" :size="112" ring />
            <span class="avatar-mask">
              <AppIcon name="camera" :size="20" />
              <em>{{ uploading ? '上传中…' : '更换头像' }}</em>
            </span>
            <input ref="fileInput" type="file" accept="image/jpeg,image/png,image/webp,image/gif" hidden @change="onFileChange" />
          </div>

          <h2 class="card-name">{{ userStore.displayName }}</h2>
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
          </div>

          <div class="card-meta">
            <div><span>用户名</span><strong>{{ userStore.user?.username }}</strong></div>
            <div><span>角色</span><strong>{{ userStore.user?.role === 'ADMIN' ? '管理员' : '普通用户' }}</strong></div>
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
          <section class="form-card glass">
            <header class="form-head">
              <div>
                <h3>基础资料</h3>
                <p>修改昵称、签名与联系方式，让主页更像你</p>
              </div>
              <AppIcon name="edit" :size="18" class="form-icon" />
            </header>

            <div class="form-grid">
              <div class="field">
                <label class="field-label">昵称</label>
                <input v-model="form.nickname" class="input" maxlength="20" placeholder="展示在主页的名字" />
              </div>
              <div class="field">
                <label class="field-label">性别</label>
                <select v-model="form.gender" class="input">
                  <option value="UNKNOWN">保密</option>
                  <option value="MALE">男</option>
                  <option value="FEMALE">女</option>
                </select>
              </div>
              <div class="field full">
                <label class="field-label">个性签名</label>
                <textarea v-model="form.signature" class="input" rows="2" maxlength="200" placeholder="一句话介绍自己" />
              </div>
              <div class="field">
                <label class="field-label">生日</label>
                <input v-model="form.birthday" class="input" type="date" />
              </div>
              <div class="field">
                <label class="field-label">邮箱</label>
                <input v-model="form.email" class="input" placeholder="you@example.com" />
              </div>
              <div class="field">
                <label class="field-label">手机号</label>
                <input v-model="form.phone" class="input" maxlength="11" placeholder="11 位手机号" />
              </div>
            </div>

            <p v-if="error" class="form-error">{{ error }}</p>

            <div class="form-actions">
              <button class="btn btn-primary btn-sm" :disabled="savingProfile" @click="saveProfile">
                {{ savingProfile ? '保存中…' : '保存修改' }}
              </button>
            </div>
          </section>

          <section class="form-card glass">
            <header class="form-head">
              <div>
                <h3>隐私与安全</h3>
                <p>定期更换密码，保护你的听歌足迹</p>
              </div>
              <AppIcon name="clock" :size="18" class="form-icon" />
            </header>

            <div class="form-grid">
              <div class="field">
                <label class="field-label">原密码</label>
                <input v-model="passwordForm.oldPassword" class="input" type="password" autocomplete="current-password" />
              </div>
              <div class="field">
                <label class="field-label">新密码</label>
                <input v-model="passwordForm.newPassword" class="input" type="password" autocomplete="new-password" />
              </div>
              <div class="field">
                <label class="field-label">确认新密码</label>
                <input v-model="passwordForm.confirm" class="input" type="password" autocomplete="new-password" />
              </div>
            </div>

            <div class="form-actions">
              <button class="btn btn-ghost btn-sm" :disabled="savingPassword" @click="savePassword">
                {{ savingPassword ? '提交中…' : '修改密码' }}
              </button>
            </div>
          </section>

          <section v-if="isNativeApp" class="form-card glass">
            <header class="form-head">
              <div>
                <h3>移动端设置</h3>
                <p>App 通过局域网访问电脑上的幻乐服务</p>
              </div>
              <AppIcon name="disc" :size="18" class="form-icon" />
            </header>
            <div class="server-row">
              <div class="server-info">
                <span class="faint">当前服务器</span>
                <strong>{{ apiBase || '未配置' }}</strong>
              </div>
              <button class="btn btn-ghost btn-sm" @click="changeServer">修改服务器地址</button>
            </div>
            <p class="server-hint">修改服务器后需要重新登录（登录状态与服务器绑定）。</p>
          </section>
        </div>
      </div>
    </div>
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
  overflow: hidden;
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
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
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
  font-size: 18px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}

.card-stats em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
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
</style>
