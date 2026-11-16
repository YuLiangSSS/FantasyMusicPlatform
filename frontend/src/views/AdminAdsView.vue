<script setup>
import { onMounted, reactive, ref } from 'vue'
import { adminAdApi } from '@/api/ads'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import BaseModal from '@/components/BaseModal.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import EmptyState from '@/components/EmptyState.vue'
import ImageUploadInput from '@/components/ImageUploadInput.vue'
import VideoUploadInput from '@/components/VideoUploadInput.vue'
import { formatCount } from '@/utils/format'

const toast = useToastStore()

const loading = ref(false)
const records = ref([])
const statusFilter = ref('')

const form = reactive({
  open: false,
  saving: false,
  id: null,
  title: '',
  advertiser: '',
  coverUrl: '',
  videoUrl: '',
  linkUrl: '',
  durationSeconds: 15,
  weight: 1,
  status: 'ENABLED',
  adType: 'REWARD',
  budgetCoin: 0,
  startTime: '',
  endTime: ''
})
const formError = ref('')

const typeText = { REWARD: '激励视频', BANNER: 'Banner', SPLASH: '开屏' }
/** LocalDateTime -> datetime-local 输入值 */
const toLocalInput = (value) => (value ? String(value).slice(0, 16) : '')

const removeTarget = ref(null)
const removing = ref(false)

const statusText = (status) => (status === 'DISABLED' ? '已停用' : '投放中')

async function load() {
  loading.value = true
  try {
    const data = await adminAdApi.list({ status: statusFilter.value || undefined, page: 1, size: 50 })
    records.value = data?.records || []
  } catch (e) {
    toast.error(e.message || '广告列表加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, {
    open: true,
    saving: false,
    id: null,
    title: '',
    advertiser: '',
    coverUrl: '',
    videoUrl: '',
    linkUrl: '',
    durationSeconds: 15,
    weight: 1,
    status: 'ENABLED',
    adType: 'REWARD',
    budgetCoin: 0,
    startTime: '',
    endTime: ''
  })
  formError.value = ''
}

function openEdit(row) {
  Object.assign(form, {
    open: true,
    saving: false,
    id: row.id,
    title: row.title || '',
    advertiser: row.advertiser || '',
    coverUrl: row.coverUrl || '',
    videoUrl: row.videoUrl || '',
    linkUrl: row.linkUrl || '',
    durationSeconds: row.durationSeconds ?? 15,
    weight: row.weight ?? 1,
    status: row.status || 'ENABLED',
    adType: row.adType || 'REWARD',
    budgetCoin: row.budgetCoin ?? 0,
    startTime: toLocalInput(row.startTime),
    endTime: toLocalInput(row.endTime)
  })
  formError.value = ''
}

async function save() {
  formError.value = ''
  if (!form.title.trim()) {
    formError.value = '请填写广告标题'
    return
  }
  if (form.endTime && form.startTime && form.endTime < form.startTime) {
    formError.value = '投放结束时间不能早于开始时间'
    return
  }
  form.saving = true
  try {
    const payload = {
      title: form.title.trim(),
      advertiser: form.advertiser.trim() || null,
      coverUrl: form.coverUrl.trim() || null,
      videoUrl: form.videoUrl ? form.videoUrl.trim() : null,
      linkUrl: form.linkUrl.trim() || null,
      durationSeconds: Number(form.durationSeconds) || 15,
      weight: Number(form.weight) || 1,
      status: form.status,
      adType: form.adType,
      budgetCoin: Number(form.budgetCoin) || 0,
      startTime: form.startTime || null,
      endTime: form.endTime || null
    }
    if (form.id) await adminAdApi.update(form.id, payload)
    else await adminAdApi.create(payload)
    toast.success(form.id ? '广告已更新' : '广告已创建')
    form.open = false
    await load()
  } catch (e) {
    formError.value = e.message || '保存失败'
  } finally {
    form.saving = false
  }
}

async function toggle(row) {
  try {
    await adminAdApi.toggle(row.id, row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED')
    toast.success(row.status === 'ENABLED' ? '广告已停用' : '广告已启用')
    await load()
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

async function confirmRemove() {
  if (!removeTarget.value) return
  removing.value = true
  try {
    await adminAdApi.remove(removeTarget.value.id)
    toast.success('广告已删除')
    removeTarget.value = null
    await load()
  } catch (e) {
    toast.error(e.message || '删除失败')
  } finally {
    removing.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="admin-ads page">
    <header class="head">
      <div>
        <p class="eyebrow">ADMIN · 广告投放</p>
        <h1>广告管理</h1>
        <p class="sub">
          投放给「看广告免费听」使用的广告素材：会员歌曲用户观看满 15 秒即可免费听 1 小时（满 15 秒才计一次有效播放）。
        </p>
      </div>
      <div class="head-actions">
        <router-link to="/admin/ad-stats" class="btn btn-ghost btn-sm">
          <AppIcon name="chart" :size="14" />
          广告数据
        </router-link>
        <button class="btn btn-primary btn-sm" @click="openCreate">
          <AppIcon name="plus" :size="14" />
          新建广告
        </button>
      </div>
    </header>

    <AdminNav />

    <nav class="tabs">
      <button class="tab" :class="{ active: statusFilter === '' }" @click="statusFilter = ''; load()">全部</button>
      <button class="tab" :class="{ active: statusFilter === 'ENABLED' }" @click="statusFilter = 'ENABLED'; load()">投放中</button>
      <button class="tab" :class="{ active: statusFilter === 'DISABLED' }" @click="statusFilter = 'DISABLED'; load()">已停用</button>
    </nav>

    <section class="panel glass">
      <p v-if="loading" class="placeholder">加载中…</p>
      <EmptyState
        v-else-if="!records.length"
        icon="gem"
        title="还没有广告素材"
        description="点右上角「新建广告」投放第一条素材，用户就能通过看广告免费听收费单曲"
      />
      <div v-else class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th class="idx">#</th>
              <th>广告</th>
              <th class="sm-hide">广告主</th>
              <th class="num">时长</th>
              <th class="num">有效播放</th>
              <th class="num sm-hide">权重</th>
              <th class="sm-hide">类型</th>
              <th class="num sm-hide">预算 / 解锁</th>
              <th class="sm-hide">投放期</th>
              <th>状态</th>
              <th class="ops">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in records" :key="row.id">
              <td class="idx">{{ row.id }}</td>
              <td>
                <div class="ad-cell">
                  <img v-if="row.coverUrl" :src="row.coverUrl" :alt="row.title" class="ad-thumb" />
                  <span v-else class="ad-thumb empty"><AppIcon name="gem" :size="14" /></span>
                  <span>{{ row.title }}</span>
                </div>
              </td>
              <td class="sm-hide">{{ row.advertiser || '—' }}</td>
              <td class="num">{{ row.durationSeconds }}s</td>
              <td class="num">{{ formatCount(row.playCount || 0) }}</td>
              <td class="num sm-hide">{{ row.weight }}</td>
              <td class="sm-hide">{{ typeText[row.adType] || '激励视频' }}</td>
              <td class="num sm-hide">{{ row.budgetCoin ? formatCount(row.budgetCoin) : '不限' }} / {{ formatCount(row.viewCount || 0) }}</td>
              <td class="sm-hide period-cell">
                <span v-if="row.startTime || row.endTime">{{ toLocalInput(row.startTime) || '不限' }} ~ {{ toLocalInput(row.endTime) || '不限' }}</span>
                <span v-else>不限</span>
              </td>
              <td>
                <span class="status" :class="{ muted: row.status === 'DISABLED' }">{{ statusText(row.status) }}</span>
              </td>
              <td class="ops">
                <div class="ops-group">
                  <button class="btn btn-ghost btn-xs" @click="openEdit(row)">
                    <AppIcon name="edit" :size="13" />
                    编辑
                  </button>
                  <button class="btn btn-ghost btn-xs" @click="toggle(row)">
                    {{ row.status === 'ENABLED' ? '停用' : '启用' }}
                  </button>
                  <button class="btn btn-ghost btn-xs danger" @click="removeTarget = row">
                    <AppIcon name="trash" :size="13" />
                    删除
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <BaseModal v-model="form.open" :title="form.id ? '编辑广告' : '新建广告'" width="560px">
      <div class="form-grid">
        <label class="field full">
          <span class="field-label">广告标题 *</span>
          <input v-model="form.title" class="input" maxlength="80" placeholder="例如：幻乐会员 8 折" />
        </label>
        <label class="field">
          <span class="field-label">广告主</span>
          <input v-model="form.advertiser" class="input" maxlength="80" placeholder="例如：幻乐官方" />
        </label>
        <label class="field">
          <span class="field-label">观看时长（秒，最少 15）</span>
          <input v-model="form.durationSeconds" class="input" type="number" min="15" step="1" />
        </label>
        <div class="field full">
          <span class="field-label">素材图</span>
          <ImageUploadInput v-model="form.coverUrl" kind="admin-ad" hint="从本机选择广告素材图，jpg / png / webp / gif，≤ 5MB" />
        </div>
        <div class="field full">
          <span class="field-label">广告视频</span>
          <VideoUploadInput v-model="form.videoUrl" kind="admin-ad" hint="从本机选择广告视频（MP4 / WebM / MOV，≤ 200MB）；播放页优先播放视频，未上传则展示素材图" />
        </div>
        <label class="field full">
          <span class="field-label">点击跳转地址</span>
          <input v-model="form.linkUrl" class="input" maxlength="255" placeholder="https://…（选填）" />
        </label>
        <label class="field">
          <span class="field-label">权重（越大越容易被选中）</span>
          <input v-model="form.weight" class="input" type="number" min="1" step="1" />
        </label>
        <label class="field">
          <span class="field-label">广告类型</span>
          <select v-model="form.adType" class="input">
            <option value="REWARD">激励视频</option>
            <option value="BANNER">Banner</option>
            <option value="SPLASH">开屏</option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">投放预算（星币，0=不限）</span>
          <input v-model="form.budgetCoin" class="input" type="number" min="0" step="100" />
        </label>
        <label class="field">
          <span class="field-label">投放开始时间</span>
          <input v-model="form.startTime" class="input" type="datetime-local" />
        </label>
        <label class="field">
          <span class="field-label">投放结束时间</span>
          <input v-model="form.endTime" class="input" type="datetime-local" />
        </label>
        <label class="field">
          <span class="field-label">状态</span>
          <select v-model="form.status" class="input">
            <option value="ENABLED">投放中</option>
            <option value="DISABLED">已停用</option>
          </select>
        </label>
      </div>
      <p v-if="formError" class="form-error">{{ formError }}</p>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="form.open = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="form.saving" @click="save">
          {{ form.saving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <ConfirmDialog
      :model-value="!!removeTarget"
      title="删除广告"
      :message="removeTarget ? `确定删除广告「${removeTarget.title}」吗？删除后不再投放，不可恢复。` : ''"
      confirm-text="删除"
      danger
      :loading="removing"
      @update:model-value="(v) => { if (!v) removeTarget = null }"
      @confirm="confirmRemove"
    />
  </div>
</template>

<style scoped>
.admin-ads {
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

.head-actions {
  display: flex;
  align-items: center;
  gap: 10px;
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
  max-width: 720px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-dim);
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

.ad-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ad-thumb {
  width: 44px;
  height: 32px;
  border-radius: 6px;
  object-fit: cover;
  flex-shrink: 0;
}

.ad-thumb.empty {
  display: grid;
  place-items: center;
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.05);
}

.status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  color: #a7f3d0;
  background: rgba(16, 185, 129, 0.14);
  white-space: nowrap;
}

.status.muted {
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.06);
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

.form-error {
  margin-top: 12px;
  font-size: 12.5px;
  color: #ff9aa8;
}

.placeholder {
  padding: 40px;
  text-align: center;
  color: var(--text-dim);
}

@media (max-width: 720px) {
  .admin-ads {
    padding-left: 16px;
    padding-right: 16px;
  }

  .sm-hide {
    display: none;
  }

  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .ops-group {
    flex-direction: column;
    align-items: flex-end;
    gap: 4px;
  }
}
</style>
