<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { adminApi } from '@/api/admin'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'

const toast = useToastStore()

const tabs = [
  { key: '', label: '全部' },
  { key: 'BAN_USER', label: '封禁' },
  { key: 'UNBAN_USER', label: '解封' },
  { key: 'HANDLE_APPEAL', label: '申诉处理' },
  { key: 'PUBLISH_ANNOUNCEMENT', label: '公告发布' }
]

const activeTab = ref('')
const loading = ref(false)
const loadingMore = ref(false)
const list = ref([])
const pager = reactive({ page: 1, size: 20, total: 0, pages: 0 })

const hasMore = computed(() => pager.page < pager.pages)

function actionText(action) {
  return {
    BAN_USER: '封禁用户',
    UNBAN_USER: '解封用户',
    HANDLE_APPEAL: '处理申诉',
    PUBLISH_ANNOUNCEMENT: '发布公告'
  }[action] || action || '未知操作'
}

function targetText(log) {
  const type = { USER: '用户', APPEAL: '申诉', NOTICE: '公告' }[log.targetType]
  if (!type) return '—'
  return `${type} #${log.targetId ?? '-'}`
}

async function loadPage(page = 1) {
  if (page === 1) loading.value = true
  else loadingMore.value = true
  try {
    const data = await adminApi.auditLogs({
      action: activeTab.value || undefined,
      page,
      size: pager.size
    })
    list.value = page === 1 ? (data?.records || []) : [...list.value, ...(data?.records || [])]
    pager.page = Number(data?.page) || page
    pager.total = Number(data?.total) || 0
    pager.pages = Number(data?.pages) || 0
  } catch (e) {
    toast.error(e?.message || '审计日志加载失败')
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

onMounted(() => loadPage(1))
</script>

<template>
  <div class="page admin-audit-page">
    <div class="container">
      <header class="page-head">
        <div class="head-text">
          <h1 class="title">审计日志</h1>
          <p class="subtitle">后台关键操作自动留痕：封禁 / 解封 / 申诉处理 / 公告发布</p>
        </div>
      </header>

      <AdminNav />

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

      <section class="audit-list glass">
        <template v-if="loading">
          <div v-for="i in 5" :key="i" class="skeleton audit-skel" />
        </template>
        <template v-else-if="list.length">
          <article v-for="log in list" :key="log.id" class="audit-item">
            <div class="audit-main">
              <span class="action-tag" :class="{ danger: log.action === 'BAN_USER', ok: log.action === 'UNBAN_USER' }">
                {{ actionText(log.action) }}
              </span>
              <div class="audit-info">
                <p class="audit-detail">{{ log.detail || '—' }}</p>
                <p class="audit-sub">
                  {{ log.operatorName || '系统' }} · {{ targetText(log) }}
                  <template v-if="log.ip"> · IP {{ log.ip }}</template>
                </p>
              </div>
            </div>
            <span class="audit-time"><AppIcon name="clock" :size="12" /> {{ log.createTime }}</span>
          </article>
        </template>
        <div v-else class="empty">
          <AppIcon name="shield" :size="40" class="empty-icon" />
          <p>还没有审计记录，执行一次封禁 / 公告发布后再来看看</p>
        </div>
      </section>

      <div v-if="!loading && hasMore" class="load-more">
        <button class="btn btn-ghost" :disabled="loadingMore" @click="loadPage(pager.page + 1)">
          {{ loadingMore ? '加载中…' : `加载更多（${pager.total - list.length} 条未展示）` }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.admin-audit-page .tabs {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.tab-chip {
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
  color: var(--text-dim);
  border-radius: 99px;
  padding: 6px 14px;
  font-size: 12.5px;
  cursor: pointer;
  transition: all 0.2s var(--ease);
}

.tab-chip:hover {
  color: var(--text);
}

.tab-chip.active {
  color: var(--text);
  background: var(--accent-gradient);
  border-color: transparent;
  font-weight: 700;
}

.audit-list {
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.audit-skel {
  height: 62px;
  margin-bottom: 8px;
}

.audit-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 12px 14px;
  border-radius: 12px;
}

.audit-item:hover {
  background: rgba(255, 255, 255, 0.04);
}

.audit-main {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.action-tag {
  flex-shrink: 0;
  font-size: 12px;
  padding: 4px 10px;
  border-radius: 999px;
  background: rgba(124, 140, 255, 0.16);
  white-space: nowrap;
}

.action-tag.danger {
  background: rgba(255, 107, 129, 0.16);
  color: #ff8ba0;
}

.action-tag.ok {
  background: rgba(110, 231, 168, 0.16);
  color: #6ee7a8;
}

.audit-info {
  min-width: 0;
}

.audit-detail {
  margin: 0;
  font-size: 13.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.audit-sub {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--text-faint);
}

.audit-time {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: var(--text-faint);
}

.empty {
  text-align: center;
  padding: 46px 0;
  color: var(--text-faint);
}

.empty-icon {
  opacity: 0.4;
}

.empty p {
  margin-top: 10px;
  font-size: 13px;
}

.load-more {
  display: flex;
  justify-content: center;
  margin-top: 18px;
}

@media (max-width: 640px) {
  .audit-item {
    flex-direction: column;
    align-items: flex-start;
    gap: 6px;
  }

  .audit-detail {
    white-space: normal;
  }
}
</style>
