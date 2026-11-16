<script setup>
import { ref } from 'vue'
import { useToastStore } from '@/stores/toast'
import { uploadImage } from '@/api/upload'
import AppIcon from './AppIcon.vue'

/**
 * 图片上传字段：只接受本机图片文件，上传成功后把返回的 URL 回写给 v-model。
 * 用于后台曲库封面、专辑封面、广告素材、歌手头像 / 封面等所有图片字段。
 */
const props = defineProps({
  modelValue: { type: String, default: '' },
  kind: { type: String, default: 'admin-cover' },
  hint: { type: String, default: '从本机选择 jpg / png / webp / gif，≤ 5MB' },
  removable: { type: Boolean, default: true }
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
  if (!file.type.startsWith('image/')) {
    toast.error('请选择图片文件（jpg / png / webp / gif）')
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    toast.error('图片不能超过 5MB')
    return
  }
  uploading.value = true
  progress.value = 0
  try {
    const data = await uploadImage(file, props.kind, (p) => { progress.value = p })
    emit('update:modelValue', data?.url || '')
    toast.success('图片已上传')
  } catch (e) {
    toast.error(e.message || '图片上传失败，请稍后再试')
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <div class="image-upload">
    <img v-if="modelValue" class="image-upload-preview" :src="modelValue" alt="图片预览" />
    <div v-else class="image-upload-preview empty">
      <AppIcon name="camera" :size="18" />
    </div>
    <div class="image-upload-side">
      <div class="image-upload-actions">
        <button type="button" class="btn btn-ghost btn-xs" :disabled="uploading" @click="pick">
          {{ uploading ? `上传中 ${progress}%` : modelValue ? '更换图片' : '上传图片' }}
        </button>
        <button
          v-if="modelValue && removable"
          type="button"
          class="btn btn-ghost btn-xs"
          @click="emit('update:modelValue', '')"
        >
          移除
        </button>
      </div>
      <div v-if="uploading" class="image-upload-progress">
        <span :style="{ width: progress + '%' }" />
      </div>
      <p class="image-upload-hint">{{ hint }}</p>    </div>
    <input ref="input" type="file" accept="image/jpeg,image/png,image/webp,image/gif" hidden @change="onFile" />
  </div>
</template>

<style scoped>
.image-upload {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.image-upload-preview {
  width: 120px;
  height: 68px;
  border-radius: 10px;
  object-fit: cover;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
}

.image-upload-preview.empty {
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-faint);
  border-style: dashed;
}

.image-upload-side {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.image-upload-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.image-upload-hint {
  font-size: 11.5px;
  color: var(--text-faint);
}

.image-upload-progress {
  width: 140px;
  height: 6px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.image-upload-progress span {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #a5e5ff, #d8caff);
}

@media (max-width: 720px) {
  .image-upload-preview {
    width: 96px;
    height: 56px;
  }
}
</style>
