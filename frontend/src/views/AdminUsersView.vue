<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { appealApi } from '@/api/appeal'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import AdminNav from '@/components/AdminNav.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import VipBadge from '@/components/VipBadge.vue'

const toast = useToastStore()

const tabs = [
  { key: '', label: '全部' },
  { key: 'NORMAL', label: '正常' },
  { key: 'BANNED', label: '封禁中' },
  { key: 'PERMANENT_BANNED', label: '永久封禁' }
]

const keyword = ref('')
const activeTab = ref('')
const loading = ref(false)
const loadingMore = ref(false)
const list = ref([])
const pager = reactive({ page: 1, size: 10, total: 0, pages: 0 })
let searchTimer = null

// 封禁弹窗
const banModal = reactive({ open: false, user: null, days: 7, reason: '' })
const banning = ref(false)
// 解封确认
const unbanDialog = reactive({ open: false, user: null })
const unbanning = ref(false)

/** 封禁 / 解封记录（SRS ADM-03） */
const recordsModal = reactive({ open: false, user: null, loading: false, list: [] })

async function openRecords(user) {
  recordsModal.user = user
  recordsModal.open = true
  recordsModal.loading = true
  recordsModal.list = []
  try {
    recordsModal.list = (await appealApi.banRecords(user.id)) || []
  } catch (e) {
    toast.error(e?.message || '记录加载失败')
  } finally {
    recordsModal.loading = false
  }
}

const hasMore = computed(() => pager.page < pager.pages)

function statusText(s) {
  return { NORMAL: '正常', BANNED: '封禁中', PERMANENT_BANNED: '永久封禁' }[s] || s || '未知'
}

function roleText(r) {
  return r === 'ADMIN' ? '管理员' : '用户'
}

async function loadPage(page = 1) {
  if (page === 1) loading.value = true
  else loadingMore.value = true
  try {
    const data = await appealApi.adminUsers({
      keyword: keyword.value.trim() || undefined,
      status: activeTab.value || undefined,
      page,
      size: pager.size
    })
    list.value = page === 1 ? (data?.records || []) : [...list.value, ...(data?.records || [])]
    pager.page = Number(data?.page) || page
    pager.total = Number(data?.total) || 0
    pager.pages = Number(data?.pages) || 0
  } catch (e) {
    toast.error(e?.message || '用户加载失败')
  } finally {
    loading.value = false
    loadingMore.value = false
  }
}

function switchTab(key) {
  if (activeTab.value === key) return
  activeTab.value = key
  loadPage(1)
}

function onSearchInput() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => loadPage(1), 350)
}

async function loadMore() {
  await loadPage(pager.page + 1)
}

function openBan(user) {
  banModal.user = user
  banModal.days = 7
  banModal.reason = ''
  banModal.open = true
}

async function confirmBan() {
  if (!banModal.reason.trim()) {
    toast.error('请填写封禁原因')
    return
  }
  banning.value = true
  try {
    await appealApi.ban({
      userId: banModal.user.id,
      days: Number(banModal.days) || 0,
      reason: banModal.reason.trim()
    })
    toast.success(`已封禁「${banModal.user.nickname || banModal.user.username}」`)
    banModal.open = false
    await loadPage(pager.page)
  } catch (e) {
    toast.error(e?.message || '封禁失败')
  } finally {
    banning.value = false
  }
}

function openUnban(user) {
  unbanDialog.user = user
  unbanDialog.open = true
}

async function confirmUnban() {
  unbanning.value = true
  try {
    await appealApi.unban(unbanDialog.user.id)
    toast.success(`已解封「${unbanDialog.user.nickname || unbanDialog.user.username}」`)
    unbanDialog.open = false
    await loadPage(pager.page)
  } catch (e) {
    toast.error(e?.message || '解封失败')
  } finally {
    unbanning.value = false
  }
}

onMounted(() => loadPage(1))
</script>

<template>
  <div class="page admin-users-page">
    <div class="container">
      <header class="page-head">
        <div class="head-text">
          <h1 class="title">用户管理</h1>
          <p class="subtitle">搜索用户并执行封禁 / 解封，被封禁用户仅能访问申诉页</p>
        </div>
      </header>

      <AdminNav />

      <div class="toolbar">
        <div class="search-box">
          <AppIcon name="search" :size="15" class="search-icon" />
          <input
            v-model="keyword"
            class="input search-input"
            placeholder="搜索用户名 / 昵称"
            @input="onSearchInput"
          />
        </div>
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
      </div>

      <section class="user-list glass">
        <template v-if="loading">
          <div v-for="i in 5" :key="i" class="skeleton user-skel" />
        </template>
        <template v-else-if="list.length">
          <article v-for="user in list" :key="user.id" class="user-item">
            <div class="user-cell">
              <UserAvatar :src="user.avatarUrl" :name="user.nickname || user.username" :size="42" :vip-type="user.vipType" />
              <div class="user-info">
                <p class="user-name">
                  {{ user.nickname || user.username }}
                  <VipBadge v-if="user.vipType && user.vipType !== 'NORMAL'" :type="user.vipType" size="sm" />
                </p>
                <p class="user-sub">@{{ user.username }} · ID {{ user.id }}</p>
              </div>
            </div>

            <div class="meta-cell">
              <span class="role-tag" :class="{ admin: user.role === 'ADMIN' }">{{ roleText(user.role) }}</span>
              <span class="status-tag" :class="(user.status || '').toLowerCase().replace('_', '-')">
                {{ statusText(user.status) }}
              </span>
              <span v-if="user.status === 'BANNED' && user.banEndTime" class="ban-until">
                <AppIcon name="clock" :size="12" /> 至 {{ user.banEndTime }}
              </span>
            </div>

            <div class="contact-cell">
              <p v-if="user.email" class="contact-line"><AppIcon name="mail" :size="12" /> {{ user.email }}</p>
              <p v-if="user.phone" class="contact-line"><AppIcon name="phone" :size="12" /> {{ user.phone }}</p>
              <p class="contact-line muted">注册于 {{ (user.createTime || '').slice(0, 10) }}</p>
            </div>

            <div class="action-cell">
              <button
                v-if="user.status === 'NORMAL'"
                class="btn btn-ghost btn-sm danger"
                @click="openBan(user)"
              >
                <AppIcon name="shield" :size="14" /> 封禁
              </button>
              <button
                v-else
                class="btn btn-ghost btn-sm safe"
                @click="openUnban(user)"
              >
                <AppIcon name="check" :size="14" /> 解封
              </button>
              <button class="btn btn-ghost btn-sm" @click="openRecords(user)">
                <AppIcon name="clock" :size="14" /> 记录
              </button>
            </div>
          </article>
        </template>
        <div v-else class="empty">
          <AppIcon name="user" :size="40" class="empty-icon" />
          <p>没有找到匹配的用户</p>
        </div>
      </section>

      <div v-if="!loading && hasMore" class="load-more">
        <button class="btn btn-ghost" :disabled="loadingMore" @click="loadMore">
          {{ loadingMore ? '加载中…' : `加载更多（${pager.total - list.length} 位未展示）` }}
        </button>
      </div>
    </div>

    <!-- 封禁弹窗 -->
    <transition name="fade">
      <div v-if="banModal.open" class="modal-mask" @click.self="banModal.open = false">
        <div class="modal glass">
          <h3 class="modal-title">
            封禁用户
            <span v-if="banModal.user" class="modal-user">「{{ banModal.user.nickname || banModal.user.username }}」</span>
          </h3>
          <label class="field-label">封禁时长</label>
          <select v-model.number="banModal.days" class="input">
            <option :value="1">1 天</option>
            <option :value="3">3 天</option>
            <option :value="7">7 天</option>
            <option :value="30">30 天</option>
            <option :value="0">永久封禁</option>
          </select>
          <label class="field-label">封禁原因 <span class="count-hint">（将展示在对方的申诉页，10~200 字）</span></label>
          <textarea
            v-model="banModal.reason"
            class="input modal-textarea"
            maxlength="200"
            rows="3"
            placeholder="例如：发布违规评论…"
          />
          <div class="modal-actions">
            <button class="btn btn-ghost btn-sm" @click="banModal.open = false">取消</button>
            <button class="btn btn-danger btn-sm" :disabled="banning" @click="confirmBan">
              {{ banning ? '处理中…' : banModal.days === 0 ? '永久封禁' : `封禁 ${banModal.days} 天` }}
            </button>
          </div>
        </div>
      </div>
    </transition>

    <!-- 解封确认 -->
    <ConfirmDialog
      v-model="unbanDialog.open"
      title="解封用户"
      :message="`确定解封「${unbanDialog.user?.nickname || unbanDialog.user?.username || ''}」吗？解封后可正常使用平台功能。`"
      confirm-text="解封"
      :loading="unbanning"
      @confirm="confirmUnban"
    />

    <!-- 封禁 / 解封记录 -->
    <transition name="fade">
      <div v-if="recordsModal.open" class="modal-mask" @click.self="recordsModal.open = false">
        <div class="modal glass records-modal">
          <h3 class="modal-title">
            冻结记录
            <span v-if="recordsModal.user" class="modal-user">「{{ recordsModal.user.nickname || recordsModal.user.username }}」</span>
          </h3>
          <p v-if="recordsModal.loading" class="records-empty">加载中…</p>
          <p v-else-if="!recordsModal.list.length" class="records-empty">还没有封禁 / 解封记录</p>
          <ul v-else class="records-list">
            <li v-for="item in recordsModal.list" :key="item.id" class="records-item">
              <span class="records-action" :class="{ unban: item.action === 'UNBAN' }">
                {{ item.action === 'UNBAN' ? '解封' : (item.days ? `封禁 ${item.days} 天` : '永久封禁') }}
              </span>
              <span class="records-reason">{{ item.reason || '—' }}</span>
              <span class="records-time">{{ (item.createTime || '').replace('T', ' ').slice(0, 16) }}</span>
            </li>
          </ul>
          <div class="modal-actions">
            <button class="btn btn-ghost btn-sm" @click="recordsModal.open = false">关闭</button>
          </div>
        </div>
      </div>
    </transition>
  </div>
</template>

<style scoped>
.admin-users-page {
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

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
  width: 280px;
  max-width: 100%;
}

.search-icon {
  position: absolute;
  left: 12px;
  color: var(--text-faint);
  pointer-events: none;
}

.search-input {
  width: 100%;
  padding-left: 34px;
}

.tabs {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.user-list {
  border-radius: var(--radius);
  padding: 6px 20px;
  min-height: 320px;
}

.user-skel {
  height: 76px;
  margin: 12px 0;
  border-radius: 14px;
}

.user-item {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 14px 0;
  border-bottom: 1px solid rgba(255, 255, 255, 0.055);
}

.user-item:last-child {
  border-bottom: none;
}

.user-cell {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 240px;
  flex-shrink: 0;
}

.user-name {
  margin: 0;
  font-size: 14px;
  font-weight: 700;
  display: flex;
  align-items: center;
  gap: 6px;
}

.user-sub {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--text-faint);
}

.meta-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  width: 250px;
  flex-shrink: 0;
}

.role-tag {
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 700;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--line);
}

.role-tag.admin {
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.12);
  border-color: rgba(125, 211, 252, 0.3);
}

.status-tag {
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 700;
}

.status-tag.normal {
  color: #86efac;
  background: rgba(34, 197, 94, 0.12);
  border: 1px solid rgba(34, 197, 94, 0.3);
}

.status-tag.banned {
  color: #fdba74;
  background: rgba(249, 115, 22, 0.12);
  border: 1px solid rgba(249, 115, 22, 0.32);
}

.status-tag.permanent-banned {
  color: #fca5a5;
  background: rgba(239, 68, 68, 0.12);
  border: 1px solid rgba(239, 68, 68, 0.3);
}

.ban-until {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--text-faint);
}

.contact-cell {
  flex: 1;
  min-width: 0;
}

.contact-line {
  margin: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-dim);
  line-height: 1.7;
}

.contact-line.muted {
  color: var(--text-faint);
}

.action-cell {
  flex-shrink: 0;
}

.btn.danger:hover {
  color: #fca5a5;
  border-color: rgba(239, 68, 68, 0.4);
}

.btn.safe:hover {
  color: #86efac;
  border-color: rgba(34, 197, 94, 0.4);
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
  margin: 0 0 16px;
  font-size: 17px;
  font-weight: 700;
}

.modal-user {
  color: var(--pink);
}

.records-modal {
  max-width: 560px;
}

.records-empty {
  color: var(--text-faint);
  font-size: 13px;
  padding: 12px 0;
}

.records-list {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 320px;
  overflow-y: auto;
}

.records-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid var(--line);
  font-size: 12.5px;
}

.records-action {
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 99px;
  color: #fca5a5;
  background: rgba(248, 113, 113, 0.12);
  border: 1px solid rgba(248, 113, 113, 0.3);
}

.records-action.unban {
  color: #86efac;
  background: rgba(134, 239, 172, 0.1);
  border-color: rgba(134, 239, 172, 0.3);
}

.records-reason {
  flex: 1;
  min-width: 0;
  color: var(--text-dim);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.records-time {
  flex-shrink: 0;
  color: var(--text-faint);
  font-size: 11.5px;
}

.field-label {
  display: block;
  font-size: 13px;
  color: var(--text-dim);
  margin: 12px 0 6px;
}

.count-hint {
  color: var(--text-faint);
  font-size: 12px;
}

.modal-textarea {
  resize: vertical;
  min-height: 80px;
  font-family: inherit;
}

.modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 18px;
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

@media (max-width: 900px) {
  .user-item {
    flex-wrap: wrap;
    gap: 10px;
  }

  .user-cell {
    width: auto;
    flex: 1;
  }

  .contact-cell {
    display: none;
  }

  .meta-cell {
    width: auto;
  }

  .action-cell {
    margin-left: auto;
  }
}
</style>
