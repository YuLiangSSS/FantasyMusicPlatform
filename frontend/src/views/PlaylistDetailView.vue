<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { libraryApi } from '@/api/library'
import { useLibraryStore } from '@/stores/library'
import { usePlayerStore } from '@/stores/player'
import { useToastStore } from '@/stores/toast'
import { formatCount, formatDate, initialOf } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import SongRow from '@/components/SongRow.vue'
import BaseModal from '@/components/BaseModal.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import EmptyState from '@/components/EmptyState.vue'
import ImageUploadInput from '@/components/ImageUploadInput.vue'

const route = useRoute()
const router = useRouter()
const library = useLibraryStore()
const player = usePlayerStore()
const toast = useToastStore()

const playlist = ref(null)
const songs = ref([])
const loading = ref(true)
const editOpen = ref(false)
const editForm = ref({ name: '', description: '', isPublic: true, coverUrl: '', tagsText: '' })
const saving = ref(false)
const confirmRemove = ref(null)
const confirmDelete = ref(false)
const deleting = ref(false)

/* PL-04 批量导入歌曲 */
const importOpen = ref(false)
const importText = ref('')
const importing = ref(false)

// SVC-04：歌单收藏 + 歌单内排序
const favorited = ref(false)
const favoriteCount = ref(0)
const favoriting = ref(false)
const sortMode = ref(false)
const sorting = ref(false)

const seed = computed(() => {
  const text = playlist.value?.name || '幻乐'
  let hash = 0
  for (let i = 0; i < text.length; i++) hash = (hash * 37 + text.charCodeAt(i)) % 360
  return hash
})

const playlistId = computed(() => Number(route.params.id))

async function load() {
  loading.value = true
  try {
    const [detail, list] = await Promise.all([
      libraryApi.playlistDetail(playlistId.value),
      libraryApi.playlistSongs(playlistId.value)
    ])
    playlist.value = detail
    songs.value = list || []
    favorited.value = Boolean(detail?.favorited)
    favoriteCount.value = Number(detail?.favoriteCount || 0)
  } catch (e) {
    toast.error(e.message || '歌单加载失败')
    router.replace('/library')
  } finally {
    loading.value = false
  }
}

function playAll(index = 0) {
  if (!songs.value.length) {
    toast.info('歌单还没有歌曲')
    return
  }
  player.playQueue(songs.value, index)
}

function playSong(song) {
  const index = songs.value.findIndex((item) => item.id === song.id)
  player.playQueue(songs.value, Math.max(index, 0))
}

function openEdit() {
  editForm.value = {
    name: playlist.value.name,
    description: playlist.value.description || '',
    isPublic: playlist.value.isPublic,
    coverUrl: playlist.value.coverUrl || '',
    tagsText: (playlist.value.tags || []).join(', ')
  }
  editOpen.value = true
}

/** 标签解析：逗号 / 顿号 / 回车分隔，最多 3 个 */
function parseTags(text) {
  return String(text || '')
    .split(/[,，、\n]/)
    .map((t) => t.trim())
    .filter(Boolean)
    .slice(0, 3)
}

async function saveEdit() {
  if (!editForm.value.name.trim()) {
    toast.info('歌单名称不能为空')
    return
  }
  saving.value = true
  try {
    playlist.value = await libraryApi.updatePlaylist(playlistId.value, {
      name: editForm.value.name.trim(),
      description: editForm.value.description.trim(),
      isPublic: editForm.value.isPublic,
      coverUrl: editForm.value.coverUrl || '',
      tags: parseTags(editForm.value.tagsText)
    })
    await library.loadPlaylists()
    toast.success('歌单已更新')
    editOpen.value = false
  } catch (e) {
    toast.error(e.message || '更新失败')
  } finally {
    saving.value = false
  }
}

/** 批量导入歌曲（PL-04）：逗号 / 换行分隔的歌曲 ID */
async function submitImport() {
  if (!importText.value.trim()) {
    toast.info('请输入要导入的歌曲 ID')
    return
  }
  importing.value = true
  try {
    const data = await libraryApi.importPlaylistSongs(playlistId.value, importText.value.trim())
    const added = data?.added || 0
    toast.success(added > 0 ? `已导入 ${added} 首歌曲` : '歌曲已在该歌单中')
    importOpen.value = false
    importText.value = ''
    await load()
  } catch (e) {
    toast.error(e.message || '导入失败')
  } finally {
    importing.value = false
  }
}

async function doRemove() {
  const song = confirmRemove.value
  if (!song) return
  try {
    await libraryApi.removeSong(playlistId.value, song.id)
    songs.value = songs.value.filter((item) => item.id !== song.id)
    if (playlist.value) {
      playlist.value.songCount = songs.value.length
    }
    await library.loadPlaylists()
    toast.success('已移出歌单')
  } catch (e) {
    toast.error(e.message || '移除失败')
  } finally {
    confirmRemove.value = null
  }
}

async function toggleFavoritePlaylist() {
  if (favoriting.value) return
  favoriting.value = true
  try {
    const state = await library.togglePlaylistFavorite(playlistId.value, favorited.value)
    favorited.value = Boolean(state?.favorited)
    favoriteCount.value = Number(state?.favoriteCount || 0)
  } catch (e) {
    toast.error(e.message || '收藏操作失败')
  } finally {
    favoriting.value = false
  }
}

/**
 * SVC-04 歌单内排序：先本地换位，再整单提交（后端要求提交歌单当前全部歌曲）。
 * 失败时回滚本地顺序，避免界面与服务端不一致。
 */
async function moveSong(index, delta) {
  const target = index + delta
  if (sorting.value || target < 0 || target >= songs.value.length) return
  const previous = songs.value
  const next = songs.value.slice()
  const [moved] = next.splice(index, 1)
  next.splice(target, 0, moved)
  songs.value = next
  sorting.value = true
  try {
    await libraryApi.reorderPlaylistSongs(playlistId.value, next.map((item) => item.id))
    toast.success('顺序已保存')
  } catch (e) {
    songs.value = previous
    toast.error(e.message || '排序保存失败')
  } finally {
    sorting.value = false
  }
}

async function doDelete() {
  deleting.value = true
  try {
    await libraryApi.deletePlaylist(playlistId.value)
    await library.loadPlaylists()
    toast.success('歌单已删除')
    router.replace('/library')
  } catch (e) {
    toast.error(e.message || '删除失败')
  } finally {
    deleting.value = false
    confirmDelete.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="playlist-page page">
    <div class="container">
      <div v-if="loading" class="detail-skeleton">
        <div class="skeleton cover-skeleton" />
        <div class="skeleton-line skeleton" />
        <div class="skeleton-line short skeleton" />
      </div>

      <template v-else-if="playlist">
        <header class="pl-head">
          <div class="pl-cover">
            <img v-if="playlist.coverUrl" :src="playlist.coverUrl" :alt="playlist.name" />
            <div v-else class="pl-cover-fallback" :style="{ '--seed': seed + 'deg' }">
              <span>{{ initialOf(playlist.name) }}</span>
              <i />
            </div>
            <span class="pl-cover-glow" />
          </div>

          <div class="pl-info">
            <p class="pl-eyebrow">PLAYLIST · 私人歌单</p>
            <h1>{{ playlist.name }}</h1>
            <p class="pl-desc">{{ playlist.description || '这个歌单还没有简介，去编辑一下让它更有故事吧。' }}</p>
            <div class="pl-meta">
              <span><AppIcon name="music" :size="13" /> {{ songs.length }} 首歌曲</span>
              <span>{{ favoriteCount }} 人收藏</span>
              <span><AppIcon name="clock" :size="13" /> 创建于 {{ formatDate(playlist.createTime) }}</span>
              <span class="pl-badge">{{ playlist.isPublic ? '公开' : '私密' }}</span>
            </div>
            <div class="pl-actions">
              <button class="btn btn-primary" @click="playAll(0)">
                <AppIcon name="play" :size="16" filled />
                播放全部
              </button>
              <button class="btn btn-ghost" :disabled="favoriting" @click="toggleFavoritePlaylist">
                {{ favorited ? '已收藏' : '收藏歌单' }}
              </button>
              <button class="btn btn-ghost" @click="sortMode = !sortMode">
                {{ sortMode ? '完成排序' : '调整顺序' }}
              </button>
              <button class="btn btn-ghost" @click="openEdit">
                <AppIcon name="edit" :size="15" />
                编辑
              </button>
              <button class="btn btn-ghost" @click="importOpen = true">
                <AppIcon name="upload" :size="15" />
                批量导入
              </button>
              <button class="btn btn-ghost danger" @click="confirmDelete = true">
                <AppIcon name="trash" :size="15" />
                删除
              </button>
            </div>
          </div>
        </header>

        <section class="pl-songs">
          <div class="pl-songs-head">
            <h2>歌曲列表</h2>
            <span class="faint">共 {{ songs.length }} 首</span>
          </div>

          <div v-if="songs.length">
            <!-- SVC-04 排序模式：不替换原列表，只在开启时展示可上移/下移的紧凑列表 -->
            <div v-if="sortMode" class="sort-list">
              <div v-for="(song, index) in songs" :key="song.id" class="sort-row">
                <span class="sort-index">{{ index + 1 }}</span>
                <span class="sort-title">{{ song.title }}</span>
                <span class="sort-artist faint">{{ song.artistName }}</span>
                <button class="sort-btn" :disabled="index === 0 || sorting" title="上移"
                        @click="moveSong(index, -1)">↑</button>
                <button class="sort-btn" :disabled="index === songs.length - 1 || sorting" title="下移"
                        @click="moveSong(index, 1)">↓</button>
              </div>
              <p class="sort-tip faint">每次调整都会立即保存；「完成排序」恢复普通列表。</p>
            </div>

            <div v-else class="song-list">
              <SongRow
                v-for="(song, index) in songs"
                :key="song.id"
                :song="song"
                :index="index"
                removable
                @play="playSong"
                @remove="confirmRemove = $event"
              />
            </div>
          </div>

          <EmptyState
            v-else
            icon="music"
            title="这个歌单还是空的"
            description="去首页或搜索页，把喜欢的歌通过「添加到歌单」放进来吧。"
          >
            <router-link to="/" class="btn btn-primary btn-sm">去发现音乐</router-link>
          </EmptyState>
        </section>
      </template>
    </div>

    <BaseModal v-model="editOpen" title="编辑歌单" width="440px">
      <div class="edit-form">
        <div class="field">
          <label class="field-label">歌单名称</label>
          <input v-model="editForm.name" class="input" maxlength="30" />
        </div>
        <div class="field">
          <label class="field-label">歌单简介</label>
          <textarea v-model="editForm.description" class="input" rows="3" maxlength="200" />
        </div>
        <div class="field">
          <label class="field-label">歌单封面</label>
          <ImageUploadInput v-model="editForm.coverUrl" kind="playlist" />
        </div>
        <div class="field">
          <label class="field-label">标签（最多 3 个，逗号或回车分隔）</label>
          <input v-model="editForm.tagsText" class="input" maxlength="60" placeholder="例如：深夜, 治愈, 星海" />
        </div>
        <label class="switch-row">
          <input v-model="editForm.isPublic" type="checkbox" />
          <span>公开歌单</span>
        </label>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="editOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="saving" @click="saveEdit">
          {{ saving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal v-model="importOpen" title="批量导入歌曲" width="440px">
      <div class="edit-form">
        <div class="field">
          <label class="field-label">歌曲 ID 列表</label>
          <textarea
            v-model="importText"
            class="input"
            rows="5"
            placeholder="输入逗号或换行分隔的歌曲 ID，例如：&#10;1001, 1002&#10;1003"
          />
        </div>
        <p class="import-tip">粘贴在曲库中的歌曲 ID，已存在的歌曲会自动跳过。</p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="importOpen = false">取消</button>
        <button class="btn btn-primary btn-sm" :disabled="importing" @click="submitImport">
          {{ importing ? '导入中…' : '开始导入' }}
        </button>
      </template>
    </BaseModal>

    <ConfirmDialog
      :model-value="Boolean(confirmRemove)"
      title="移出歌单"
      :message="`确定要把「${confirmRemove?.title || ''}」从歌单中移除吗？`"
      confirm-text="移出"
      danger
      @update:model-value="confirmRemove = null"
      @confirm="doRemove"
      @cancel="confirmRemove = null"
    />

    <ConfirmDialog
      v-model="confirmDelete"
      title="删除歌单"
      message="删除后歌单及其中的歌曲关联将一并清除，且无法恢复。确定要删除吗？"
      confirm-text="删除歌单"
      danger
      :loading="deleting"
      @confirm="doDelete"
    />
  </div>
</template>

<style scoped>
.detail-skeleton {
  padding-top: 30px;
}

.cover-skeleton {
  width: 240px;
  height: 240px;
  border-radius: 20px;
}

.skeleton-line {
  height: 20px;
  width: 320px;
  margin-top: 20px;
}

.skeleton-line.short {
  width: 200px;
}

.pl-head {
  display: flex;
  align-items: flex-end;
  gap: 40px;
  padding: 26px 0 40px;
}

.pl-cover {
  position: relative;
  width: 240px;
  height: 240px;
  border-radius: 22px;
  overflow: hidden;
  flex-shrink: 0;
  box-shadow: 0 40px 80px -40px rgba(0, 0, 0, 1), 0 0 0 1px rgba(255, 255, 255, 0.08);
}

.pl-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.pl-cover-fallback {
  width: 100%;
  height: 100%;
  display: grid;
  place-items: center;
  background:
    radial-gradient(circle at 30% 25%, rgba(255, 255, 255, 0.2), transparent 55%),
    linear-gradient(var(--seed), rgba(76, 60, 122, 0.9), rgba(20, 34, 56, 0.95));
}

.pl-cover-fallback span {
  font-size: 76px;
  font-weight: 800;
  color: rgba(255, 255, 255, 0.85);
}

.pl-cover-fallback i {
  position: absolute;
  width: 50%;
  height: 50%;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(167, 139, 250, 0.6), transparent 70%);
  filter: blur(20px);
}

.pl-cover-glow {
  position: absolute;
  inset: auto 0 -40% 0;
  height: 60%;
  background: radial-gradient(ellipse at 50% 100%, rgba(167, 139, 250, 0.45), transparent 70%);
  filter: blur(24px);
}

.pl-info {
  flex: 1;
  min-width: 0;
  padding-bottom: 4px;
}

.pl-eyebrow {
  font-size: 10.5px;
  letter-spacing: 0.3em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.pl-info h1 {
  margin-top: 14px;
  font-size: clamp(30px, 4vw, 46px);
  font-weight: 800;
  letter-spacing: -0.02em;
  line-height: 1.15;
}

.pl-desc {
  margin-top: 14px;
  font-size: 13.5px;
  color: var(--text-dim);
  line-height: 1.8;
  max-width: 620px;
}

.pl-meta {
  margin-top: 18px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 18px;
  font-size: 12px;
  color: var(--text-faint);
}

.pl-meta span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.pl-badge {
  padding: 3px 10px;
  border-radius: 99px;
  border: 1px solid var(--line);
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.08);
}

.pl-actions {
  margin-top: 26px;
  display: flex;
  gap: 12px;
}

.pl-actions .danger {
  color: #fca5a5;
}

.pl-songs {
  border-top: 1px solid var(--line);
  padding-top: 26px;
}

.pl-songs-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 14px;
  padding: 0 8px;
}

.pl-songs-head h2 {
  font-size: 18px;
  font-weight: 700;
}

.song-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

/* SVC-04 排序模式 */
.sort-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.sort-row {
  display: grid;
  grid-template-columns: 32px minmax(0, 1fr) minmax(0, 150px) 34px 34px;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line-soft);
  border-radius: 12px;
  background: var(--surface-soft);
}

.sort-index {
  font-size: 12px;
  color: var(--text-dim);
  text-align: center;
}

.sort-title {
  font-size: 13.5px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sort-artist {
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sort-btn {
  height: 28px;
  border-radius: 8px;
  border: 1px solid var(--line-soft);
  background: transparent;
  color: var(--text);
  cursor: pointer;
  font-size: 13px;
  line-height: 1;
}

.sort-btn:hover:not(:disabled) {
  border-color: var(--accent);
  color: var(--accent);
}

.sort-btn:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.sort-tip {
  margin-top: 6px;
  font-size: 12px;
}

@media (max-width: 860px) {
  .sort-row {
    grid-template-columns: 26px minmax(0, 1fr) 30px 30px;
  }

  .sort-artist {
    display: none;
  }
}

.edit-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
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

.import-tip {
  font-size: 11.5px;
  color: var(--text-faint);
  line-height: 1.6;
}

@media (max-width: 860px) {
  .pl-head {
    flex-direction: column;
    align-items: flex-start;
    gap: 24px;
  }

  .pl-cover {
    width: 180px;
    height: 180px;
  }
}
</style>
