<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { appealApi } from '@/api/appeal'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'

const router = useRouter()
const userStore = useUserStore()
const toast = useToastStore()

const loading = ref(true)
const submitting = ref(false)
const banInfo = ref(null)
const myAppeals = ref([])

const form = reactive({ reason: '', evidenceUrls: [] })
const uploading = ref(false)
const fileInput = ref(null)

const isBanned = computed(() => {
  const s = banInfo.value?.status
  return s === 'BANNED' || s === 'PERMANENT_BANNED'
})

const permanent = computed(() => banInfo.value?.status === 'PERMANENT_BANNED' || banInfo.value?.days === 0)

function statusText(s) {
  return { PENDING: '审核中', APPROVED: '已通过', REJECTED: '已驳回' }[s] || s
}

async function loadAll() {
  loading.value = true
  try {
    const [info, list] = await Promise.all([
      appealApi.banInfo().catch(() => null),
      appealApi.mine().catch(() => [])
    ])
    banInfo.value = info
    myAppeals.value = list || []
  } finally {
    loading.value = false
  }
}

function triggerUpload() {
  if (form.evidenceUrls.length >= 3) {
    toast.error('凭证图片最多上传 3 张')
    return
  }
  fileInput.value?.click()
}

async function onFileChange(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  if (file.size > 5 * 1024 * 1024) {
    toast.error('图片大小不能超过 5MB')
    return
  }
  uploading.value = true
  try {
    const data = await appealApi.uploadEvidence(file)
    form.evidenceUrls.push(data.url)
    toast.success('凭证已上传')
  } catch (err) {
    toast.error(err?.message || '上传失败')
  } finally {
    uploading.value = false
  }
}

function removeEvidence(idx) {
  form.evidenceUrls.splice(idx, 1)
}

async function submit() {
  const reason = form.reason.trim()
  if (reason.length < 10 || reason.length > 500) {
    toast.error('申诉理由需在 10-500 字之间')
    return
  }
  submitting.value = true
  try {
    await appealApi.submit({ reason, evidenceUrls: form.evidenceUrls })
    toast.success('申诉已提交，请等待审核')
    form.reason = ''
    form.evidenceUrls = []
    await loadAll()
  } catch (err) {
    toast.error(err?.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

function backHome() {
  router.push('/')
}

onMounted(loadAll)
</script>

<template>
  <div class="page appeal-page">
    <div class="container">
      <header class="page-head">
        <h1 class="title">账号申诉</h1>
        <p class="subtitle">账号被封禁？在这里提交申诉，管理员将尽快审核</p>
      </header>

      <template v-if="loading">
        <div class="skeleton card-skel" />
      </template>
      <template v-else>
        <!-- 封禁信息卡 -->
        <section class="ban-card glass" :class="{ banned: isBanned }">
          <div class="ban-head">
            <span class="ban-icon">
              <AppIcon name="shield" :size="24" />
            </span>
            <div>
              <p class="ban-title">
                {{ isBanned ? (permanent ? '账号已被永久封禁' : '账号已被封禁') : '账号状态正常' }}
              </p>
              <p v-if="isBanned" class="ban-desc">
                <template v-if="permanent">如认为判定有误，可提交申诉由管理员复核</template>
                <template v-else>
                  封禁将于 {{ banInfo.banEndTime }} 解除，或提交申诉申请提前解封
                </template>
              </p>
              <p v-else class="ban-desc">当前无需申诉</p>
            </div>
          </div>
          <dl v-if="isBanned" class="ban-meta">
            <div v-if="banInfo.banReason">
              <dt>封禁原因</dt>
              <dd>{{ banInfo.banReason }}</dd>
            </div>
            <div v-if="!permanent && banInfo.banEndTime">
              <dt>解封时间</dt>
              <dd>{{ banInfo.banEndTime }}</dd>
            </div>
          </dl>
        </section>

        <!-- 提交申诉表单 -->
        <section v-if="isBanned" class="form-card glass">
          <h2 class="card-title">提交申诉</h2>
          <label class="field-label">
            申诉理由 <span class="count-hint">（{{ form.reason.length }}/500，至少 10 字）</span>
          </label>
          <textarea
            v-model="form.reason"
            class="input reason-input"
            maxlength="500"
            rows="5"
            placeholder="请详细说明情况，以便管理员核实…"
          />

          <label class="field-label">凭证图片 <span class="count-hint">（最多 3 张）</span></label>
          <div class="evidence-area">
            <div v-for="(url, idx) in form.evidenceUrls" :key="url" class="evidence-thumb">
              <img :src="url" alt="凭证" />
              <button class="evidence-remove" @click="removeEvidence(idx)">
                <AppIcon name="close" :size="12" />
              </button>
            </div>
            <button v-if="form.evidenceUrls.length < 3" class="evidence-add" :disabled="uploading" @click="triggerUpload">
              <AppIcon name="plus" :size="20" />
              <span>{{ uploading ? '上传中…' : '添加图片' }}</span>
            </button>
            <input ref="fileInput" type="file" accept="image/jpeg,image/png,image/webp,image/gif" hidden @change="onFileChange" />
          </div>

          <div class="form-actions">
            <button class="btn btn-primary" :disabled="submitting" @click="submit">
              {{ submitting ? '提交中…' : '提交申诉' }}
            </button>
            <button class="btn btn-ghost" @click="backHome">返回首页</button>
          </div>
        </section>

        <!-- 我的申诉记录 -->
        <section v-if="myAppeals.length" class="list-card glass">
          <h2 class="card-title">我的申诉记录</h2>
          <article v-for="item in myAppeals" :key="item.id" class="appeal-item">
            <div class="appeal-head">
              <span class="appeal-status" :class="item.status.toLowerCase()">{{ statusText(item.status) }}</span>
              <span class="appeal-time">{{ item.createTime }}</span>
            </div>
            <p class="appeal-reason">{{ item.reason }}</p>
            <div v-if="item.evidenceUrls?.length" class="appeal-evidence">
              <img v-for="(url, idx) in item.evidenceUrls" :key="idx" :src="url" alt="凭证" />
            </div>
            <p v-if="item.status === 'REJECTED' && item.rejectReason" class="appeal-reject">
              <AppIcon name="info" :size="13" /> 驳回理由：{{ item.rejectReason }}
            </p>
          </article>
        </section>
      </template>
    </div>
  </div>
</template>

<style scoped>
.appeal-page {
  padding-top: calc(var(--header-height) + 28px);
  padding-bottom: calc(var(--player-height) + 40px);
}

.page-head {
  margin-bottom: 18px;
}

.title {
  margin: 0;
  font-size: 26px;
  font-weight: 800;
}

.subtitle {
  margin: 6px 0 0;
  color: var(--text-faint);
  font-size: 13px;
}

.card-skel {
  height: 140px;
  border-radius: var(--radius);
}

.ban-card {
  padding: 22px 24px;
  border-radius: var(--radius);
  margin-bottom: 18px;
  border: 1px solid var(--line);
}

.ban-card.banned {
  border-color: rgba(239, 68, 68, 0.35);
  background: linear-gradient(135deg, rgba(239, 68, 68, 0.08), rgba(255, 255, 255, 0.02));
}

.ban-head {
  display: flex;
  gap: 14px;
  align-items: flex-start;
}

.ban-icon {
  flex-shrink: 0;
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fca5a5;
  background: rgba(239, 68, 68, 0.12);
  border: 1px solid rgba(239, 68, 68, 0.28);
}

.ban-title {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
}

.ban-desc {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--text-dim);
}

.ban-meta {
  display: flex;
  gap: 28px;
  flex-wrap: wrap;
  margin: 16px 0 0;
  padding-top: 16px;
  border-top: 1px solid var(--line);
}

.ban-meta dt {
  font-size: 11px;
  letter-spacing: 0.1em;
  color: var(--text-faint);
  text-transform: uppercase;
  margin-bottom: 4px;
}

.ban-meta dd {
  margin: 0;
  font-size: 14px;
  color: var(--text);
}

.form-card,
.list-card {
  padding: 22px 24px;
  border-radius: var(--radius);
  margin-bottom: 18px;
}

.card-title {
  margin: 0 0 16px;
  font-size: 16px;
  font-weight: 700;
}

.field-label {
  display: block;
  font-size: 13px;
  color: var(--text-dim);
  margin-bottom: 8px;
}

.count-hint {
  color: var(--text-faint);
  font-size: 12px;
}

.reason-input {
  resize: vertical;
  min-height: 120px;
  font-family: inherit;
  margin-bottom: 18px;
}

.evidence-area {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 18px;
}

.evidence-thumb {
  position: relative;
  width: 96px;
  height: 96px;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid var(--line);
}

.evidence-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.evidence-remove {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 20px;
  height: 20px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.65);
  color: #fff;
}

.evidence-add {
  width: 96px;
  height: 96px;
  border-radius: 12px;
  border: 1px dashed var(--line);
  background: rgba(255, 255, 255, 0.03);
  color: var(--text-faint);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: 12px;
  transition: border-color 0.2s, color 0.2s;
}

.evidence-add:hover:not(:disabled) {
  border-color: rgba(125, 211, 252, 0.5);
  color: var(--cyan);
}

.form-actions {
  display: flex;
  gap: 10px;
}

.appeal-item {
  padding: 16px 0;
  border-bottom: 1px solid rgba(255, 255, 255, 0.055);
}

.appeal-item:last-child {
  border-bottom: none;
}

.appeal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.appeal-status {
  padding: 2px 10px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 700;
}

.appeal-status.pending {
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.12);
  border: 1px solid rgba(125, 211, 252, 0.3);
}

.appeal-status.approved {
  color: #86efac;
  background: rgba(34, 197, 94, 0.12);
  border: 1px solid rgba(34, 197, 94, 0.3);
}

.appeal-status.rejected {
  color: #fca5a5;
  background: rgba(239, 68, 68, 0.12);
  border: 1px solid rgba(239, 68, 68, 0.3);
}

.appeal-time {
  font-size: 12px;
  color: var(--text-faint);
}

.appeal-reason {
  margin: 0;
  font-size: 13px;
  color: var(--text-dim);
  line-height: 1.6;
}

.appeal-evidence {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.appeal-evidence img {
  width: 64px;
  height: 64px;
  border-radius: 8px;
  object-fit: cover;
  border: 1px solid var(--line);
}

.appeal-reject {
  margin: 10px 0 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #fca5a5;
  background: rgba(239, 68, 68, 0.08);
  border: 1px solid rgba(239, 68, 68, 0.22);
  border-radius: 8px;
  padding: 4px 10px;
}

@media (max-width: 760px) {
  .ban-card,
  .form-card,
  .list-card {
    padding: 18px 16px;
  }

  .ban-meta {
    gap: 18px;
  }
}
</style>
