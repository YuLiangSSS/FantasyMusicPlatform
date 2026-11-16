<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { notificationApi } from '@/api/notification'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import BaseModal from '@/components/BaseModal.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import EmptyState from '@/components/EmptyState.vue'

const toast = useToastStore()

const loading = ref(false)
const saving = ref(false)
const busyId = ref(null)
const records = ref([])
const statusFilter = ref('')
const keyword = ref('')

const noticeTypeText = {
  system: '公告',
  activity: '活动',
  audit: '审核',
  vip: '会员',
  interact: '互动'
}
const groupText = { ALL: '全体用户', USER: '普通用户', CREATOR: '音乐创作者', SPECIFIED: '指定用户' }
const statusText = { DRAFT: '草稿', PUBLISHED: '已发布', REVOKED: '已撤回' }

const form = reactive({
  open: false,
  id: null,
  title: '',
  content: '',
  noticeType: 'system',
  targetGroup: 'ALL',
  targetUserIds: '',
  expireDays: 7
})
const formError = ref('')

const deleteTarget = ref(null)
const revokeTarget = ref(null)
const confirmLoading = ref(false)

const filtered = computed(() => {
  const kw = keyword.value.trim()
  const list = records.value
  if (!kw) return list
  return list.filter((n) => `${n.title || ''}${n.content || ''}`.includes(kw))
})

async function load() {
  loading.value = true
  try {
    const data = await notificationApi.adminNotices({
      status: statusFilter.value || undefined,
      page: 1,
      size: 100
    })
    records.value = data?.records || []
  } catch (e) {
    toast.error(e?.message || '公告列表加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, {
    open: true,
    id: null,
    title: '',
    content: '',
    noticeType: 'system',
    targetGroup: 'ALL',
    targetUserIds: '',
    expireDays: 7
  })
  formError.value = ''
}

function openEdit(notice) {
  Object.assign(form, {
    open: true,
    id: notice.id,
    title: notice.title || '',
    content: notice.content || '',
    noticeType: notice.noticeType || 'system',
    targetGroup: notice.targetGroup || 'ALL',
    targetUserIds: notice.targetUserIds || '',
    expireDays: notice.expireDays ?? 0
  })
  formError.value = ''
}

function buildPayload() {
  const targetUserIds = String(form.targetUserIds || '')
    .split(/[\s,，]+/)
    .map((s) => Number(s))
    .filter((n) => Number.isFinite(n) && n > 0)
  return {
    title: form.title.trim(),
    content: form.content.trim(),
    noticeType: form.noticeType,
    targetGroup: form.targetGroup,
    targetUserIds,
    expireDays: Number(form.expireDays) || 0
  }
}

async function save(publishNow) {
  formError.value = ''
  if (!form.title.trim() || form.title.trim().length < 2) {
    formError.value = '公告标题需 2~64 字'
    return
  }
  if (!form.content.trim()) {
    formError.value = '请填写公告内容'
    return
  }
  if (form.targetGroup === 'SPECIFIED' && !buildPayload().targetUserIds.length) {
    formError.value = '请至少填写一个指定用户 ID'
    return
  }
  saving.value = true
  try {
    const payload = buildPayload()
    let noticeId = form.id
    if (noticeId) {
      await notificationApi.updateNotice(noticeId, payload)
    } else {
      const created = await notificationApi.createNotice(payload)
      noticeId = created?.id
    }
    if (publishNow) {
      const data = await notificationApi.publishNotice(noticeId)
      toast.success(`公告已发布，送达 ${data?.delivered ?? 0} 位用户`)
    } else {
      toast.success('公告草稿已保存')
    }
    form.open = false
    await load()
  } catch (e) {
    formError.value = e?.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function publishDraft(notice) {
  busyId.value = notice.id
  try {
    const data = await notificationApi.publishNotice(notice.id)
    toast.success(`公告已发布，送达 ${data?.delivered ?? 0} 位用户`)
    await load()
  } catch (e) {
    toast.error(e?.message || '发布失败')
  } finally {
    busyId.value = null
  }
}

async function confirmRevoke() {
  if (!revokeTarget.value) return
  confirmLoading.value = true
  try {
    const data = await notificationApi.revokeNotice(revokeTarget.value.id)
    toast.success(`公告已撤回，下架 ${data?.removed ?? 0} 条收件`)
    revokeTarget.value = null
    await load()
  } catch (e) {
    toast.error(e?.message || '撤回失败')
  } finally {
    confirmLoading.value = false
  }
}

async function confirmDelete() {
  if (!deleteTarget.value) return
  confirmLoading.value = true
  try {
    await notificationApi.deleteNotice(deleteTarget.value.id)
    toast.success('草稿已删除')
    deleteTarget.value = null
    await load()
  } catch (e) {
    toast.error(e?.message || '删除失败')
  } finally {
    confirmLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="admin-notices page">
    <header class="head">
      <div>
        <p class="eyebrow">ADMIN · 平台运营</p>
        <h1>公告管理</h1>
        <p class="sub">
          发布平台公告，按全体 / 普通用户 / 音乐创作者 / 指定用户定向推送；已发布的公告会出现在用户消息中心，未过期公告还会展示在首页。
        </p>
      </div>
      <button class="btn btn-primary btn-sm" @click="openCreate">
        <AppIcon name="plus" :size="14" />
        新建公告
      </button>
    </header>

    <AdminNav />

    <div class="toolbar">
      <nav class="tabs">
        <button class="tab" :class="{ active: statusFilter === '' }" @click="statusFilter = ''; load()">全部</button>
        <button class="tab" :class="{ active: statusFilter === 'DRAFT' }" @click="statusFilter = 'DRAFT'; load()">草稿</button>
        <button class="tab" :class="{ active: statusFilter === 'PUBLISHED' }" @click="statusFilter = 'PUBLISHED'; load()">已发布</button>
        <button class="tab" :class="{ active: statusFilter === 'REVOKED' }" @click="statusFilter = 'REVOKED'; load()">已撤回</button>
      </nav>
      <input v-model="keyword" class="input search" placeholder="搜索公告标题 / 内容" />
    </div>

    <section class="panel glass">
      <p v-if="loading" class="placeholder">加载中…</p>
      <EmptyState
        v-else-if="!filtered.length"
        icon="bell"
        title="还没有公告"
        description="点右上角「新建公告」发布第一条平台公告，用户会在消息中心和首页看到"
      />
      <div v-else class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th class="idx">#</th>
              <th>公告</th>
              <th class="sm-hide">类型</th>
              <th class="sm-hide">推送对象</th>
              <th class="num sm-hide">送达</th>
              <th class="sm-hide">有效期</th>
              <th>状态</th>
              <th class="ops">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in filtered" :key="row.id">
              <td class="idx">{{ row.id }}</td>
              <td>
                <div class="notice-cell">
                  <strong>{{ row.title }}</strong>
                  <span class="notice-content">{{ row.content }}</span>
                </div>
              </td>
              <td class="sm-hide">{{ noticeTypeText[row.noticeType] || '公告' }}</td>
              <td class="sm-hide">{{ groupText[row.targetGroup] || row.targetGroup }}</td>
              <td class="num sm-hide">{{ row.delivered ?? '—' }}</td>
              <td class="sm-hide">{{ row.expireDays ? `${row.expireDays} 天` : '长期有效' }}</td>
              <td>
                <span class="status" :class="row.status.toLowerCase()">{{ statusText[row.status] || row.status }}</span>
              </td>
              <td class="ops">
                <div class="ops-group">
                  <template v-if="row.status === 'DRAFT'">
                    <button class="btn btn-ghost btn-xs" @click="openEdit(row)">
                      <AppIcon name="edit" :size="13" />
                      编辑
                    </button>
                    <button class="btn btn-primary btn-xs" :disabled="busyId === row.id" @click="publishDraft(row)">发布</button>
                    <button class="btn btn-ghost btn-xs danger" @click="deleteTarget = row">删除</button>
                  </template>
                  <button v-else-if="row.status === 'PUBLISHED'" class="btn btn-ghost btn-xs danger" @click="revokeTarget = row">
                    撤回
                  </button>
                  <span v-else class="faint">已撤回</span>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <BaseModal v-model="form.open" :title="form.id ? '编辑公告草稿' : '新建公告'" width="560px">
      <div class="form-grid">
        <label class="field full">
          <span class="field-label">公告标题 *</span>
          <input v-model="form.title" class="input" maxlength="64" placeholder="公告标题（2~64 字）" />
        </label>
        <div class="field full">
          <span class="field-label">公告内容 *</span>
          <textarea v-model="form.content" class="input content" maxlength="2000" rows="5" placeholder="公告内容（最多 2000 字）" />
        </div>
        <label class="field">
          <span class="field-label">公告类型</span>
          <select v-model="form.noticeType" class="input">
            <option value="system">公告</option>
            <option value="activity">活动</option>
            <option value="audit">审核</option>
            <option value="vip">会员</option>
            <option value="interact">互动</option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">推送对象</span>
          <select v-model="form.targetGroup" class="input">
            <option value="ALL">全体用户</option>
            <option value="USER">普通用户</option>
            <option value="CREATOR">音乐创作者</option>
            <option value="SPECIFIED">指定用户</option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">有效期</span>
          <select v-model.number="form.expireDays" class="input">
            <option :value="0">长期有效</option>
            <option :value="1">1 天</option>
            <option :value="3">3 天</option>
            <option :value="7">7 天</option>
            <option :value="30">30 天</option>
          </select>
        </label>
        <input
          v-if="form.targetGroup === 'SPECIFIED'"
          v-model="form.targetUserIds"
          class="input field full"
          placeholder="指定用户 ID，用逗号分隔（最多 500 人）"
        />
      </div>
      <p v-if="formError" class="form-error">{{ formError }}</p>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="form.open = false">取消</button>
        <button class="btn btn-ghost btn-sm" :disabled="saving" @click="save(false)">存草稿</button>
        <button class="btn btn-primary btn-sm" :disabled="saving" @click="save(true)">
          {{ saving ? '处理中…' : '发布' }}
        </button>
      </template>
    </BaseModal>

    <ConfirmDialog
      :model-value="!!revokeTarget"
      title="撤回公告"
      :message="revokeTarget ? `确定撤回公告「${revokeTarget.title}」吗？撤回后用户消息中心不再展示该公告。` : ''"
      confirm-text="撤回"
      danger
      :loading="confirmLoading"
      @update:model-value="(v) => { if (!v) revokeTarget = null }"
      @confirm="confirmRevoke"
    />

    <ConfirmDialog
      :model-value="!!deleteTarget"
      title="删除草稿"
      :message="deleteTarget ? `确定删除公告草稿「${deleteTarget.title}」吗？删除后不可恢复。` : ''"
      confirm-text="删除"
      danger
      :loading="confirmLoading"
      @update:model-value="(v) => { if (!v) deleteTarget = null }"
      @confirm="confirmDelete"
    />
  </div>
</template>

<style scoped>
.admin-notices {
  max-width: 1180px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 18px;
  flex-wrap: wrap;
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
  max-width: 760px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-dim);
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}

.tabs {
  display: flex;
  gap: 8px;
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

.search {
  width: 220px;
  max-width: 100%;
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
  vertical-align: middle;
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

.num {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.notice-cell {
  display: flex;
  flex-direction: column;
  gap: 3px;
  max-width: 360px;
}

.notice-cell strong {
  font-weight: 600;
}

.notice-content {
  color: var(--text-faint);
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  white-space: nowrap;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.06);
}

.status.published {
  color: #a7f3d0;
  background: rgba(16, 185, 129, 0.14);
}

.status.revoked {
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.04);
}

.ops {
  text-align: right;
  white-space: nowrap;
}

.ops-group {
  display: inline-flex;
  gap: 6px;
  justify-content: flex-end;
}

.btn-xs {
  padding: 5px 10px;
  font-size: 12px;
}

.btn-xs.danger {
  color: #f9a8b4;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.field.full {
  grid-column: 1 / -1;
}

.field-label {
  font-size: 12.5px;
  color: var(--text-dim);
}

.content {
  resize: vertical;
  font-family: inherit;
  min-height: 120px;
}

.form-error {
  margin-top: 12px;
  font-size: 12.5px;
  color: #ff9aa8;
}

.faint {
  color: var(--text-faint);
  font-size: 12.5px;
}

.placeholder {
  padding: 40px;
  text-align: center;
  color: var(--text-dim);
}

@media (max-width: 720px) {
  .admin-notices {
    padding-left: 16px;
    padding-right: 16px;
  }

  .sm-hide {
    display: none;
  }

  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .search {
    width: 100%;
  }
}
</style>
