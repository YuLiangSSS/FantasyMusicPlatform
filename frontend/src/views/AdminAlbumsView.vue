<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { adminCatalogApi } from '@/api/adminCatalog'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import BaseModal from '@/components/BaseModal.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import EmptyState from '@/components/EmptyState.vue'
import ImageUploadInput from '@/components/ImageUploadInput.vue'

const toast = useToastStore()

const loading = ref(false)
const list = ref([])
const singers = ref([])
const keyword = ref('')

const editOpen = ref(false)
const editingId = ref(null)
const saving = ref(false)
const confirmDelete = ref(null)
const busyId = ref(null)

const form = reactive({
  name: '',
  artistId: null,
  coverUrl: '',
  releaseDate: '',
  description: '',
  publishStatus: 'DRAFT'
})

const publishText = { DRAFT: '草稿', PUBLISHED: '已上架', UNPUBLISHED: '已下架' }

const totalText = computed(() => `共 ${list.value.length} 张专辑`)

async function load() {
  loading.value = true
  try {
    list.value = (await adminCatalogApi.albums(keyword.value.trim())) || []
  } catch (e) {
    toast.error(e.message || '专辑列表加载失败')
  } finally {
    loading.value = false
  }
}

async function loadSingers() {
  try {
    singers.value = (await adminCatalogApi.singers()) || []
  } catch {
    singers.value = []
  }
}

function singerName(id) {
  const hit = singers.value.find((s) => s.id === id)
  return hit ? hit.name : '—'
}

function openCreate() {
  editingId.value = null
  Object.assign(form, { name: '', artistId: null, coverUrl: '', releaseDate: '', description: '', publishStatus: 'DRAFT' })
  editOpen.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name || '',
    artistId: row.artistId || null,
    coverUrl: row.coverUrl || '',
    releaseDate: row.releaseDate || '',
    description: row.description || '',
    publishStatus: row.publishStatus || 'DRAFT'
  })
  editOpen.value = true
}

async function save() {
  if (!form.name.trim()) {
    toast.info('专辑名不能为空')
    return
  }
  saving.value = true
  const payload = {
    name: form.name.trim(),
    artistId: form.artistId || null,
    coverUrl: form.coverUrl || null,
    releaseDate: form.releaseDate || null,
    description: form.description || null,
    publishStatus: form.publishStatus
  }
  try {
    if (editingId.value) {
      await adminCatalogApi.updateAlbum(editingId.value, payload)
      toast.success('专辑已更新')
    } else {
      await adminCatalogApi.createAlbum(payload)
      toast.success('专辑已创建')
    }
    editOpen.value = false
    await load()
  } catch (e) {
    toast.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function togglePublish(row) {
  busyId.value = row.id
  try {
    if (row.publishStatus === 'PUBLISHED') {
      await adminCatalogApi.unpublishAlbum(row.id)
      toast.info('专辑已下架')
    } else {
      await adminCatalogApi.publishAlbum(row.id)
      toast.success('专辑已上架')
    }
    await load()
  } catch (e) {
    toast.error(e.message || '操作失败')
  } finally {
    busyId.value = null
  }
}

async function doDelete() {
  const row = confirmDelete.value
  if (!row) return
  try {
    await adminCatalogApi.deleteAlbum(row.id)
    toast.success('专辑已删除')
    confirmDelete.value = null
    await load()
  } catch (e) {
    toast.error(e.message || '删除失败（专辑下还有歌曲时不允许删除）')
  }
}

onMounted(async () => {
  await Promise.all([load(), loadSingers()])
})
</script>

<template>
  <div class="admin-albums page">
    <AdminNav />

    <header class="head">
      <div>
        <h1>专辑管理</h1>
        <p class="faint">SVC-02：专辑资料维护与独立上下架（上下架只影响专辑状态，旗下歌曲按各自发布状态管理）。</p>
      </div>
      <button class="btn btn-primary btn-sm" @click="openCreate">
        <AppIcon name="disc" :size="14" />
        新建专辑
      </button>
    </header>

    <div class="filters">
      <input v-model="keyword" class="input" placeholder="按专辑名搜索" @keyup.enter="load" />
      <button class="btn btn-ghost btn-sm" @click="load">查询</button>
      <span class="faint">{{ totalText }}</span>
    </div>

    <section class="panel">
      <div v-if="loading" class="rows">
        <div v-for="i in 5" :key="i" class="skeleton row-skeleton" />
      </div>

      <div v-else-if="list.length" class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th>专辑</th>
              <th>歌手</th>
              <th>发行日期</th>
              <th>状态</th>
              <th class="ops">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in list" :key="row.id">
              <td>
                <div class="album-cell">
                  <img v-if="row.coverUrl" :src="row.coverUrl" :alt="row.name" class="album-cover" />
                  <div v-else class="album-cover album-cover-fallback">{{ (row.name || '?').slice(0, 1) }}</div>
                  <div>
                    <div class="album-name">{{ row.name }}</div>
                    <div class="faint small">ID {{ row.id }}</div>
                  </div>
                </div>
              </td>
              <td>{{ singerName(row.artistId) }}</td>
              <td>{{ row.releaseDate || '—' }}</td>
              <td>
                <span class="badge" :class="'p-' + row.publishStatus">
                  {{ publishText[row.publishStatus] || row.publishStatus }}
                </span>
              </td>
              <td class="ops">
                <button class="mini" @click="openEdit(row)">编辑</button>
                <button class="mini" :disabled="busyId === row.id" @click="togglePublish(row)">
                  {{ row.publishStatus === 'PUBLISHED' ? '下架' : '上架' }}
                </button>
                <button class="mini danger" @click="confirmDelete = row">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <EmptyState v-else icon="disc" title="还没有专辑" description="新建一张专辑，然后在曲库里把歌曲挂到它下面。" />
    </section>

    <BaseModal v-model="editOpen" :title="editingId ? '编辑专辑' : '新建专辑'" width="560px">
      <div class="form-grid">
        <label class="field span-2">
          <span class="field-label">专辑名 *</span>
          <input v-model="form.name" class="input" maxlength="120" />
        </label>
        <label class="field">
          <span class="field-label">歌手</span>
          <select v-model="form.artistId" class="input">
            <option :value="null">未选择</option>
            <option v-for="singer in singers" :key="singer.id" :value="singer.id">{{ singer.name }}</option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">发行日期</span>
          <input v-model="form.releaseDate" class="input" type="date" />
        </label>
        <div class="field span-2">
          <span class="field-label">封面</span>
          <ImageUploadInput v-model="form.coverUrl" kind="admin-cover" hint="从本机选择专辑封面，jpg / png / webp / gif，≤ 5MB" />
        </div>
        <label class="field">
          <span class="field-label">状态</span>
          <select v-model="form.publishStatus" class="input">
            <option value="DRAFT">草稿</option>
            <option value="PUBLISHED">已上架</option>
            <option value="UNPUBLISHED">已下架</option>
          </select>
        </label>
        <label class="field span-2">
          <span class="field-label">简介</span>
          <textarea v-model="form.description" class="input" rows="3" maxlength="500" />
        </label>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="editOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
      </template>
    </BaseModal>

    <ConfirmDialog
      :model-value="Boolean(confirmDelete)"
      title="删除专辑"
      :message="`确定删除「${confirmDelete?.name || ''}」吗？专辑下还有歌曲时不允许删除。`"
      confirm-text="删除"
      danger
      @update:model-value="confirmDelete = null"
      @confirm="doDelete"
      @cancel="confirmDelete = null"
    />
  </div>
</template>

<style scoped>
.admin-albums {
  display: flex;
  flex-direction: column;
  gap: 18px;
  max-width: 1180px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.head h1 {
  font-size: 24px;
  font-weight: 800;
  margin-bottom: 6px;
}

.filters {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.panel {
  border: 1px solid var(--line);
  border-radius: 16px;
  background: var(--surface);
  padding: 16px;
}

.rows {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.table-wrap {
  overflow-x: auto;
}

.table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  min-width: 700px;
}

.table th {
  text-align: left;
  font-weight: 600;
  color: var(--text-dim);
  font-size: 12px;
  padding: 8px 10px;
  border-bottom: 1px solid var(--line);
  white-space: nowrap;
}

.table td {
  padding: 10px;
  border-bottom: 1px solid var(--line-soft);
  vertical-align: middle;
}

.album-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.album-cover {
  width: 40px;
  height: 40px;
  border-radius: 8px;
  object-fit: cover;
  flex-shrink: 0;
}

.album-cover-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--accent-gradient);
  color: #fff;
  font-weight: 700;
}

.album-name {
  font-weight: 600;
}

.small {
  font-size: 11.5px;
}

.ops {
  text-align: right;
  white-space: nowrap;
}

.badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--line);
}

.p-DRAFT {
  color: #c9c9d4;
}

.p-PUBLISHED {
  color: #58d68d;
  border-color: rgba(88, 214, 141, 0.4);
}

.p-UNPUBLISHED {
  color: #a0a0b0;
}

.mini {
  border: 1px solid var(--line);
  background: transparent;
  color: var(--text);
  border-radius: 8px;
  padding: 4px 9px;
  font-size: 12px;
  cursor: pointer;
  margin-left: 4px;
}

.mini:hover:not(:disabled) {
  border-color: var(--accent);
  color: var(--accent);
}

.mini.danger:hover {
  border-color: #ff6b81;
  color: #ff6b81;
}

.mini:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 14px;
}

.span-2 {
  grid-column: span 2;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field-label {
  font-size: 12px;
  color: var(--text-dim);
}

@media (max-width: 860px) {
  .form-grid {
    grid-template-columns: 1fr;
  }

  .span-2 {
    grid-column: span 1;
  }
}
</style>
