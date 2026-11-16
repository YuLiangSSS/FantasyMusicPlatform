<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { musicApi } from '@/api/music'
import { useToastStore } from '@/stores/toast'
import BaseModal from './BaseModal.vue'
import ConfirmDialog from './ConfirmDialog.vue'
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
const elapsed = ref(0)
const submitting = ref(false)
const error = ref('')
const claimed = ref(false)
const exitConfirmOpen = ref(false)
let timer = null

const minWatch = computed(() => ad.value?.minWatchSeconds || 15)
const totalSeconds = computed(() => Math.max(minWatch.value, ad.value?.durationSeconds || minWatch.value))
const remaining = computed(() => Math.max(0, totalSeconds.value - elapsed.value))
const progress = computed(() => {
  const total = totalSeconds.value || 1
  return Math.min(100, Math.round((elapsed.value / total) * 100))
})
const canSubmit = computed(() => !!ad.value && elapsed.value >= minWatch.value && !claimed.value)
const exitHint = computed(() =>
  `广告还没看完（已看 ${elapsed.value} 秒，需满 ${minWatch.value} 秒），现在退出将无法领取奖励，确定退出吗？`
)

function stopTimer() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

function startTimer() {
  stopTimer()
  timer = setInterval(() => {
    if (ad.value && !claimed.value && !exitConfirmOpen.value) {
      elapsed.value += 1
      if (elapsed.value >= totalSeconds.value) {
        stopTimer()
      }
    }
  }, 1000)
}

async function loadAd() {
  loading.value = true
  error.value = ''
  claimed.value = false
  elapsed.value = 0
  try {
    ad.value = await musicApi.nextAd()
    if (!ad.value) {
      error.value = '暂时没有可投放的广告，请稍后再试或直接购买单曲'
      return
    }
    startTimer()
  } catch (e) {
    error.value = e?.message || '广告加载失败'
  } finally {
    loading.value = false
  }
}

async function reportExit() {
  if (!ad.value || claimed.value || elapsed.value <= 0) return
  try {
    await musicApi.exitAd({
      adId: ad.value.id,
      songId: props.songId ? Number(props.songId) : null,
      watchedSeconds: elapsed.value
    })
  } catch {
    // 退出上报失败不阻塞关闭
  }
}

function closeNow() {
  stopTimer()
  emit('update:modelValue', false)
}

/** 关闭：未满 15 秒先提醒；满 15 秒按有效播放上报后退出 */
async function close() {
  if (claimed.value) {
    closeNow()
    return
  }
  if (ad.value && elapsed.value < minWatch.value) {
    stopTimer()
    exitConfirmOpen.value = true
    return
  }
  await reportExit()
  closeNow()
}

async function confirmExit() {
  exitConfirmOpen.value = false
  await reportExit()
  closeNow()
}

function cancelExit() {
  exitConfirmOpen.value = false
  startTimer()
}

/** 点击广告详情：先上报点击（CTR），再打开跳转地址 */
async function openAdLink() {
  if (!ad.value?.linkUrl) return
  try {
    await musicApi.clickAd({ adId: ad.value.id, songId: props.songId ? Number(props.songId) : null })
  } catch {
    // 点击上报失败不影响打开链接
  }
  window.open(ad.value.linkUrl, '_blank', 'noopener')
}

async function submit() {  if (!ad.value || !props.songId) return
  if (!canSubmit.value) {
    toast.info(`还需观看 ${Math.max(0, minWatch.value - elapsed.value)} 秒`)
    return
  }
  submitting.value = true
  try {
    const data = await musicApi.unlockByAd({
      songId: Number(props.songId),
      adId: ad.value.id,
      watchedSeconds: Math.max(minWatch.value, elapsed.value)
    })
    claimed.value = true
    toast.success(`已解锁《${props.songTitle || ''}》，1 小时内可畅听`)
    emit('unlocked', data)
    closeNow()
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
      ad.value = null
      elapsed.value = 0
      claimed.value = false
      exitConfirmOpen.value = false
    }
  }
)

onBeforeUnmount(() => {
  stopTimer()
  if (props.modelValue) reportExit()
})
</script>

<template>
  <BaseModal
    :model-value="modelValue"
    title="看广告免费听"
    :subtitle="`观看满 ${minWatch} 秒广告可免费听《${songTitle || '该单曲'}》1 小时；满 ${minWatch} 秒才计一次有效播放`"
    width="560px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ad-body">
      <p v-if="loading" class="ad-loading">广告加载中…</p>
      <p v-else-if="error" class="ad-error">{{ error }}</p>
      <template v-else-if="ad">
        <video
          v-if="ad.videoUrl"
          class="ad-video"
          :src="ad.videoUrl"
          controls
          autoplay
          muted
          playsinline
          preload="metadata"
        />
        <div v-else class="ad-card">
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
          <template v-if="remaining > 0">观看中… 还需 <strong>{{ remaining }}</strong> 秒（已看 {{ elapsed }} 秒）</template>
          <template v-else>观看完成，可以领取奖励啦</template>
        </p>
        <p class="ad-tip faint">未满 {{ minWatch }} 秒退出将不计入广告播放、也无法领取奖励。</p>
        <button v-if="ad.linkUrl" class="btn btn-ghost btn-sm ad-link-btn" @click="openAdLink">
          了解广告详情
        </button>
      </template>
    </div>
    <template #footer>
      <button class="btn btn-ghost btn-sm" @click="close">取消</button>
      <button class="btn btn-primary btn-sm" :disabled="!canSubmit || submitting" @click="submit">
        {{ submitting ? '解锁中…' : `领取奖励（免费听 1 小时）` }}
      </button>
    </template>
  </BaseModal>

  <ConfirmDialog
    v-model="exitConfirmOpen"
    title="广告还没看完"
    :message="exitHint"
    confirm-text="仍要退出"
    cancel-text="继续观看"
    danger
    @confirm="confirmExit"
    @cancel="cancelExit"
  />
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

.ad-video {
  width: 100%;
  max-height: 320px;
  border-radius: 14px;
  background: #000;
  border: 1px solid var(--line);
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

.ad-tip {
  font-size: 11.5px;
  text-align: center;
}

.ad-link-btn {
  align-self: center;
}
</style>
