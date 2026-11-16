<script setup>
import { computed, onMounted, ref } from 'vue'
import { reportApi } from '@/api/reports'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import BaseModal from '@/components/BaseModal.vue'
import EmptyState from '@/components/EmptyState.vue'

const toast = useToastStore()

const tabs = [
  { value: '', label: '全部' },
  { value: 'PENDING', label: '待处理' },
  { value: 'VERIFYING', label: '核实中' },
  { value: 'ACCEPTED', label: '已受理' },
  { value: 'REJECTED', label: '已驳回' },
  { value: 'MERGED', label: '已合并' }
]

const activeTab = ref('PENDING')
const loading = ref(false)
const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const pendingCount = ref(0)

const handleOpen = ref(false)
const handleTarget = ref(null)
const handleNote = ref('')
const handlePunish = ref('NONE')
const handlePunishDays = ref(7)
const handling = ref(false)
const handleError = ref('')

const mergeOpen = ref(false)
const mergeTarget = ref(null)
const mergeIntoId = ref('')
const merging = ref(false)
const mergeError = ref('')

const pages = computed(() => Math.max(1, Math.ceil(total.value / size)))

const typeText = (type) => ({ SONG: '歌曲', COMMENT: '评论', USER: '用户', MOMENT: '动态', MESSAGE: '私信' }[type] || type)
const statusClass = (status) => {
  if (status === 'PENDING') return 'pending'
  if (status === 'VERIFYING') return 'verifying'
  if (status === 'ACCEPTED') return 'accepted'
  if (status === 'MERGED') return 'merged'
  return 'rejected'
}

async function load() {
  loading.value = true
  try {
    const data = await reportApi.adminPage({ status: activeTab.value || undefined, page: page.value, size })
    records.value = data?.records || []
    total.value = data?.total || 0
  } catch (e) {
    toast.error(e.message || '举报列表加载失败')
  } finally {
    loading.value = false
  }
}

async function loadPendingCount() {
  try {
    const data = await reportApi.pendingCount()
    pendingCount.value = data?.count || 0
  } catch {
    pendingCount.value = 0
  }
}

function switchTab(value) {
  activeTab.value = value
  page.value = 1
  load()
}

function prevPage() {
  if (page.value <= 1) return
  page.value -= 1
  load()
}

function nextPage() {
  if (page.value >= pages.value) return
  page.value += 1
  load()
}

function openHandle(record) {
  handleTarget.value = record
  handleNote.value = ''
  handlePunish.value = 'NONE'
  handlePunishDays.value = 7
  handleError.value = ''
  handleOpen.value = true
}

async function submitHandle(action) {
  if (!handleTarget.value) return
  handling.value = true
  handleError.value = ''
  try {
    await reportApi.handle(handleTarget.value.id, {
      action,
      note: handleNote.value.trim() || null,
      punishType: handlePunish.value,
      punishDays: Number(handlePunishDays.value) || 0
    })
    const punishText = handlePunish.value === 'FREEZE_USER'
      ? '，已冻结被举报用户' : handlePunish.value === 'FREEZE_SONG' ? '，已冻结被举报歌曲' : ''
    toast.success(action === 'ACCEPT' ? '举报已受理，已通知举报人' + punishText : '举报已驳回，已通知举报人')
    handleOpen.value = false
    handleTarget.value = null
    await Promise.all([load(), loadPendingCount()])
  } catch (e) {
    handleError.value = e.message || '处理失败'
  } finally {
    handling.value = false
  }
}

/** 标记核实中（SRS ADM-06）：不处置，仅推进工单状态 */
async function markVerifying(record) {
  try {
    await reportApi.handle(record.id, { action: 'VERIFY' })
    toast.success(`工单 #${record.id} 已标记为核实中`)
    handleOpen.value = false
    handleTarget.value = null
    await Promise.all([load(), loadPendingCount()])
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

function openMerge(record) {
  mergeTarget.value = record
  mergeIntoId.value = ''
  mergeError.value = ''
  mergeOpen.value = true
}

async function submitMerge() {
  if (!mergeTarget.value) return
  const targetId = Number(mergeIntoId.value)
  if (!Number.isInteger(targetId) || targetId <= 0) {
    mergeError.value = '请填写正确的主工单号'
    return
  }
  merging.value = true
  mergeError.value = ''
  try {
    await reportApi.handle(mergeTarget.value.id, {
      action: 'MERGE',
      mergeIntoId: targetId,
      note: `重复举报，已并入工单 #${targetId}`
    })
    toast.success(`工单 #${mergeTarget.value.id} 已合并到 #${targetId}`)
    mergeOpen.value = false
    mergeTarget.value = null
    await Promise.all([load(), loadPendingCount()])
  } catch (e) {
    mergeError.value = e.message || '合并失败'
  } finally {
    merging.value = false
  }
}

function formatTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 16)
}

onMounted(() => {
  load()
  loadPendingCount()
})
</script>

<template>
  <div class="admin-reports page">
    <header class="head">
      <div>
        <p class="eyebrow">ADMIN · 内容治理</p>
        <h1>举报处理</h1>
        <p class="sub">
          用户对歌曲 / 评论 / 用户的举报工单；受理或驳回后会自动给举报人发站内通知。
          <span v-if="pendingCount" class="pending-tag">待处理 {{ pendingCount }}</span>
        </p>
      </div>
    </header>

    <AdminNav />

    <nav class="tabs">
      <button
        v-for="tab in tabs"
        :key="tab.value"
        class="tab"
        :class="{ active: activeTab === tab.value }"
        @click="switchTab(tab.value)"
      >
        {{ tab.label }}
      </button>
    </nav>

    <section class="panel glass">
      <p v-if="loading" class="placeholder">加载中…</p>
      <EmptyState
        v-else-if="!records.length"
        icon="shield"
        title="没有举报工单"
        :description="activeTab === 'PENDING' ? '当前没有待处理的举报，内容整体健康' : '该状态下暂无工单'"
      />
      <div v-else class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th class="idx">#</th>
              <th>被举报内容</th>
              <th>原因</th>
              <th class="sm-hide">举报人</th>
              <th class="sm-hide">时间</th>
              <th>状态</th>
              <th class="ops">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="record in records" :key="record.id">
              <td class="idx">{{ record.id }}</td>
              <td>
                <span class="type-tag">{{ typeText(record.targetType) }}</span>
                <span class="title">{{ record.targetTitle || `#${record.targetId}` }}</span>
                <p v-if="record.detail" class="detail">{{ record.detail }}</p>
                <div v-if="record.evidenceUrls && record.evidenceUrls.length" class="evidence-list">
                  <a v-for="(img, i) in record.evidenceUrls" :key="img" :href="img" target="_blank" rel="noopener">
                    <img :src="img" :alt="`举证材料 ${i + 1}`" />
                  </a>
                </div>
              </td>
              <td>{{ record.reasonText }}</td>
              <td class="sm-hide">{{ record.reporterName || record.reporterId }}</td>
              <td class="sm-hide">{{ formatTime(record.createTime) }}</td>
              <td>
                <span class="status" :class="statusClass(record.status)">{{ record.statusText }}</span>
                <p v-if="record.mergeIntoId" class="detail">已并入工单 #{{ record.mergeIntoId }}</p>
                <p v-if="record.handleNote" class="detail">备注：{{ record.handleNote }}</p>
              </td>
              <td class="ops">
                <div class="ops-group">
                  <button
                    v-if="record.status === 'PENDING' || record.status === 'VERIFYING'"
                    class="btn btn-primary btn-xs"
                    @click="openHandle(record)"
                  >
                    处理
                  </button>
                  <button
                    v-if="record.status === 'PENDING' || record.status === 'VERIFYING'"
                    class="btn btn-ghost btn-xs"
                    @click="openMerge(record)"
                  >
                    合并
                  </button>
                  <span v-if="record.status === 'ACCEPTED' || record.status === 'REJECTED' || record.status === 'MERGED'" class="faint">
                    {{ record.handleTime ? formatTime(record.handleTime) : '—' }}
                  </span>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <footer v-if="total > size" class="pager">
        <button class="btn btn-ghost btn-sm" :disabled="page <= 1" @click="prevPage">上一页</button>
        <span class="faint">{{ page }} / {{ pages }} · 共 {{ total }} 条</span>
        <button class="btn btn-ghost btn-sm" :disabled="page >= pages" @click="nextPage">下一页</button>
      </footer>
    </section>

    <BaseModal
      v-model="handleOpen"
      title="处理举报"
      subtitle="受理后会记录处置结果并通知举报人；驳回同样会通知举报人"
      width="560px"
    >
      <div v-if="handleTarget" class="handle-body">
        <dl class="info">
          <div><dt>对象</dt><dd>{{ typeText(handleTarget.targetType) }} · {{ handleTarget.targetTitle || `#${handleTarget.targetId}` }}</dd></div>
          <div><dt>原因</dt><dd>{{ handleTarget.reasonText }}</dd></div>
          <div><dt>举报人</dt><dd>{{ handleTarget.reporterName || handleTarget.reporterId }}</dd></div>
          <div><dt>时间</dt><dd>{{ formatTime(handleTarget.createTime) }}</dd></div>
        </dl>
        <p class="label">补充说明（举报人填写）</p>
        <p class="detail-box">{{ handleTarget.detail || '举报人未填写补充说明' }}</p>
        <p class="label">处理备注（会展示给举报人）</p>
        <textarea v-model="handleNote" class="input note" rows="3" maxlength="500" placeholder="例如：已下架该内容 / 经核实内容合规，无需处理" />
        <p class="label">处置动作（受理时生效）</p>
        <select v-model="handlePunish" class="input punish-select">
          <option value="NONE">仅记录结果</option>
          <option v-if="handleTarget.targetType === 'USER' || handleTarget.targetType === 'COMMENT'" value="FREEZE_USER">
            冻结被举报用户
          </option>
          <option v-if="handleTarget.targetType === 'SONG'" value="FREEZE_SONG">冻结被举报歌曲</option>
        </select>
        <label v-if="handlePunish === 'FREEZE_USER'" class="punish-days">
          <span>冻结天数（0=永久）</span>
          <input v-model="handlePunishDays" class="input" type="number" min="0" step="1" />
        </label>
        <p v-if="handleError" class="error">{{ handleError }}</p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="handleOpen = false">取消</button>
        <button
          v-if="handleTarget && handleTarget.status === 'PENDING'"
          class="btn btn-ghost btn-sm"
          :disabled="handling"
          @click="markVerifying(handleTarget)"
        >
          标记核实中
        </button>
        <button class="btn btn-ghost btn-sm danger" :disabled="handling" @click="submitHandle('REJECT')">
          驳回
        </button>
        <button class="btn btn-primary btn-sm" :disabled="handling" @click="submitHandle('ACCEPT')">
          {{ handling ? '处理中…' : '受理' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal
      v-model="mergeOpen"
      title="合并处理"
      subtitle="把重复举报并入主工单统一处理，被并入的工单会通知举报人"
      width="520px"
    >
      <div v-if="mergeTarget" class="handle-body">
        <dl class="info">
          <div><dt>当前工单</dt><dd>#{{ mergeTarget.id }} · {{ mergeTarget.targetTitle || `#${mergeTarget.targetId}` }}</dd></div>
          <div><dt>原因</dt><dd>{{ mergeTarget.reasonText }}</dd></div>
        </dl>
        <p class="label">要并入的主工单号</p>
        <input v-model="mergeIntoId" class="input" type="number" min="1" placeholder="例如 12" />
        <p class="detail">该工单会标记为「已合并」并关联主工单，之后不再单独处理。</p>
        <p v-if="mergeError" class="error">{{ mergeError }}</p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="mergeOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="merging" @click="submitMerge">
          {{ merging ? '合并中…' : '确认合并' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.admin-reports {
  max-width: 1180px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  margin-bottom: 18px;
}

.eyebrow {
  font-size: 12px;
  letter-spacing: 0.16em;
  color: var(--text-faint);
  margin-bottom: 8px;
}

.head h1 {
  font-size: 26px;
  margin-bottom: 10px;
}

.sub {
  font-size: 13px;
  color: var(--text-dim);
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.pending-tag {
  padding: 2px 9px;
  border-radius: 99px;
  font-size: 11.5px;
  color: #ffd9a8;
  background: rgba(251, 191, 36, 0.14);
  border: 1px solid rgba(251, 191, 36, 0.3);
}

.tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}

.tab {
  padding: 7px 16px;
  border-radius: 99px;
  font-size: 13px;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line);
  transition: all 0.2s;
}

.tab:hover {
  color: var(--text);
}

.tab.active {
  color: #0a0c16;
  font-weight: 700;
  border-color: transparent;
  background: var(--accent-gradient);
}

.panel {
  border-radius: 20px;
  padding: 16px 18px 12px;
}

.table-wrap {
  overflow-x: auto;
}

.table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.table th,
.table td {
  padding: 11px 10px;
  text-align: left;
  border-bottom: 1px solid var(--line-soft);
  vertical-align: top;
}

.table th {
  font-size: 12px;
  color: var(--text-dim);
  font-weight: 600;
  white-space: nowrap;
}

.table tbody tr:last-child td {
  border-bottom: none;
}

.idx {
  width: 52px;
  color: var(--text-faint);
}

.type-tag {
  display: inline-block;
  padding: 1px 7px;
  border-radius: 99px;
  font-size: 11px;
  margin-right: 6px;
  background: rgba(255, 255, 255, 0.08);
  color: var(--text-dim);
}

.title {
  font-weight: 600;
}

.detail {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-faint);
  max-width: 320px;
  word-break: break-all;
}

.evidence-list {
  display: flex;
  gap: 6px;
  margin-top: 6px;
}

.evidence-list img {
  width: 56px;
  height: 56px;
  border-radius: 8px;
  object-fit: cover;
  border: 1px solid var(--line);
}

.status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  white-space: nowrap;
}

.status.pending {
  color: #ffd9a8;
  background: rgba(251, 191, 36, 0.14);
}

.status.accepted {
  color: #a7f3d0;
  background: rgba(16, 185, 129, 0.14);
}

.status.rejected {
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.06);
}

.status.verifying {
  color: #bfdbfe;
  background: rgba(59, 130, 246, 0.16);
}

.status.merged {
  color: #e9d5ff;
  background: rgba(168, 85, 247, 0.16);
}

.ops-group {
  display: flex;
  gap: 6px;
  justify-content: flex-end;
  flex-wrap: wrap;
}

.ops {
  text-align: right;
  white-space: nowrap;
}

.btn-xs {
  padding: 5px 10px;
  font-size: 12px;
}

.btn-xs.danger {
  color: #f9a8b4;
}

.placeholder {
  padding: 40px;
  text-align: center;
  color: var(--text-dim);
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
  padding: 16px 0 6px;
}

.handle-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.info {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 16px;
  font-size: 12.5px;
}

.info dt {
  color: var(--text-faint);
  font-size: 11.5px;
}

.info dd {
  color: var(--text);
  word-break: break-all;
}

.label {
  font-size: 12.5px;
  color: var(--text-dim);
}

.detail-box {
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.04);
  font-size: 12.5px;
  color: var(--text-dim);
  line-height: 1.7;
  white-space: pre-wrap;
}

.note {
  resize: vertical;
  min-height: 76px;
}

.punish-select {
  width: 100%;
}

.punish-days {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
  color: var(--text-dim);
}

.punish-days .input {
  width: 110px;
}

.error {
  font-size: 12.5px;
  color: #ff9aa8;
}

@media (max-width: 720px) {
  .admin-reports {
    padding-left: 16px;
    padding-right: 16px;
  }

  .sm-hide {
    display: none;
  }

  .info {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
