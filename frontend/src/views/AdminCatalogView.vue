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
const pager = reactive({ page: 1, size: 10, total: 0, pages: 0 })
const filters = reactive({ keyword: '', reviewStatus: '', publishStatus: '' })

const categories = ref([])
const tags = ref([])
const singers = ref([])
const albums = ref([])

const busyId = ref(null)
const rejectTarget = ref(null)
const rejectReason = ref('')
/* 冻结歌曲（SRS ADM-02） */
const freezeTarget = ref(null)
const freezeReason = ref('')
const confirmDelete = ref(null)

const editOpen = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({
  title: '',
  subtitle: '',
  artistId: null,
  albumId: null,
  categoryId: null,
  coverUrl: '',
  audioUrl: '',
  duration: 100,
  releaseDate: '',
  trackNo: 1,
  pinyin: '',
  initials: '',
  tagsText: '',
  lyric: '',
  songLevel: 0,
  priceCoin: 0
})

const auditOpen = ref(false)
const audits = ref([])
const auditTitle = ref('')
const aiAudits = ref([])

// 全局审核流水
const allAuditOpen = ref(false)
const allAudits = ref([])
const allAuditsLoading = ref(false)

// 索引重建
const rebuilding = ref(false)

const categoryName = ref('')
const categoryParentId = ref(null)

const reviewText = { DRAFT: '草稿', PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }
const publishText = { DRAFT: '未发布', PUBLISHED: '已发布', UNPUBLISHED: '已下架' }
const aiText = { SAFE: '通过', SUSPECT: '疑似', VIOLATION: '违规', SKIPPED: '已跳过' }

const pageTitle = computed(() => `曲库内容（共 ${pager.total} 首）`)

async function load() {
  loading.value = true
  try {
    const data = await adminCatalogApi.songs({
      page: pager.page,
      size: pager.size,
      keyword: filters.keyword || undefined,
      reviewStatus: filters.reviewStatus || undefined,
      publishStatus: filters.publishStatus || undefined
    })
    list.value = data?.records || []
    pager.total = data?.total || 0
    pager.pages = data?.pages || 0
  } catch (e) {
    toast.error(e.message || '曲库加载失败')
  } finally {
    loading.value = false
  }
}

async function loadMeta() {
  try {
    const [cats, tagList, singerList, albumList] = await Promise.all([
      adminCatalogApi.categories(),
      adminCatalogApi.tags(),
      adminCatalogApi.singers(),
      adminCatalogApi.albums()
    ])
    categories.value = cats || []
    tags.value = tagList || []
    singers.value = singerList || []
    albums.value = albumList || []
  } catch {
    /* 元数据加载失败不影响列表 */
  }
}

function search() {
  pager.page = 1
  load()
}

function resetFilters() {
  filters.keyword = ''
  filters.reviewStatus = ''
  filters.publishStatus = ''
  search()
}

function changePage(delta) {
  const next = pager.page + delta
  if (next < 1 || (pager.pages && next > pager.pages)) return
  pager.page = next
  load()
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    title: '',
    subtitle: '',
    artistId: null,
    albumId: null,
    categoryId: null,
    coverUrl: '',
    audioUrl: '',
    duration: 100,
    releaseDate: '',
    trackNo: 1,
    pinyin: '',
    initials: '',
    tagsText: '',
    lyric: '',
    songLevel: 0,
    priceCoin: 0
  })
  editOpen.value = true
}

async function openEdit(row) {
  editingId.value = row.id
  try {
    const detail = await adminCatalogApi.song(row.id)
    const song = detail?.song || {}
    Object.assign(form, {
      title: song.title || '',
      subtitle: song.subtitle || '',
      artistId: song.artistId || null,
      albumId: song.albumId || null,
      categoryId: song.categoryId || null,
      coverUrl: song.coverUrl || '',
      audioUrl: song.audioUrl || '',
      duration: song.duration ?? 100,
      releaseDate: song.releaseDate || '',
      trackNo: song.trackNo ?? 1,
      pinyin: song.pinyin || '',
      initials: song.initials || '',
      tagsText: (detail?.tags || []).join('，'),
      lyric: detail?.lyric || '',
      songLevel: Number(song.songLevel ?? (song.vipOnly ? 1 : 0)),
      priceCoin: Number(song.priceCoin || 0)
    })
    editOpen.value = true
  } catch (e) {
    toast.error(e.message || '歌曲详情加载失败')
  }
}

function parseTags() {
  return form.tagsText
    .split(/[,，\s]+/)
    .map((item) => item.trim())
    .filter(Boolean)
}

async function save() {
  if (!form.title.trim()) {
    toast.info('歌名不能为空')
    return
  }
  saving.value = true
  const payload = {
    title: form.title.trim(),
    subtitle: form.subtitle || null,
    artistId: form.artistId || null,
    albumId: form.albumId || null,
    categoryId: form.categoryId || null,
    coverUrl: form.coverUrl || null,
    audioUrl: form.audioUrl || null,
    duration: Number(form.duration) || 0,
    releaseDate: form.releaseDate || null,
    trackNo: Number(form.trackNo) || 1,
    pinyin: form.pinyin || null,
    initials: form.initials || null,
    tags: parseTags(),
    lyric: form.lyric,
    songLevel: Number(form.songLevel) || 0,
    priceCoin: Number(form.songLevel) === 3 ? Number(form.priceCoin) || 0 : 0
  }
  try {
    if (editingId.value) {
      await adminCatalogApi.updateSong(editingId.value, payload)
      toast.success('歌曲已更新（已发布内容会回到草稿重新审核）')
    } else {
      await adminCatalogApi.createSong(payload)
      toast.success('歌曲草稿已创建')
    }
    editOpen.value = false
    await load()
  } catch (e) {
    toast.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function act(row, action) {
  busyId.value = row.id
  try {
    if (action === 'submit') await adminCatalogApi.submit(row.id)
    if (action === 'approve') await adminCatalogApi.approve(row.id, '审核通过')
    if (action === 'publish') await adminCatalogApi.publish(row.id)
    if (action === 'unpublish') await adminCatalogApi.unpublish(row.id, '后台下架')
    if (action === 'unfreeze') {
      await adminCatalogApi.unfreeze(row.id)
      toast.success('歌曲已解冻')
    }
    await load()
  } catch (e) {
    toast.error(e.message || '操作失败')
  } finally {
    busyId.value = null
  }
}

/** 打开冻结弹窗 */
function openFreeze(row) {
  freezeTarget.value = row
  freezeReason.value = ''
}

/** 确认冻结：填原因并记录到审核流水 */
async function doFreeze() {
  if (!freezeReason.value.trim()) {
    toast.info('请填写冻结原因')
    return
  }
  busyId.value = freezeTarget.value.id
  try {
    await adminCatalogApi.freeze(freezeTarget.value.id, freezeReason.value.trim())
    toast.success('歌曲已冻结')
    freezeTarget.value = null
    await load()
  } catch (e) {
    toast.error(e.message || '冻结失败')
  } finally {
    busyId.value = null
  }
}

function openReject(row) {
  rejectTarget.value = row
  rejectReason.value = ''
}

async function doReject() {
  if (!rejectReason.value.trim()) {
    toast.info('请填写驳回理由')
    return
  }
  busyId.value = rejectTarget.value.id
  try {
    await adminCatalogApi.reject(rejectTarget.value.id, rejectReason.value.trim())
    toast.success('已驳回')
    rejectTarget.value = null
    await load()
  } catch (e) {
    toast.error(e.message || '驳回失败')
  } finally {
    busyId.value = null
  }
}

async function doDelete() {
  const row = confirmDelete.value
  if (!row) return
  try {
    await adminCatalogApi.deleteSong(row.id)
    toast.success('歌曲已删除')
    confirmDelete.value = null
    await load()
  } catch (e) {
    toast.error(e.message || '删除失败')
  }
}

async function openAudits(row) {
  auditTitle.value = row.title
  auditOpen.value = true
  audits.value = []
  aiAudits.value = []
  try {
    const [manual, ai] = await Promise.all([
      adminCatalogApi.audits(row.id),
      adminCatalogApi.aiAudits(row.id).catch(() => [])
    ])
    audits.value = manual || []
    aiAudits.value = ai || []
  } catch (e) {
    toast.error(e.message || '审核记录加载失败')
  }
}

async function addCategory() {
  if (!categoryName.value.trim()) return
  try {
    await adminCatalogApi.createCategory({
      name: categoryName.value.trim(),
      parentId: categoryParentId.value || null,
      sortNo: categories.value.length
    })
    categoryName.value = ''
    await loadMeta()
    toast.success('分类已创建')
  } catch (e) {
    toast.error(e.message || '创建分类失败')
  }
}

async function removeCategory(category) {
  try {
    await adminCatalogApi.deleteCategory(category.id)
    await loadMeta()
    toast.success('分类已删除')
  } catch (e) {
    toast.error(e.message || '删除失败（分类下还有子分类或歌曲时不允许删除）')
  }
}

// 全局审核流水
async function openAllAudits() {
  allAuditOpen.value = true
  allAuditsLoading.value = true
  allAudits.value = []
  try {
    const data = await adminCatalogApi.allAudits({ page: 1, size: 50 })
    allAudits.value = data?.records || []
  } catch (e) {
    toast.error(e.message || '审核流水加载失败')
  } finally {
    allAuditsLoading.value = false
  }
}

// 按 MySQL 现状重建 Redis 索引
async function rebuildIndex() {
  if (rebuilding.value) return
  rebuilding.value = true
  try {
    const r = await adminCatalogApi.rebuildIndex()
    toast.success(`索引已重建：同步 ${r?.synced ?? 0} 首、移除 ${r?.removed ?? 0} 首`)
  } catch (e) {
    toast.error(e.message || '索引重建失败')
  } finally {
    rebuilding.value = false
  }
}

// 分类树缩进显示
const sortedCategories = computed(() => {
  const byParent = new Map()
  for (const c of categories.value) {
    const key = c.parentId || 0
    if (!byParent.has(key)) byParent.set(key, [])
    byParent.get(key).push(c)
  }
  const out = []
  const walk = (parentId, depth) => {
    for (const c of byParent.get(parentId) || []) {
      out.push({ ...c, depth })
      walk(c.id, depth + 1)
    }
  }
  walk(0, 0)
  return out.length ? out : categories.value.map((c) => ({ ...c, depth: 0 }))
})

onMounted(async () => {
  await Promise.all([load(), loadMeta()])
})
</script>

<template>
  <div class="admin-catalog page">
    <AdminNav />

    <header class="head">
      <div>
        <h1>曲库内容</h1>
        <p class="faint">SVC-02：歌曲/专辑/歌词/标签/曲风分类/歌手资料维护，审核通过后才能发布，发布即同步到前台曲库。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost btn-sm" @click="openAllAudits">
          <AppIcon name="clock" :size="14" />
          审核流水
        </button>
        <button class="btn btn-ghost btn-sm" :disabled="rebuilding" @click="rebuildIndex">
          <AppIcon name="refresh" :size="14" />
          {{ rebuilding ? '重建中…' : '重建索引' }}
        </button>
        <button class="btn btn-primary btn-sm" @click="openCreate">
          <AppIcon name="music" :size="14" />
          新建歌曲
        </button>
      </div>
    </header>

    <div class="filters">
      <input v-model="filters.keyword" class="input" placeholder="按歌名 / 歌手 / 拼音搜索" @keyup.enter="search" />
      <select v-model="filters.reviewStatus" class="input">
        <option value="">全部审核状态</option>
        <option value="DRAFT">草稿</option>
        <option value="PENDING">待审核</option>
        <option value="APPROVED">已通过</option>
        <option value="REJECTED">已驳回</option>
      </select>
      <select v-model="filters.publishStatus" class="input">
        <option value="">全部发布状态</option>
        <option value="DRAFT">未发布</option>
        <option value="PUBLISHED">已发布</option>
        <option value="UNPUBLISHED">已下架</option>
      </select>
      <button class="btn btn-ghost btn-sm" @click="search">查询</button>
      <button class="btn btn-ghost btn-sm" @click="resetFilters">重置</button>
    </div>

    <div class="panel">
      <div class="panel-head">
        <h2>{{ pageTitle }}</h2>
        <span class="faint">第 {{ pager.page }} / {{ pager.pages || 1 }} 页</span>
      </div>

      <div v-if="loading" class="rows">
        <div v-for="i in 5" :key="i" class="skeleton row-skeleton" />
      </div>

      <div v-else-if="list.length" class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th>歌曲</th>
              <th>歌手 / 专辑</th>
              <th>曲风</th>
              <th>AI 审核</th>
              <th>审核</th>
              <th>发布</th>
              <th class="ops">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in list" :key="row.id">
              <td>
                <div class="song-title">
                  {{ row.title }}
                  <span v-if="row.vipOnly" class="badge vip">VIP</span>
                </div>
                <div class="faint small">ID {{ row.id }} · {{ row.duration }}s</div>
              </td>
              <td>
                <div>{{ row.artistName || '—' }}</div>
                <div class="faint small">{{ row.albumName || '—' }}</div>
              </td>
              <td>{{ row.genre || '—' }}</td>
              <td>
                <span
                  v-if="row.aiAuditLevel"
                  class="badge"
                  :class="'ai-' + String(row.aiAuditLevel).toLowerCase()"
                  :title="row.aiAuditReason || ''"
                >
                  {{ aiText[row.aiAuditLevel] || row.aiAuditLevel }}
                </span>
                <span v-else class="faint small">未审核</span>
              </td>
              <td><span class="badge" :class="'r-' + row.reviewStatus">{{ reviewText[row.reviewStatus] || row.reviewStatus }}</span></td>
              <td>
                <span class="badge" :class="'p-' + row.publishStatus">{{ publishText[row.publishStatus] || row.publishStatus }}</span>
                <span v-if="row.freezeStatus === 1" class="badge frozen" :title="row.freezeReason || ''">冻结</span>
              </td>
              <td class="ops">
                <button class="mini" @click="openEdit(row)">编辑</button>
                <button v-if="row.reviewStatus === 'DRAFT' || row.reviewStatus === 'REJECTED'" class="mini" :disabled="busyId === row.id" @click="act(row, 'submit')">提交审核</button>
                <button v-if="row.reviewStatus === 'PENDING'" class="mini" :disabled="busyId === row.id" @click="act(row, 'approve')">通过并发布</button>
                <button v-if="row.reviewStatus === 'PENDING'" class="mini danger" @click="openReject(row)">驳回</button>
                <button v-if="row.reviewStatus === 'APPROVED' && row.publishStatus !== 'PUBLISHED'" class="mini" :disabled="busyId === row.id" @click="act(row, 'publish')">发布</button>
                <button v-if="row.publishStatus === 'PUBLISHED'" class="mini" :disabled="busyId === row.id" @click="act(row, 'unpublish')">下架</button>
                <button v-if="row.freezeStatus !== 1" class="mini danger" :disabled="busyId === row.id" @click="openFreeze(row)">冻结</button>
                <button v-else class="mini" :disabled="busyId === row.id" @click="act(row, 'unfreeze')">解冻</button>
                <button class="mini" @click="openAudits(row)">记录</button>
                <button class="mini danger" @click="confirmDelete = row">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <EmptyState v-else icon="music" title="没有匹配的歌曲" description="换个筛选条件，或新建一首歌曲草稿。" />

      <div class="pager">
        <button class="btn btn-ghost btn-sm" :disabled="pager.page <= 1" @click="changePage(-1)">上一页</button>
        <button class="btn btn-ghost btn-sm" :disabled="!pager.pages || pager.page >= pager.pages" @click="changePage(1)">下一页</button>
      </div>
    </div>

    <section class="panel">
      <div class="panel-head">
        <h2>曲风分类</h2>
        <span class="faint">共 {{ categories.length }} 个 · 共 {{ tags.length }} 个标签</span>
      </div>
      <div class="cat-row">
        <input v-model="categoryName" class="input" placeholder="分类名，如 爵士 / 说唱现场" @keyup.enter="addCategory" />
        <select v-model="categoryParentId" class="input cat-parent">
          <option :value="null">作为一级分类</option>
          <option v-for="cat in categories" :key="cat.id" :value="cat.id">挂在「{{ cat.name }}」下</option>
        </select>
        <button class="btn btn-ghost btn-sm" @click="addCategory">新增分类</button>
      </div>
      <div class="cat-list">
        <span
          v-for="cat in sortedCategories"
          :key="cat.id"
          class="cat-chip"
          :style="{ marginLeft: (cat.depth || 0) * 16 + 'px' }"
        >
          <span v-if="cat.depth" class="faint">└</span>
          {{ cat.name }}
          <button class="chip-x" title="删除分类" @click="removeCategory(cat)">×</button>
        </span>
        <span v-if="!categories.length" class="faint">还没有分类</span>
      </div>
      <div class="tag-list">
        <span v-for="tag in tags" :key="tag" class="tag-chip">{{ tag }}</span>
        <span v-if="!tags.length" class="faint">还没有标签</span>
      </div>
    </section>

    <BaseModal v-model="editOpen" :title="editingId ? '编辑歌曲' : '新建歌曲草稿'" width="640px">
      <div class="form-grid">
        <label class="field">
          <span class="field-label">歌名 *</span>
          <input v-model="form.title" class="input" maxlength="120" />
        </label>
        <label class="field">
          <span class="field-label">副标题</span>
          <input v-model="form.subtitle" class="input" maxlength="120" />
        </label>
        <label class="field">
          <span class="field-label">歌手</span>
          <select v-model="form.artistId" class="input">
            <option :value="null">未选择</option>
            <option v-for="singer in singers" :key="singer.id" :value="singer.id">{{ singer.name }}</option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">专辑</span>
          <select v-model="form.albumId" class="input">
            <option :value="null">未选择</option>
            <option v-for="album in albums" :key="album.id" :value="album.id">{{ album.name }}</option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">曲风分类</span>
          <select v-model="form.categoryId" class="input">
            <option :value="null">未选择</option>
            <option v-for="cat in categories" :key="cat.id" :value="cat.id">{{ cat.name }}</option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">时长（秒）</span>
          <input v-model="form.duration" class="input" type="number" min="0" />
        </label>
        <label class="field">
          <span class="field-label">发行日期</span>
          <input v-model="form.releaseDate" class="input" type="date" />
        </label>
        <label class="field">
          <span class="field-label">专辑内序号</span>
          <input v-model="form.trackNo" class="input" type="number" min="1" />
        </label>
        <div class="field">
          <span class="field-label">封面</span>
          <ImageUploadInput v-model="form.coverUrl" kind="admin-cover" hint="从本机选择歌曲封面，≤ 5MB" />
        </div>
        <label class="field">
          <span class="field-label">音频地址</span>
          <input v-model="form.audioUrl" class="input" placeholder="/audio/preview-1.mp3" />
        </label>
        <label class="field">
          <span class="field-label">全拼（检索）</span>
          <input v-model="form.pinyin" class="input" />
        </label>
        <label class="field">
          <span class="field-label">首字母（检索）</span>
          <input v-model="form.initials" class="input" />
        </label>
        <label class="field span-2">
          <span class="field-label">标签（逗号分隔，最多 10 个）</span>
          <input v-model="form.tagsText" class="input" placeholder="如：电子，夜跑，City Pop" />
        </label>
        <label class="field span-2">
          <span class="field-label">歌词（LRC，可留空）</span>
          <textarea v-model="form.lyric" class="input" rows="6" />
        </label>
        <label class="field">
          <span class="field-label">收听级别</span>
          <select v-model.number="form.songLevel" class="input">
            <option :value="0">免费</option>
            <option :value="1">会员（VIP 专属）</option>
            <option :value="2">超级会员</option>
            <option :value="3">收费单曲</option>
          </select>
        </label>
        <label v-if="Number(form.songLevel) === 3" class="field">
          <span class="field-label">价格（星币）*</span>
          <input v-model.number="form.priceCoin" class="input" type="number" min="1" step="1" />
        </label>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="editOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
      </template>
    </BaseModal>

    <BaseModal v-model="auditOpen" :title="`审核记录 · ${auditTitle}`" width="560px">
      <div v-if="aiAudits.length" class="ai-audit-block">
        <h3 class="ai-audit-title">AI 自动审核（提交审核时生成）</h3>
        <div class="audit-list">
          <div v-for="item in aiAudits" :key="'ai-' + item.id" class="audit-item">
            <div class="audit-top">
              <span class="badge" :class="'ai-' + String(item.level).toLowerCase()">{{ aiText[item.level] || item.level }}</span>
              <span class="faint small">
                {{ item.createTime }} · {{ item.source || '—' }} · {{ item.model || '—' }}
              </span>
            </div>
            <div class="audit-body">
              <span v-if="item.reason" class="audit-remark">{{ item.reason }}</span>
              <span v-if="item.hitWord" class="small faint">命中词：{{ item.hitWord }}</span>
              <span v-if="item.latencyMs" class="small faint">耗时 {{ item.latencyMs }}ms</span>
              <details v-if="item.transcript" class="ai-transcript">
                <summary>语音识别文本</summary>
                <p>{{ item.transcript }}</p>
              </details>
            </div>
          </div>
        </div>
      </div>
      <div v-if="audits.length" class="audit-list">
        <div v-for="item in audits" :key="item.id" class="audit-item">
          <div class="audit-top">
            <span class="badge">{{ item.action }}</span>
            <span class="faint small">{{ item.createTime }}</span>
          </div>
          <div class="audit-body">
            <span v-if="item.fromReviewStatus || item.toReviewStatus" class="small">
              审核：{{ item.fromReviewStatus || '—' }} → {{ item.toReviewStatus || '—' }}
            </span>
            <span v-if="item.fromPublishStatus || item.toPublishStatus" class="small">
              发布：{{ item.fromPublishStatus || '—' }} → {{ item.toPublishStatus || '—' }}
            </span>
            <span class="small faint">操作人：{{ item.operatorName || '—' }}</span>
            <span v-if="item.remark" class="audit-remark">{{ item.remark }}</span>
          </div>
        </div>
      </div>
      <EmptyState v-else-if="!aiAudits.length" icon="clock" title="暂无记录" description="审核、发布、下架都会留下记录。" />
    </BaseModal>

    <BaseModal v-model="allAuditOpen" title="最近审核流水（50 条）" width="640px">
      <div v-if="allAuditsLoading" class="rows">
        <div v-for="i in 4" :key="i" class="skeleton row-skeleton" />
      </div>
      <div v-else-if="allAudits.length" class="audit-list">
        <div v-for="item in allAudits" :key="item.id" class="audit-item">
          <div class="audit-top">
            <span class="badge">{{ item.action }}</span>
            <span class="faint small">歌曲 #{{ item.songId }} · {{ item.createTime }}</span>
          </div>
          <div class="audit-body">
            <span v-if="item.fromReviewStatus || item.toReviewStatus" class="small">
              审核：{{ item.fromReviewStatus || '—' }} → {{ item.toReviewStatus || '—' }}
            </span>
            <span v-if="item.fromPublishStatus || item.toPublishStatus" class="small">
              发布：{{ item.fromPublishStatus || '—' }} → {{ item.toPublishStatus || '—' }}
            </span>
            <span class="small faint">操作人：{{ item.operatorName || '—' }}</span>
            <span v-if="item.remark" class="audit-remark">{{ item.remark }}</span>
          </div>
        </div>
      </div>
      <EmptyState v-else icon="clock" title="还没有审核记录" description="任何提交、审核、发布、下架都会记录在这里。" />
    </BaseModal>

    <BaseModal :model-value="Boolean(rejectTarget)" title="驳回歌曲" width="440px" @update:model-value="rejectTarget = null">
      <label class="field">
        <span class="field-label">驳回理由 *</span>
        <textarea v-model="rejectReason" class="input" rows="3" maxlength="200" />
      </label>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="rejectTarget = null">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="busyId === rejectTarget?.id" @click="doReject">确认驳回</button>
      </template>
    </BaseModal>

    <BaseModal :model-value="Boolean(freezeTarget)" title="冻结歌曲" width="440px" @update:model-value="freezeTarget = null">
      <label class="field">
        <span class="field-label">冻结原因 *</span>
        <textarea v-model="freezeReason" class="input" rows="3" maxlength="200" placeholder="例如：版权存疑、内容违规" />
      </label>
      <p class="faint small">冻结后歌曲会立即从曲库、搜索与播放中移除，并写入审核流水；可随时解冻。</p>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="freezeTarget = null">取消</button>
        <button class="btn btn-ghost btn-sm" :disabled="busyId === freezeTarget?.id" @click="doFreeze">确认冻结</button>
      </template>
    </BaseModal>

    <ConfirmDialog
      :model-value="Boolean(confirmDelete)"
      title="删除歌曲"
      :message="`确定删除「${confirmDelete?.title || ''}」吗？已发布的歌曲会同时从 Redis 曲库移除。`"
      confirm-text="删除"
      danger
      @update:model-value="confirmDelete = null"
      @confirm="doDelete"
      @cancel="confirmDelete = null"
    />
  </div>
</template>

<style scoped>
.admin-catalog {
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

.head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.cat-parent {
  max-width: 210px;
}

.switch-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
  color: var(--text-dim);
  cursor: pointer;
}

.switch-row input {
  width: 16px;
  height: 16px;
  accent-color: #a78bfa;
}

.badge.vip {
  color: #ffd166;
  border-color: rgba(255, 209, 102, 0.45);
  margin-left: 6px;
}

.filters {
  display: grid;
  grid-template-columns: minmax(180px, 1.4fr) 160px 160px auto auto;
  gap: 10px;
  align-items: center;
}

.panel {
  border: 1px solid var(--line);
  border-radius: 16px;
  background: var(--surface);
  padding: 16px;
}

.panel-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 12px;
}

.panel-head h2 {
  font-size: 15px;
  font-weight: 700;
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
  min-width: 760px;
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
  vertical-align: top;
}

.song-title {
  font-weight: 600;
}

.small {
  font-size: 11.5px;
}

.ops {
  white-space: nowrap;
  text-align: right;
}

.badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--line);
  white-space: nowrap;
}

.badge.frozen {
  margin-left: 4px;
  color: #fca5a5;
  border-color: rgba(248, 113, 113, 0.4);
  background: rgba(248, 113, 113, 0.12);
}

.r-DRAFT,
.p-DRAFT {
  color: #c9c9d4;
}

.r-PENDING {
  color: #f0b34a;
  border-color: rgba(240, 179, 74, 0.4);
}

.r-APPROVED,
.p-PUBLISHED {
  color: #58d68d;
  border-color: rgba(88, 214, 141, 0.4);
}

.r-REJECTED {
  color: #ff6b81;
  border-color: rgba(255, 107, 129, 0.4);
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

.pager {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}

.cat-row {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}

.cat-list,
.tag-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.cat-chip,
.tag-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 99px;
  border: 1px solid var(--line);
  font-size: 12px;
}

.tag-chip {
  color: var(--text-dim);
}

.chip-x {
  border: none;
  background: transparent;
  color: var(--text-dim);
  cursor: pointer;
  font-size: 14px;
  line-height: 1;
}

.chip-x:hover {
  color: #ff6b81;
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

.audit-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.audit-item {
  border: 1px solid var(--line-soft);
  border-radius: 12px;
  padding: 10px 12px;
}

.audit-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.audit-body {
  display: flex;
  flex-direction: column;
  gap: 3px;
  color: var(--text-dim);
}

.audit-remark {
  font-size: 12.5px;
  color: var(--text);
}

/* AI 自动审核：列表徽标 + 记录弹窗 */
.badge.ai-safe {
  color: #04121a;
  background: var(--green);
}

.badge.ai-suspect {
  color: #1f1503;
  background: #fbbf24;
}

.badge.ai-violation {
  color: #1a0505;
  background: #f87171;
}

.badge.ai-skipped {
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.12);
}

.ai-audit-block {
  margin-bottom: 16px;
}

.ai-audit-title {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--text-dim);
  font-weight: 600;
}

.ai-transcript {
  width: 100%;
  font-size: 12px;
  color: var(--text-faint);
}

.ai-transcript summary {
  cursor: pointer;
}

.ai-transcript p {
  margin: 6px 0 0;
  padding: 8px 10px;
  border-radius: 8px;
  background: rgba(0, 0, 0, 0.25);
  white-space: pre-wrap;
  line-height: 1.6;
}

@media (max-width: 860px) {
  .filters {
    grid-template-columns: 1fr 1fr;
  }

  .form-grid {
    grid-template-columns: 1fr;
  }

  .span-2 {
    grid-column: span 1;
  }
}
</style>
