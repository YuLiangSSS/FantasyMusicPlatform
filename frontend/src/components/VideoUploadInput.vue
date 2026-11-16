<script setup>
import { ref } from 'vue'
import { useToastStore } from '@/stores/toast'
import { uploadVideo } from '@/api/upload'
import AppIcon from './AppIcon.vue'

/**
 * 视频上传字段：只接受本机视频文件，上传成功后回写 URL。
 * 用于后台广告视频等场景（kind=admin-ad 落 uploads/admin/ad-video/）。
 */
const props = defineProps({
  modelValue: { type: String, default: '' },
  kind: { type: String, default: 'admin-ad' },
  hint: { type: String, default: '从本机选择 MP4 / WebM / MOV，≤ 200MB' }
})
const emit = defineEmits(['update:modelValue'])

const toast = useToastStore()
const input = ref(null)
const uploading = ref(false)
const progress = ref(0)

function pick() {
  if (uploading.value) return
  input.value?.click()
}

async function onFile(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file) return
  if (!file.type.startsWith('video/')) {
    toast.error('请选择视频文件')
    return
  }
  if (file.size > 200 * 1024 * 1024) {
    toast.error('视频文件不能超过 200MB')
    return
  }
  uploading.value = true
  progress.value = 0
  try {
    const data = await uploadVideo(file, props.kind, (p) => { progress.value = p })
    emit('update:modelValue', data?.url || '')
    toast.success('视频已上传')
  } catch (e) {
    toast.error(e.message || '视频上传失败，请稍后再试')
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <div class="video-upload">
    <video v-if="modelValue" class="video-preview" :src="modelValue" controls preload="metadata" />
    <div v-else class="video-preview empty">
      <AppIcon name="play" :size="20" />
    </div>
    <div class="video-side">
      <div class="video-actions">
        <button type="button" class="btn btn-ghost btn-xs" :disabled="uploading" @click="pick">
          {{ uploading ? `上传中 ${progress}%` : modelValue ? '更换视频' : '上传视频' }}
        </button>
        <button v-if="modelValue" type="button" class="btn btn-ghost btn-xs" @click="emit('update:modelValue', '')">
          移除
        </button>
      </div>
      <div v-if="uploading" class="video-progress">
        <span :style="{ width: progress + '%' }" />
      </div>
      <p class="video-hint">{{ hint }}</p>
    </div>
    <input ref="input" type="file" accept="video/mp4,video/webm,video/quicktime,video/x-m4v,video/ogg" hidden @change="onFile" />
  </div>
</template>

<style scoped>
.video-upload {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  flex-wrap: wrap;
}

.video-preview {
  width: 150px;
  height: 84px;
  border-radius: 10px;
  object-fit: cover;
  background: #000;
  border: 1px solid var(--line);
}

.video-preview.empty {
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-faint);
  border: 1px dashed var(--line-soft);
}

.video-side {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.video-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.video-progress {
  width: 160px;
  height: 6px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.video-progress span {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #a5e5ff, #d8caff);
}

.video-hint {
  font-size: 11.5px;
  color: var(--text-faint);
}
</style>
