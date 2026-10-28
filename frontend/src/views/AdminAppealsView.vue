<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { appealApi } from '@/api/appeal'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import AdminNav from '@/components/AdminNav.vue'

const toast = useToastStore()

const tabs = [
  { key: 'PENDING', label: '待处理' },
  { key: 'APPROVED', label: '已通过' },
  { key: 'REJECTED', label: '已驳回' },
  { key: '', label: '全部' }
]

const activeTab = ref('PENDING')
const loading = ref(false)
const list = ref([])
const pager = reactive({ page: 1, size: 10, total: 0, pages: 0 })
const pendingCount = ref(0)

const handlingId = ref(null)
const rejectModal = reactive({ open: false, appealId: null, reason: '' })

const showBanPanel = ref(false)
const banForm = reactive({ userId: null, days: 7, reason: '' })
const banning = ref(false)

const hasMore = computed(() => pager.page < pager.pages)

function statusText(s) {
  return { PENDING: '待处理', APPROVED: '已通过', REJECTED: '已驳回' }[s] || s
}

async function loadPage(page = 1) {
  loading.value = true
  try {
    const data = await appealApi.adminPage({
      status: activeTab.value || undefined,
      page,
      size: pager.size
    })
    list.value = data?.records || []
    pager.page = Number(data?.page) || page
    pager.total = Number(data?.total) || 0
    pager.pages = Number(data?.pages) || 0
  } catch (e) {
    toast.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

function switchTab(key) {
  if (activeTab.value === key) return
  activeTab.value = key
  loadPage(1)
}

async function loadMore() {
  await loadPage(pager.page + 1)
}

async function refreshCount() {
  try {
    const data = await appealApi.pendingCount()
    pendingCount.value = data?.count || 0
  } catch {
    pendingCount.value = 0
  }
}

async function approve(id) {
  handlingId.value = id
  try {
    await appealApi.handle(id, { approve: true })
    toast.success('已通过申诉，账号已解封')
    await Promise.all([loadPage(pager.page), refreshCount()])
  } catch (e) {
    toast.error(e?.message || '操作失败')
  } finally {
    handlingId.value = null
  }
}

function openReject(id) {
  rejectModal.appealId = id
  rejectModal.reason = ''
  rejectModal.open = true
}

async function confirmReject() {
  const reason = rejectModal.reason.trim()
  if (reason.length > 200) {
    toast.error('驳回理由最多 200 字')
    return
  }
  handlingId.value = rejectModal.appealId
  try {
    await appealApi.handle(rejectModal.appealId, { approve: false, rejectReason: reason })
    toast.success('已驳回申诉')
    rejectModal.open = false
    await Promise.all([loadPage(pager.page), refreshCount()])
  } catch (e) {
    toast.error(e?.message || '操作失败')
  } finally {
    handlingId.value = null
  }
}

async function submitBan() {
  if (!banForm.userId) {
    toast.error('请输入用户ID')
    return
  }
  if (!banForm.reason.trim()) {
    toast.error('请填写封禁原因')
    return
  }
  banning.value = true
  try {
    await appealApi.ban({
      userId: Number(banForm.userId),
      days: Number(banForm.days) || 0,
      reason: banForm.reason.trim()
    })
    toast.success('用户已被封禁')
    banForm.userId = null
    banForm.reason = ''
    showBanPanel.value = false
    await refreshCount()
  } catch (e) {
    toast.error(e?.message || '封禁失败')
  } finally {
    banning.value = false
  }
}

async function unban(userId) {
  try {
    await appealApi.unban(userId)
    toast.success('用户已解封')
    await loadPage(pager.page)
  } catch (e) {
    toast.error(e?.message || '解封失败')
  }
}

onMounted(() => {
  loadPage(1)
  refreshCount()
})
</script>

<template>
  <div class="page admin-appeal-page">
    <div class="container">
      <header class="page-head">
        <div class="head-text">
          <h1 class="title">
            申诉管理
            <span v-if="pendingCount > 0" class="pending-badge">{{ pendingCount }}</span>
          </h1>
          <p class="subtitle">处理用户封禁申诉，维护社区秩序</p>
        </div>
        <button class="btn btn-ghost btn-sm" :class="{ active: showBanPanel }" @click="showBanPanel = !showBanPanel">
          <AppIcon name="shield" :size="14" />
          封禁管理
        </button>
      </header>

      <AdminNav />

      <transition name="fade-up">
        <section v-if="showBanPanel" class="ban-panel glass">
          <h2 class="panel-title">封禁用户</h2>
          <div class="ban-grid">
            <input v-model.number="banForm.userId" type="number" class="input" placeholder="用户ID" />
            <select v-model.number="banForm.days" class="input">
              <option :value="0">永久封禁</option>
              <option :value="1">1 天</option>
              <option :value="3">3 天</option>
              <option :value="7">7 天</option>
              <option :value="30">30 天</option>
            </select>
            <input v-model="banForm.reason" class="input ban-reason-input" placeholder="封禁原因（最多 200 字）" maxlength="200" />
            <button class="btn btn-primary btn-sm" :disabled="banning" @click="submitBan">
              {{ banning ? '处理中…' : '封禁' }}
            </button>
          </div>
        </section>
      </transition>

      <nav class="tabs">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          class="chip tab-chip"
          :class="{ active: activeTab === tab.key }"
          @click="switchTab(tab.key)"
        >
          {{ tab.label }}
        </button>
      </nav>

      <section class="appeal-list glass">
        <template v-if="loading">
          <div v-for="i in 4" :key="i" class="skeleton appeal-skel" />
        </template>
        <template v-else-if="list.length">
          <article v-for="item in list" :key="item.id" class="appeal-card">
            <div class="appeal-top">
              <div class="appeal-user">
                <UserAvatar :src="item.avatarUrl" :name="item.nickname || item.username" :size="40" />
                <div>
                  <p class="user-name">{{ item.nickname || item.username || '用户' + item.userId }}</p>
                  <p class="user-sub">申诉时间 {{ item.createTime }}</p>
                </div>
              </div>
              <span class="appeal-status" :class="item.status.toLowerCase()">{{ statusText(item.status) }}</span>
            </div>

            <dl v-if="item.banReason" class="appeal-meta">
              <div>
                <dt>封禁原因</dt>
                <dd>{{ item.banReason }}</dd>
              </div>
            </dl>
            <p class="appeal-reason">{{ item.reason }}</p>
            <div v-if="item.evidenceUrls?.length" class="appeal-evidence">
              <img v-for="(url, idx) in item.evidenceUrls" :key="idx" :src="url" alt="凭证" />
            </div>

            <p v-if="item.status === 'REJECTED' && item.rejectReason" class="appeal-handled">
              <AppIcon name="info" :size="13" /> 驳回理由：{{ item.rejectReason }}
            </p>
            <p v-if="item.handlerName" class="appeal-handled">
              处理人：{{ item.handlerName }} · {{ item.handleTime }}
            </p>

            <div v-if="item.status === 'PENDING'" class="appeal-actions">
              <button class="btn btn-primary btn-sm" :disabled="handlingId === item.id" @click="approve(item.id)">
                <AppIcon name="check" :size="14" /> 通过（解封）
              </button>
              <button class="btn btn-ghost btn-sm danger" :disabled="handlingId === item.id" @click="openReject(item.id)">
                <AppIcon name="close" :size="14" /> 驳回
              </button>
            </div>
            <div v-else-if="item.status === 'APPROVED'" class="appeal-actions">
              <button class="btn btn-ghost btn-sm" @click="unban(item.userId)">
                <AppIcon name="shield" :size="14" /> 重新封禁
              </button>
            </div>
          </article>
        </template>
        <div v-else class="empty">
          <AppIcon name="shield" :size="40" class="empty-icon" />
          <p>暂无申诉记录</p>
        </div>
      </section>

      <div v-if="!loading && hasMore" class="load-more">
        <button class="btn btn-ghost" @click="loadMore">加载更多</button>
      </div>
    </div>

    <!-- 驳回理由弹窗 -->
    <transition name="fade">
      <div v-if="rejectModal.open" class="modal-mask" @click.self="rejectModal.open = false">
        <div class="modal glass">
          <h3 class="modal-title">驳回申诉</h3>
          <p class="modal-hint">请填写驳回理由（选填，最多 200 字）</p>
          <textarea
            v-model="rejectModal.reason"
            class="input modal-textarea"
            maxlength="200"
            rows="3"
            placeholder="说明驳回原因…"
          />
          <div class="modal-actions">
            <button class="btn btn-ghost btn-sm" @click="rejectModal.open = false">取消</button>
            <button class="btn btn-primary btn-sm" :disabled="handlingId === rejectModal.appealId" @click="confirmReject">
              {{ handlingId === rejectModal.appealId ? '处理中…' : '确认驳回' }}
            </button>
          </div>
        </div>
      </div>
    </transition>
  </div>
</template>

<style scoped>
.admin-appeal-page {
  padding-top: calc(var(--header-height) + 28px);
  padding-bottom: calc(var(--player-height) + 40px);
}

.page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 18px;
  flex-wrap: wrap;
}

.title {
  margin: 0;
  font-size: 26px;
  font-weight: 800;
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.pending-badge {
  min-width: 22px;
  height: 22px;
  padding: 0 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 99px;
  font-size: 12px;
  font-weight: 800;
  color: #fff;
  background: linear-gradient(135deg, #f472b6, #ef4444);
}

.subtitle {
  margin: 6px 0 0;
  color: var(--text-faint);
  font-size: 13px;
}

.head-actions .btn.active {
  color: var(--cyan);
  border-color: rgba(125, 211, 252, 0.4);
}

.ban-panel {
  padding: 18px;
  border-radius: var(--radius);
  margin-bottom: 18px;
}

.panel-title {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 700;
}

.ban-grid {
  display: grid;
  grid-template-columns: 140px 140px 1fr auto;
  gap: 10px;
  align-items: center;
}

.ban-reason-input {
  min-width: 0;
}

.tabs {
  display: flex;
  gap: 10px;
  margin-bottom: 16px;
}

.appeal-list {
  border-radius: var(--radius);
  padding: 8px 20px;
  min-height: 320px;
}

.appeal-skel {
  height: 160px;
  margin: 12px 0;
  border-radius: 14px;
}

.appeal-card {
  padding: 18px 0;
  border-bottom: 1px solid rgba(255, 255, 255, 0.055);
}

.appeal-card:last-child {
  border-bottom: none;
}

.appeal-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.appeal-user {
  display: flex;
  align-items: center;
  gap: 12px;
}

.user-name {
  margin: 0;
  font-size: 14px;
  font-weight: 700;
}

.user-sub {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--text-faint);
}

.appeal-status {
  padding: 2px 10px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 700;
  flex-shrink: 0;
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

.appeal-meta {
  display: flex;
  gap: 24px;
  margin: 12px 0 0;
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.03);
}

.appeal-meta dt {
  font-size: 11px;
  color: var(--text-faint);
  margin-bottom: 2px;
}

.appeal-meta dd {
  margin: 0;
  font-size: 13px;
  color: var(--text-dim);
}

.appeal-reason {
  margin: 12px 0 0;
  font-size: 14px;
  color: var(--text);
  line-height: 1.7;
}

.appeal-evidence {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.appeal-evidence img {
  width: 80px;
  height: 80px;
  border-radius: 10px;
  object-fit: cover;
  border: 1px solid var(--line);
}

.appeal-handled {
  margin: 10px 0 0;
  font-size: 12px;
  color: var(--text-faint);
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.appeal-actions {
  display: flex;
  gap: 10px;
  margin-top: 14px;
}

.btn.danger:hover {
  color: #fca5a5;
  border-color: rgba(239, 68, 68, 0.4);
}

.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 64px 0;
  color: var(--text-dim);
}

.empty-icon {
  color: var(--text-faint);
}

.load-more {
  display: flex;
  justify-content: center;
  margin-top: 18px;
}

.modal-mask {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.6);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 200;
  padding: 20px;
}

.modal {
  width: 100%;
  max-width: 440px;
  padding: 24px;
  border-radius: var(--radius);
}

.modal-title {
  margin: 0 0 6px;
  font-size: 17px;
  font-weight: 700;
}

.modal-hint {
  margin: 0 0 14px;
  font-size: 12px;
  color: var(--text-faint);
}

.modal-textarea {
  resize: vertical;
  min-height: 80px;
  font-family: inherit;
  margin-bottom: 16px;
}

.modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

@media (max-width: 760px) {
  .ban-grid {
    grid-template-columns: 1fr;
  }

  .appeal-list {
    padding: 4px 14px;
  }

  .appeal-top {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
