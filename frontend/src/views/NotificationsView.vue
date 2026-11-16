<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { notificationApi } from '@/api/notification'
import { useNotificationStore } from '@/stores/notification'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import { relativeTime } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import SignInCard from '@/components/SignInCard.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'

const router = useRouter()
const userStore = useUserStore()
const toast = useToastStore()
const notificationStore = useNotificationStore()

const tabs = [
  { key: '', label: '全部' },
  { key: 'interact', label: '互动' },
  { key: 'system', label: '系统公告' }
]

const activeTab = ref('')
const loading = ref(false)
const loadingMore = ref(false)
const list = ref([])
const pager = reactive({ page: 1, size: 10, total: 0, pages: 0 })
const markingAll = ref(false)
/* 删除消息（逻辑删除，SRS MSG-01） */
const deleteOpen = ref(false)
const deleteTarget = ref(null)
const deleting = ref(false)
/* 撤回消息（SRS MSG-01）：发送者 2 分钟内 / 管理员任意消息 */
const recallOpen = ref(false)
const recallTarget = ref(null)
const recalling = ref(false)

const isAdmin = computed(() => userStore.user?.role === 'ADMIN')
const showPublisher = ref(false)
const publishing = ref(false)
const publishForm = reactive({
  title: '',
  content: '',
  expireDays: 7,
  noticeType: 'system',
  targetGroup: 'ALL',
  targetUserIds: ''
})
/* 管理员公告管理（SRS ADM-04） */
const editingNoticeId = ref(null)
const adminNotices = ref([])
const noticesLoading = ref(false)
const groupText = { ALL: '全体用户', USER: '普通用户', CREATOR: '音乐创作者', SPECIFIED: '指定用户' }

const hasMore = computed(() => pager.page < pager.pages)

const typeText = {
  reply: '回复了你',
  like: '赞了你的评论',
  appeal: '申诉结果通知',
  report: '举报处理结果',
  listen_invite: '邀请你一起听歌'
}

function tabCount(key) {
  return key === 'interact' ? notificationStore.interact : notificationStore.system
}

/** 能点开跳转的消息：一起听歌邀请、带歌曲的互动消息 */
function isClickable(item) {
  if (item.type === 'listen_invite') return true
  return item.type !== 'system' && !!item.songId
}

async function loadPage(page = 1) {
  if (page === 1) loading.value = true
  else loadingMore.value = true
  try {
    const data = await notificationApi.list({
      category: activeTab.value || undefined,
      page,
      size: pager.size
    })
    const records = data?.records || []
    list.value = page === 1 ? records : [...list.value, ...records]
    pager.page = Number(data?.page) || page
    pager.total = Number(data?.total) || 0
    pager.pages = Number(data?.pages) || 0
  } catch (e) {
    toast.error(e?.message || '消息加载失败')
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

async function loadMore() {
  await loadPage(pager.page + 1)
}

async function openItem(item) {
  try {
    if (!item.isRead) {
      await notificationApi.markRead(item.id)
      item.isRead = true
      notificationStore.refresh()
    }
  } catch {
    // 已读状态失败不阻断跳转
  }
  if (item.type === 'listen_invite' && item.bizId) {
    router.push({ path: '/together', query: { room: String(item.bizId) } })
    return
  }
  if (item.songId && item.type !== 'system') {
    router.push(`/song/${item.songId}`)
  }
}

/** 删除消息：先确认，再逻辑删除并从列表移除 */
function askDelete(item) {
  deleteTarget.value = item
  deleteOpen.value = true
}

async function confirmDelete() {
  const target = deleteTarget.value
  if (!target || deleting.value) return
  deleting.value = true
  try {
    await notificationApi.remove(target.id)
    list.value = list.value.filter((item) => item.id !== target.id)
    pager.total = Math.max(0, pager.total - 1)
    deleteOpen.value = false
    deleteTarget.value = null
    await notificationStore.refresh()
    toast.success('消息已删除')
  } catch (e) {
    toast.error(e?.message || '删除失败')
  } finally {
    deleting.value = false
  }
}

/** 能否撤回：管理员任意消息；发送者本人 2 分钟内 */
function canRecall(item) {
  if (item.isRecalled) return false
  if (isAdmin.value) return true
  if (!item.senderId || Number(item.senderId) !== Number(userStore.user?.id)) return false
  const time = new Date(String(item.createTime || '').replace(' ', 'T')).getTime()
  return Number.isFinite(time) && Date.now() - time <= 2 * 60 * 1000
}

function askRecall(item) {
  recallTarget.value = item
  recallOpen.value = true
}

async function confirmRecall() {
  const target = recallTarget.value
  if (!target || recalling.value) return
  recalling.value = true
  try {
    await notificationApi.recall(target.id)
    target.isRecalled = true
    target.recallTime = new Date().toISOString()
    recallOpen.value = false
    recallTarget.value = null
    toast.success('消息已撤回')
  } catch (e) {
    toast.error(e?.message || '撤回失败')
  } finally {
    recalling.value = false
  }
}

async function markAllRead() {  if (markingAll.value) return
  markingAll.value = true
  try {
    await notificationApi.markAllRead(activeTab.value ? { category: activeTab.value } : undefined)
    list.value.forEach((item) => {
      item.isRead = true
    })
    await Promise.all([notificationStore.refresh(), loadPage(1)])
    toast.success('已全部标为已读')
  } catch (e) {
    toast.error(e?.message || '操作失败')
  } finally {
    markingAll.value = false
  }
}

function resetPublishForm() {
  editingNoticeId.value = null
  Object.assign(publishForm, {
    title: '', content: '', expireDays: 7, noticeType: 'system', targetGroup: 'ALL', targetUserIds: ''
  })
}

async function loadAdminNotices() {
  if (!isAdmin.value) return
  noticesLoading.value = true
  try {
    const data = await notificationApi.adminNotices({ page: 1, size: 50 })
    adminNotices.value = data?.records || []
  } catch {
    adminNotices.value = []
  } finally {
    noticesLoading.value = false
  }
}

function noticePayload() {
  const targetUserIds = String(publishForm.targetUserIds || '')
    .split(/[\s,，]+/)
    .map((s) => Number(s))
    .filter((n) => Number.isFinite(n) && n > 0)
  return {
    title: publishForm.title.trim(),
    content: publishForm.content.trim(),
    noticeType: publishForm.noticeType,
    targetGroup: publishForm.targetGroup,
    targetUserIds,
    expireDays: Number(publishForm.expireDays) || 0
  }
}

/** 保存草稿 / 直接发布 */
async function saveNotice(publishNow) {
  if (!publishForm.title.trim() || !publishForm.content.trim()) {
    toast.error('请填写公告标题和内容')
    return
  }
  if (publishForm.targetGroup === 'SPECIFIED' && !noticePayload().targetUserIds.length) {
    toast.error('请填写至少一个指定用户 ID')
    return
  }
  publishing.value = true
  try {
    const payload = noticePayload()
    let noticeId = editingNoticeId.value
    if (noticeId) {
      await notificationApi.updateNotice(noticeId, payload)
    } else {
      const created = await notificationApi.createNotice(payload)
      noticeId = created?.id
    }
    if (publishNow) {
      const data = await notificationApi.publishNotice(noticeId)
      toast.success(`公告已发布，送达 ${data?.delivered ?? 0} 位用户`)
      activeTab.value = 'system'
      await Promise.all([notificationStore.refresh(), loadPage(1)])
    } else {
      toast.success('公告草稿已保存')
    }
    resetPublishForm()
    if (publishNow) showPublisher.value = false
    await loadAdminNotices()
  } catch (e) {
    toast.error(e?.message || '公告操作失败')
  } finally {
    publishing.value = false
  }
}

function editNotice(notice) {
  editingNoticeId.value = notice.id
  Object.assign(publishForm, {
    title: notice.title || '',
    content: notice.content || '',
    expireDays: notice.expireDays ?? 0,
    noticeType: notice.noticeType || 'system',
    targetGroup: notice.targetGroup || 'ALL',
    targetUserIds: notice.targetUserIds || ''
  })
  showPublisher.value = true
}

async function publishDraft(notice) {
  publishing.value = true
  try {
    const data = await notificationApi.publishNotice(notice.id)
    toast.success(`公告已发布，送达 ${data?.delivered ?? 0} 位用户`)
    await Promise.all([loadAdminNotices(), loadPage(1), notificationStore.refresh()])
  } catch (e) {
    toast.error(e?.message || '发布失败')
  } finally {
    publishing.value = false
  }
}

async function revokeNotice(notice) {
  try {
    const data = await notificationApi.revokeNotice(notice.id)
    toast.success(`公告已撤回，下架 ${data?.removed ?? 0} 条收件`)
    await Promise.all([loadAdminNotices(), loadPage(1), notificationStore.refresh()])
  } catch (e) {
    toast.error(e?.message || '撤回失败')
  }
}

async function deleteDraft(notice) {
  try {
    await notificationApi.deleteNotice(notice.id)
    toast.success('草稿已删除')
    await loadAdminNotices()
  } catch (e) {
    toast.error(e?.message || '删除失败')
  }
}

onMounted(() => {
  loadPage(1)
  notificationStore.refresh()
  loadAdminNotices()
})
</script>

<template>
  <div class="page notifications-page">
    <div class="container">
      <header class="page-head">
        <div class="head-text">
          <h1 class="title">消息中心</h1>
          <p class="subtitle">互动回复、点赞与平台公告都在这里</p>
        </div>
        <div class="head-actions">
          <button
            v-if="isAdmin"
            class="btn btn-ghost btn-sm"
            :class="{ active: showPublisher }"
            @click="showPublisher = !showPublisher"
          >
            <AppIcon name="plus" :size="14" />
            发布公告
          </button>
          <button class="btn btn-ghost btn-sm" :disabled="markingAll" @click="markAllRead">
            <AppIcon name="check" :size="14" />
            全部标为已读
          </button>
        </div>
      </header>

      <!-- 每日签到（SRS 2.12 UC-MSG-02：签到奖励星币 + 连续签到达标奖励） -->
      <SignInCard compact />

      <transition name="fade-up">
        <section v-if="showPublisher && isAdmin" class="publisher glass">
          <h2 class="publisher-title">{{ editingNoticeId ? '编辑公告草稿' : '发布平台公告' }}</h2>
          <input v-model="publishForm.title" class="input" maxlength="64" placeholder="公告标题（2~64 字）" />
          <textarea
            v-model="publishForm.content"
            class="input publisher-content"
            maxlength="2000"
            rows="4"
            placeholder="公告内容（最多 2000 字）"
          />
          <div class="publisher-row">
            <label class="publisher-expire">
              类型
              <select v-model="publishForm.noticeType" class="input expire-select">
                <option value="system">公告</option>
                <option value="activity">活动</option>
                <option value="audit">审核</option>
                <option value="vip">会员</option>
                <option value="interact">互动</option>
              </select>
            </label>
            <label class="publisher-expire">
              推送对象
              <select v-model="publishForm.targetGroup" class="input expire-select">
                <option value="ALL">全体用户</option>
                <option value="USER">普通用户</option>
                <option value="CREATOR">音乐创作者</option>
                <option value="SPECIFIED">指定用户</option>
              </select>
            </label>
            <label class="publisher-expire">
              有效期
              <select v-model.number="publishForm.expireDays" class="input expire-select">
                <option :value="0">长期有效</option>
                <option :value="1">1 天</option>
                <option :value="3">3 天</option>
                <option :value="7">7 天</option>
                <option :value="30">30 天</option>
              </select>
            </label>
          </div>
          <input
            v-if="publishForm.targetGroup === 'SPECIFIED'"
            v-model="publishForm.targetUserIds"
            class="input"
            placeholder="指定用户 ID，用逗号分隔（最多 500 人）"
          />
          <div class="publisher-foot">
            <span class="publish-hint">草稿可再次编辑；发布后不可修改</span>
            <div class="publish-actions">
              <button class="btn btn-ghost btn-sm" @click="resetPublishForm(); showPublisher = false">取消</button>
              <button class="btn btn-ghost btn-sm" :disabled="publishing" @click="saveNotice(false)">存草稿</button>
              <button class="btn btn-primary btn-sm" :disabled="publishing" @click="saveNotice(true)">
                {{ publishing ? '处理中…' : '发布' }}
              </button>
            </div>
          </div>

          <div v-if="adminNotices.length" class="draft-list">
            <p class="draft-title">公告管理（{{ adminNotices.length }}）</p>
            <div v-for="notice in adminNotices" :key="notice.id" class="draft-item">
              <div class="draft-main">
                <strong>
                  {{ notice.title }}
                  <span class="notice-status" :class="notice.status.toLowerCase()">
                    {{ notice.status === 'DRAFT' ? '草稿' : notice.status === 'PUBLISHED' ? '已发布' : '已撤回' }}
                  </span>
                </strong>
                <span class="draft-meta">{{ groupText[notice.targetGroup] || notice.targetGroup }} · {{ notice.content }}</span>
              </div>
              <div class="draft-ops">
                <template v-if="notice.status === 'DRAFT'">
                  <button class="btn btn-ghost btn-xs" @click="editNotice(notice)">编辑</button>
                  <button class="btn btn-primary btn-xs" :disabled="publishing" @click="publishDraft(notice)">发布</button>
                  <button class="btn btn-ghost btn-xs danger" @click="deleteDraft(notice)">删除</button>
                </template>
                <button v-else-if="notice.status === 'PUBLISHED'" class="btn btn-ghost btn-xs danger" @click="revokeNotice(notice)">
                  撤回
                </button>
                <span v-else class="faint">已撤回</span>
              </div>
            </div>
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
          <span v-if="tab.key && tabCount(tab.key) > 0" class="tab-badge">{{ tabCount(tab.key) }}</span>
        </button>
      </nav>

      <section class="msg-list glass">
        <template v-if="loading">
          <div v-for="i in 5" :key="i" class="skeleton msg-skeleton" />
        </template>
        <template v-else-if="list.length">
          <article
            v-for="item in list"
            :key="item.id"
            class="msg-item"
            :class="{ unread: !item.isRead, clickable: isClickable(item) }"
            @click="openItem(item)"
          >
            <div class="msg-avatar">
              <UserAvatar
                v-if="item.senderId"
                :src="item.senderAvatar"
                :name="item.senderNickname || '幻'"
                :size="42"
              />
              <span v-else class="system-avatar">
                <AppIcon name="bell" :size="20" />
              </span>
              <span v-if="!item.isRead" class="unread-dot" />
            </div>

            <div class="msg-body">
              <div class="msg-row">
                <p class="msg-title">
                  <template v-if="item.type === 'system'">
                    <span class="system-tag">公告</span>
                    {{ item.title || '平台公告' }}
                  </template>
                  <template v-else-if="item.type === 'appeal'">
                    <span class="appeal-tag">申诉结果</span>
                    {{ item.title || '申诉处理结果' }}
                  </template>
                  <template v-else>
                    <strong>{{ item.senderNickname || '幻乐用户' }}</strong>
                    {{ typeText[item.type] || '给你发来一条消息' }}
                  </template>
                </p>
                <span class="msg-time">{{ relativeTime(item.createTime) }}</span>
              </div>
              <p v-if="item.isRecalled" class="msg-content recalled">该消息已撤回</p>
              <p v-else-if="item.content" class="msg-content">{{ item.content }}</p>
              <p v-if="item.songTitle" class="msg-song">
                <AppIcon name="music" :size="13" />
                来自歌曲「{{ item.songTitle }}」
              </p>
            </div>

            <button
              v-if="canRecall(item)"
              class="msg-recall"
              type="button"
              title="撤回这条消息"
              @click.stop="askRecall(item)"
            >
              撤回
            </button>

            <button
              class="msg-delete"
              type="button"
              title="删除这条消息"
              @click.stop="askDelete(item)"
            >
              <AppIcon name="trash" :size="14" />
            </button>

            <AppIcon v-if="isClickable(item)" name="chevron-right" :size="16" class="msg-arrow" />
          </article>
        </template>
        <div v-else class="empty">
          <AppIcon name="bell" :size="40" class="empty-icon" />
          <p>暂无消息</p>
          <p class="empty-hint">去歌曲论坛和大家聊聊，有人回复或点赞就会出现在这里</p>
        </div>
      </section>

      <div v-if="!loading && hasMore" class="load-more">
        <button class="btn btn-ghost" :disabled="loadingMore" @click="loadMore">
          {{ loadingMore ? '加载中…' : `加载更多（${pager.total - list.length} 条未展示）` }}
        </button>
      </div>
    </div>

    <ConfirmDialog
      v-model="recallOpen"
      title="撤回消息"
      message="撤回后消息内容会显示为「该消息已撤回」，确定撤回吗？"
      confirm-text="撤回"
      danger
      :loading="recalling"
      @confirm="confirmRecall"
    />

    <ConfirmDialog
      v-model="deleteOpen"
      title="删除消息"
      message="删除后不可恢复，确定删除这条消息吗？"
      confirm-text="删除"
      danger
      :loading="deleting"
      @confirm="confirmDelete"
    />
  </div>
</template>

<style scoped>
.notifications-page {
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
  letter-spacing: 0.01em;
}

.subtitle {
  margin: 6px 0 0;
  color: var(--text-faint);
  font-size: 13px;
}

.head-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.head-actions .btn.active {
  color: var(--cyan);
  border-color: rgba(125, 211, 252, 0.4);
}

/* 管理员公告发布面板 */
.publisher {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 18px;
  margin-bottom: 18px;
  border-radius: var(--radius);
}

.publisher-title {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
}

.publisher-content {
  resize: vertical;
  min-height: 96px;
  font-family: inherit;
}

.publisher-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.publisher-expire {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--text-dim);
  font-size: 13px;
}

.expire-select {
  width: auto;
  padding: 6px 10px;
}

.publisher-row {
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
}

.publish-hint {
  font-size: 12px;
  color: var(--text-faint);
}

.publish-actions {
  display: flex;
  gap: 8px;
}

.draft-list {
  border-top: 1px solid var(--line);
  padding-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.draft-title {
  font-size: 12.5px;
  color: var(--text-dim);
}

.draft-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 10px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid var(--line);
}

.draft-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
  font-size: 12.5px;
}

.draft-meta {
  color: var(--text-faint);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.draft-ops {
  display: flex;
  gap: 6px;
  flex-shrink: 0;
}

.notice-status {
  margin-left: 6px;
  padding: 1px 7px;
  border-radius: 99px;
  font-size: 10.5px;
  font-weight: 600;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.06);
}

.notice-status.published {
  color: #86efac;
  background: rgba(134, 239, 172, 0.12);
}

.notice-status.revoked {
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.04);
}

/* 分类 Tab */
.tabs {
  display: flex;
  gap: 10px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.tab-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.tab-badge {
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 99px;
  font-size: 10px;
  font-weight: 800;
  color: #fff;
  background: linear-gradient(135deg, #f472b6, #ef4444);
}

/* 消息列表 */
.msg-list {
  border-radius: var(--radius);
  padding: 6px 20px;
  min-height: 320px;
}

.msg-skeleton {
  height: 84px;
  margin: 14px 0;
  border-radius: 14px;
}

.msg-item {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  padding: 18px 2px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.055);
  transition: background 0.2s var(--ease);
}

.msg-item:last-child {
  border-bottom: none;
}

.msg-item.clickable {
  cursor: pointer;
}

.msg-item.clickable:hover {
  background: rgba(255, 255, 255, 0.03);
}

.msg-avatar {
  position: relative;
  flex-shrink: 0;
}

.unread-dot {
  position: absolute;
  top: 0;
  right: 0;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: linear-gradient(135deg, #f472b6, #ef4444);
  box-shadow: 0 0 0 2px rgba(5, 6, 13, 0.9);
}

.system-avatar {
  width: 42px;
  height: 42px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.12);
  border: 1px solid rgba(125, 211, 252, 0.3);
}

.msg-body {
  flex: 1;
  min-width: 0;
}

.msg-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.msg-title {
  margin: 0;
  font-size: 14px;
  color: var(--text-dim);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.msg-title strong {
  color: var(--text);
  font-weight: 700;
}

.msg-item.unread .msg-title {
  color: var(--text);
}

.msg-time {
  flex-shrink: 0;
  color: var(--text-faint);
  font-size: 12px;
}

.msg-content {
  margin: 7px 0 0;
  color: var(--text-dim);
  font-size: 13px;
  line-height: 1.65;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.msg-content.recalled {
  color: var(--text-faint);
  font-style: italic;
}

.msg-recall {
  position: absolute;
  top: 14px;
  right: 40px;
  font-size: 11.5px;
  color: #ffd9a8;
  padding: 2px 8px;
  border-radius: 99px;
  background: rgba(251, 191, 36, 0.12);
  border: 1px solid rgba(251, 191, 36, 0.28);
}

.msg-song {
  margin: 8px 0 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.08);
  border: 1px solid rgba(125, 211, 252, 0.22);
  border-radius: 99px;
  padding: 3px 10px;
}

.system-tag {
  display: inline-flex;
  align-items: center;
  margin-right: 6px;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 700;
  color: var(--violet);
  background: rgba(167, 139, 250, 0.12);
  border: 1px solid rgba(167, 139, 250, 0.3);
  vertical-align: 1px;
}

.appeal-tag {
  display: inline-flex;
  align-items: center;
  margin-right: 6px;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 700;
  color: var(--pink);
  background: rgba(244, 114, 182, 0.12);
  border: 1px solid rgba(244, 114, 182, 0.3);
  vertical-align: 1px;
}

.msg-arrow {
  flex-shrink: 0;
  margin-top: 14px;
  color: var(--text-faint);
}

.msg-delete {
  flex-shrink: 0;
  margin-top: 10px;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-faint);
  opacity: 0.55;
  transition: color 0.2s, background 0.2s, opacity 0.2s;
}

.msg-item:hover .msg-delete,
.msg-delete:focus-visible {
  opacity: 1;
}

.msg-delete:hover {
  color: #fca5a5;
  background: rgba(248, 113, 113, 0.12);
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

.empty p {
  margin: 0;
  font-size: 14px;
}

.empty-hint {
  color: var(--text-faint);
  font-size: 12px;
}

.load-more {
  display: flex;
  justify-content: center;
  margin-top: 18px;
}

@media (max-width: 760px) {
  .msg-list {
    padding: 4px 14px;
  }

  .msg-row {
    flex-direction: column;
    gap: 4px;
  }

  .msg-arrow {
    display: none;
  }
}

</style>
