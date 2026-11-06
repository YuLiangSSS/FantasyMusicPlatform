<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { musicApi } from '@/api/music'
import { useToastStore } from '@/stores/toast'
import BaseModal from './BaseModal.vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  songId: { type: [Number, String], default: null },
  songTitle: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'unlocked'])
const toast = useToastStore()

const ad = ref(null)
const loading = ref(false)
const remaining = ref(0)
const watching = ref(false)
const submitting = ref(false)
const error = ref('')
let timer = null

const minWatch = computed(() => ad.value?.minWatchSeconds || 15)
const totalSeconds = computed(() => Math.max(minWatch.value, ad.value?.durationSeconds || minWatch.value))
const progress = computed(() => {
  const total = totalSeconds.value || 1
  return Math.min(100, Math.round(((total - remaining.value) / total) * 100))
})
const canSubmit = computed(() => !!ad.value && remaining.value <= 0 && totalSeconds.value - remaining.value >= minWatch.value)

function stopTimer() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

async function loadAd() {
  loading.value = true
  error.value = ''
  try {
    ad.value = await musicApi.nextAd()
    if (!ad.value) {
      error.value = '暂时没有可投放的广告，请稍后再试或直接购买单曲'
      return
    }
    remaining.value = totalSeconds.value
    watching.value = true
    stopTimer()
    timer = setInterval(() => {
      if (remaining.value > 0) {
        remaining.value -= 1
        if (remaining.value <= 0) {
          stopTimer()
          watching.value = false
        }
      }
    }, 1000)
  } catch (e) {
    error.value = e?.message || '广告加载失败'
  } finally {
    loading.value = false
  }
}

function close() {
  stopTimer()
  watching.value = false
  emit('update:modelValue', false)
}

async function submit() {
  if (!ad.value || !props.songId) return
  if (!canSubmit.value) {
    toast.info(`还需观看 ${Math.max(0, minWatch.value - (totalSeconds.value - remaining.value))} 秒`)
    return
  }
  submitting.value = true
  try {
    const data = await musicApi.unlockByAd({
      songId: Number(props.songId),
      adId: ad.value.id,
      watchedSeconds: totalSeconds.value
    })
    toast.success(`已解锁《${props.songTitle || ''}》，1 小时内可畅听`)
    emit('unlocked', data)
    close()
  } catch (e) {
    error.value = e?.message || '解锁失败，请稍后再试'
  } finally {
    submitting.value = false
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      loadAd()
    } else {
      stopTimer()
      watching.value = false
      ad.value = null
    }
  }
)

onBeforeUnmount(stopTimer)
</script>

<template>
  <BaseModal
    :model-value="modelValue"
    title="看广告免费听"
    :subtitle="`观看 ${minWatch} 秒广告可免费听《${songTitle || '该单曲'}》1 小时，同一首歌每天最多 3 次`"
    width="520px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ad-body">
      <p v-if="loading" class="ad-loading">广告加载中…</p>
      <p v-else-if="error" class="ad-error">{{ error }}</p>
      <template v-else-if="ad">
        <div class="ad-card">
          <img v-if="ad.coverUrl" :src="ad.coverUrl" :alt="ad.title" class="ad-cover" />
          <div v-else class="ad-cover placeholder"><AppIcon name="gem" :size="26" /></div>
          <div class="ad-meta">
            <strong>{{ ad.title }}</strong>
            <span class="faint">{{ ad.advertiser || '平台广告' }}</span>
          </div>
        </div>
        <div class="ad-progress">
          <div class="ad-progress-bar" :style="{ width: progress + '%' }" />
        </div>
        <p class="ad-countdown">
          <template v-if="remaining > 0">观看中… 还剩 <strong>{{ remaining }}</strong> 秒</template>
          <template v-else>观看完成，可以解锁啦</template>
        </p>
      </template>
    </div>
    <template #footer>
      <button class="btn btn-ghost btn-sm" @click="close">取消</button>
      <button class="btn btn-primary btn-sm" :disabled="!canSubmit || submitting" @click="submit">
        {{ submitting ? '解锁中…' : '免费解锁 1 小时' }}
      </button>
    </template>
  </BaseModal>
</template>

<style scoped>
.ad-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.ad-loading,
.ad-error {
  padding: 18px 0;
  text-align: center;
  font-size: 13px;
  color: var(--text-faint);
}

.ad-error {
  color: #ff9aa8;
}

.ad-card {
  display: flex;
  gap: 14px;
  align-items: center;
  padding: 12px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
}

.ad-cover {
  width: 96px;
  height: 72px;
  border-radius: 10px;
  object-fit: cover;
  flex-shrink: 0;
}

.ad-cover.placeholder {
  display: grid;
  place-items: center;
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.05);
}

.ad-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.ad-meta strong {
  font-size: 14px;
}

.ad-progress {
  height: 6px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.ad-progress-bar {
  height: 100%;
  border-radius: 99px;
  background: var(--accent-gradient);
  transition: width 1s linear;
}

.ad-countdown {
  font-size: 12.5px;
  color: var(--text-dim);
  text-align: center;
}

.ad-countdown strong {
  color: #f5d76e;
  font-size: 15px;
}
</style>
