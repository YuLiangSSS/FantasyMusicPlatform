<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { adminCatalogApi } from '@/api/adminCatalog'
import { useToastStore } from '@/stores/toast'
import AdminNav from '@/components/AdminNav.vue'
import AppIcon from '@/components/AppIcon.vue'
import BaseModal from '@/components/BaseModal.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import EmptyState from '@/components/EmptyState.vue'
import ImageUploadInput from '@/components/ImageUploadInput.vue'

const toast = useToastStore()

const keyword = ref('')
const list = ref([])
const loading = ref(false)

/** 新增 / 编辑弹窗 */
const form = reactive({
  open: false,
  saving: false,
  id: null,
  name: '',
  region: '',
  genre: '',
  bio: '',
  avatarUrl: '',
  coverUrl: '',
  pinyin: '',
  initials: '',
  status: 'ENABLED'
})
const formError = ref('')

/** 删除确认 */
const removeTarget = ref(null)
const removing = ref(false)

const isEdit = computed(() => form.id !== null)

async function load() {
  loading.value = true
  try {
    list.value = (await adminCatalogApi.singers(keyword.value.trim())) || []
  } catch (e) {
    toast.error(e.message || '歌手列表加载失败')
  } finally {
    loading.value = false
  }
}

function resetForm() {
  form.id = null
  form.name = ''
  form.region = ''
  form.genre = ''
  form.bio = ''
  form.avatarUrl = ''
  form.coverUrl = ''
  form.pinyin = ''
  form.initials = ''
  form.status = 'ENABLED'
  formError.value = ''
}

function openCreate() {
  resetForm()
  form.open = true
}

function openEdit(singer) {
  resetForm()
  form.id = singer.id
  form.name = singer.name || ''
  form.region = singer.region || ''
  form.genre = singer.genre || ''
  form.bio = singer.bio || ''
  form.avatarUrl = singer.avatarUrl || ''
  form.coverUrl = singer.coverUrl || ''
  form.pinyin = singer.pinyin || ''
  form.initials = singer.initials || ''
  form.status = singer.status || 'ENABLED'
  form.open = true
}

async function save() {
  formError.value = ''
  const name = form.name.trim()
  if (!name) {
    formError.value = '请填写歌手名'
    return
  }
  if (name.length > 32) {
    formError.value = '歌手名最多 32 个字符'
    return
  }
  form.saving = true
  try {
    const payload = {
      name,
      region: form.region.trim() || null,
      genre: form.genre.trim() || null,
      bio: form.bio.trim() || null,
      avatarUrl: form.avatarUrl.trim() || null,
      coverUrl: form.coverUrl.trim() || null,
      pinyin: form.pinyin.trim() || null,
      initials: form.initials.trim() || null,
      status: form.status
    }
    if (isEdit.value) await adminCatalogApi.updateSinger(form.id, payload)
    else await adminCatalogApi.createSinger(payload)
    toast.success(isEdit.value ? '歌手资料已更新，前台同步生效' : '歌手已创建')
    form.open = false
    await load()
  } catch (e) {
    formError.value = e.message || '保存失败'
  } finally {
    form.saving = false
  }
}

async function confirmRemove() {
  if (!removeTarget.value) return
  removing.value = true
  try {
    await adminCatalogApi.deleteSinger(removeTarget.value.id)
    toast.success('歌手已删除')
    removeTarget.value = null
    await load()
  } catch (e) {
    toast.error(e.message || '删除失败')
  } finally {
    removing.value = false
  }
}

function statusText(status) {
  return status === 'DISABLED' ? '已停用' : '正常'
}

onMounted(load)
</script>

<template>
  <div class="admin-singers page">
    <AdminNav />

    <header class="head">
      <div>
        <h1>歌手内容</h1>
        <p class="faint">
          SVC-02：维护歌手扩展资料（艺名 / 地区 / 曲风 / 简介 / 头像封面 / 状态）。保存后自动同步 Redis，
          前台「音乐人」页立即生效；删除前需先转移或删除该歌手名下歌曲。
        </p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost btn-sm" :disabled="loading" @click="load">
          <AppIcon name="refresh" :size="14" />
          刷新
        </button>
        <button class="btn btn-primary btn-sm" @click="openCreate">
          <AppIcon name="plus" :size="14" />
          新建歌手
        </button>
      </div>
    </header>

    <div class="filters">
      <input
        v-model="keyword"
        class="input"
        placeholder="按歌手名搜索"
        @keyup.enter="load"
      />
      <button class="btn btn-ghost btn-sm" @click="load">搜索</button>
      <span class="faint count">共 {{ list.length }} 位歌手</span>
    </div>

    <div class="table-wrap glass">
      <table class="table">
        <thead>
          <tr>
            <th>歌手</th>
            <th>地区</th>
            <th>曲风</th>
            <th class="num">粉丝</th>
            <th class="num">歌曲</th>
            <th class="num">专辑</th>
            <th>状态</th>
            <th class="ops">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="singer in list" :key="singer.id">
            <td>
              <div class="singer-cell">
                <span class="avatar">
                  <img v-if="singer.avatarUrl" :src="singer.avatarUrl" :alt="singer.name" />
                  <span v-else>{{ (singer.name || '?').slice(0, 1) }}</span>
                </span>
                <div class="singer-meta">
                  <strong>{{ singer.name }}</strong>
                  <em>{{ singer.bio || '暂无简介' }}</em>
                </div>
              </div>
            </td>
            <td>{{ singer.region || '—' }}</td>
            <td>{{ singer.genre || '—' }}</td>
            <td class="num">{{ singer.followerCount || 0 }}</td>
            <td class="num">{{ singer.songCount || 0 }}</td>
            <td class="num">{{ singer.albumCount || 0 }}</td>
            <td>
              <span class="status" :class="{ off: singer.status === 'DISABLED' }">{{ statusText(singer.status) }}</span>
            </td>
            <td class="ops">
              <button class="btn btn-ghost btn-xs" @click="openEdit(singer)">
                <AppIcon name="edit" :size="13" />
                编辑
              </button>
              <button class="btn btn-ghost btn-xs danger" @click="removeTarget = singer">
                <AppIcon name="trash" :size="13" />
                删除
              </button>
            </td>
          </tr>
        </tbody>
      </table>

      <p v-if="loading" class="placeholder">加载中…</p>
      <EmptyState v-else-if="!list.length" icon="star" title="还没有歌手" description="点击右上角「新建歌手」添加第一位音乐人" />
    </div>

    <BaseModal
      v-model="form.open"
      :title="isEdit ? '编辑歌手资料' : '新建歌手'"
      subtitle="保存后会自动同步到前台「音乐人」页面"
      width="620px"
    >
      <div class="form-grid">
        <div class="field">
          <label class="field-label">歌手名 *</label>
          <input v-model="form.name" class="input" maxlength="32" placeholder="例如：星野川" />
        </div>
        <div class="field">
          <label class="field-label">地区</label>
          <input v-model="form.region" class="input" maxlength="32" placeholder="例如：中国 · 上海" />
        </div>
        <div class="field">
          <label class="field-label">曲风</label>
          <input v-model="form.genre" class="input" maxlength="32" placeholder="例如：电子 / 氛围" />
        </div>
        <div class="field">
          <label class="field-label">状态</label>
          <select v-model="form.status" class="input">
            <option value="ENABLED">正常</option>
            <option value="DISABLED">停用（前台不再展示）</option>
          </select>
        </div>
        <div class="field">
          <label class="field-label">头像</label>
          <ImageUploadInput v-model="form.avatarUrl" kind="admin-avatar" hint="从本机选择歌手头像，≤ 5MB" />
        </div>
        <div class="field">
          <label class="field-label">封面</label>
          <ImageUploadInput v-model="form.coverUrl" kind="admin-cover" hint="从本机选择歌手主页封面，≤ 5MB" />
        </div>
        <div class="field">
          <label class="field-label">拼音（搜索用）</label>
          <input v-model="form.pinyin" class="input" placeholder="如 xingyechuan" />
        </div>
        <div class="field">
          <label class="field-label">首字母</label>
          <input v-model="form.initials" class="input" placeholder="如 xyc" />
        </div>
        <div class="field full">
          <label class="field-label">简介</label>
          <textarea v-model="form.bio" class="input textarea" rows="4" maxlength="500" placeholder="歌手介绍，会显示在歌手主页" />
        </div>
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
      title="删除歌手"
      :message="removeTarget ? `确定删除歌手「${removeTarget.name}」吗？删除后前台不再展示，且不可恢复。` : ''"
      confirm-text="删除"
      danger
      :loading="removing"
      @update:model-value="(v) => { if (!v) removeTarget = null }"
      @confirm="confirmRemove"
    />
  </div>
</template>

<style scoped>
.admin-singers {
  max-width: 1240px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 20px;
}

.head h1 {
  font-size: 26px;
  margin-bottom: 8px;
}

.head p {
  max-width: 760px;
  font-size: 13px;
  line-height: 1.7;
}

.head-actions {
  display: flex;
  gap: 10px;
  flex-shrink: 0;
}

.filters {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.filters .input {
  max-width: 320px;
}

.count {
  margin-left: auto;
  font-size: 12px;
}

.table-wrap {
  border-radius: 18px;
  padding: 6px 10px 10px;
  overflow-x: auto;
}

.table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.table th,
.table td {
  padding: 12px 10px;
  text-align: left;
  border-bottom: 1px solid var(--line);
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

.num {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.ops {
  text-align: right;
  white-space: nowrap;
}

.singer-cell {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 200px;
}

.avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  overflow: hidden;
  display: grid;
  place-items: center;
  background: var(--accent-gradient);
  color: #0a0c16;
  font-weight: 700;
  flex-shrink: 0;
}

.avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.singer-meta {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.singer-meta strong {
  font-size: 13.5px;
}

.singer-meta em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status {
  display: inline-block;
  padding: 3px 9px;
  border-radius: 99px;
  font-size: 11.5px;
  color: #8ef0c4;
  background: rgba(80, 220, 160, 0.12);
}

.status.off {
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.07);
}

.btn-xs {
  padding: 5px 10px;
  font-size: 12px;
}

.btn-xs.danger {
  color: #ff9aa8;
}

.btn-xs.danger:hover {
  color: #ff7186;
}

.placeholder {
  padding: 30px;
  text-align: center;
  color: var(--text-dim);
  font-size: 13px;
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

.textarea {
  resize: vertical;
  min-height: 84px;
}

.form-error {
  margin-top: 12px;
  font-size: 12.5px;
  color: #ff9aa8;
}

@media (max-width: 760px) {
  .head {
    flex-direction: column;
  }

  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .filters .input {
    max-width: none;
  }
}
</style>
