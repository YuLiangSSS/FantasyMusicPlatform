<script setup>
import { computed, ref, watch } from 'vue'
import { useUiStore } from '@/stores/ui'
import { useLibraryStore } from '@/stores/library'
import { useToastStore } from '@/stores/toast'
import { initialOf } from '@/utils/format'
import AppIcon from './AppIcon.vue'
import BaseModal from './BaseModal.vue'

const ui = useUiStore()
const library = useLibraryStore()
const toast = useToastStore()

const open = computed({
  get: () => Boolean(ui.addSong),
  set: (value) => {
    if (!value) ui.closeAddToPlaylist()
  }
})

const creating = ref(false)
const newName = ref('')
const submitting = ref(false)

watch(
  () => ui.addSong,
  async (song) => {
    if (!song) return
    creating.value = false
    newName.value = ''
    if (!library.playlists.length) await library.loadPlaylists()
  }
)

async function pick(playlist) {
  if (submitting.value) return
  submitting.value = true
  try {
    const result = await library.addSongsToPlaylist(playlist.id, [ui.addSong.id])
    toast.success(result?.added ? `已添加到「${playlist.name}」` : '这首歌已经在歌单里了')
    ui.closeAddToPlaylist()
  } catch (e) {
    toast.error(e.message || '添加失败')
  } finally {
    submitting.value = false
  }
}

async function createAndAdd() {
  const name = newName.value.trim()
  if (!name) {
    toast.info('请输入歌单名称')
    return
  }
  submitting.value = true
  try {
    const playlist = await library.createPlaylist({ name, isPublic: true })
    await library.addSongsToPlaylist(playlist.id, [ui.addSong.id])
    toast.success('歌单已创建，歌曲已加入')
    ui.closeAddToPlaylist()
  } catch (e) {
    toast.error(e.message || '创建失败')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <BaseModal v-model="open" title="添加到歌单" :subtitle="ui.addSong?.title" width="420px">
    <div v-if="!creating" class="pl-list">
      <button
        v-for="playlist in library.playlists"
        :key="playlist.id"
        class="pl-row"
        :disabled="submitting"
        @click="pick(playlist)"
      >
        <span class="pl-thumb">
          <img v-if="playlist.coverUrl" :src="playlist.coverUrl" alt="" />
          <span v-else>{{ initialOf(playlist.name) }}</span>
        </span>
        <span class="pl-meta">
          <strong>{{ playlist.name }}</strong>
          <em>{{ playlist.songCount ?? 0 }} 首</em>
        </span>
        <AppIcon name="plus" :size="16" class="pl-add" />
      </button>

      <p v-if="!library.playlists.length" class="pl-empty">还没有歌单，创建一个吧</p>

      <button class="pl-create" @click="creating = true">
        <AppIcon name="plus" :size="16" /> 新建歌单
      </button>
    </div>

    <div v-else class="create-form">
      <input
        v-model="newName"
        class="input"
        maxlength="30"
        placeholder="给歌单起个名字，比如：深夜星海"
        @keyup.enter="createAndAdd"
      />
      <div class="create-actions">
        <button class="btn btn-ghost btn-sm" @click="creating = false">返回</button>
        <button class="btn btn-primary btn-sm" :disabled="submitting" @click="createAndAdd">
          {{ submitting ? '创建中…' : '创建并添加' }}
        </button>
      </div>
    </div>
  </BaseModal>
</template>

<style scoped>
.pl-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 46vh;
  overflow-y: auto;
  margin: -6px;
  padding: 6px;
}

.pl-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 10px;
  border-radius: 12px;
  text-align: left;
  transition: background 0.2s;
}

.pl-row:hover {
  background: rgba(255, 255, 255, 0.06);
}

.pl-thumb {
  width: 42px;
  height: 42px;
  border-radius: 9px;
  overflow: hidden;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  font-size: 16px;
  font-weight: 700;
  color: rgba(255, 255, 255, 0.85);
  background: linear-gradient(135deg, rgba(167, 139, 250, 0.5), rgba(20, 34, 56, 0.9));
}

.pl-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.pl-meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.pl-meta strong {
  font-size: 13.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.pl-meta em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
}

.pl-add {
  color: var(--text-faint);
}

.pl-empty {
  padding: 24px 0;
  text-align: center;
  font-size: 13px;
  color: var(--text-faint);
}

.pl-create {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 46px;
  margin-top: 8px;
  border-radius: 12px;
  border: 1px dashed rgba(255, 255, 255, 0.16);
  color: var(--text-dim);
  font-size: 13px;
  transition: all 0.2s;
}

.pl-create:hover {
  color: var(--text);
  border-color: rgba(167, 139, 250, 0.5);
  background: rgba(167, 139, 250, 0.07);
}

.create-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.create-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>
