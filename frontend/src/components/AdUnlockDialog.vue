<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { musicApi } from '@/api/music'
import { useToastStore } from '@/stores/toast'
import { usePlayerStore } from '@/stores/player'
import ConfirmDialog from './ConfirmDialog.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  songId: { type: [Number, String], default: null },
  songTitle: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'unlocked'])
const toast = useToastStore()
const player = usePlayerStore()

const ad = ref(null)
const loading = ref(false)
const elapsed = ref(0)
const submitting = ref(false)
const error = ref('')
const claimed = ref(false)
const exitConfirmOpen = ref(false)
let timer = null

const MIN_WATCH = 15
/** 离领取奖励还差多少秒（15 秒倒计时） */
const remainingReward = computed(() => Math.max(0, MIN_WATCH - elapsed.value))
const progress = computed(() => Math.min(100, Math.round((elapsed.value / MIN_WATCH) * 100)))
const canSubmit = computed(() => !!ad.value && elapsed.value >= MIN_WATCH && !claimed.value)
const exitMessage = computed(() =>
  `未满 ${MIN_WATCH} 秒无法领取奖励，确认退出吗？（已看 ${Math.min(elapsed.value, MIN_WATCH)} 秒）`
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
      if (elapsed.value >= MIN_WATCH) stopTimer()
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
      error.value = '暂时没有可投放的广告，请稍后再试'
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

/** 退出：未满 15 秒先弹确认；满 15 秒按有效播放上报后退出 */
async function requestExit() {
  if (claimed.value) {
    closeNow()
    return
  }
  if (ad.value && elapsed.value < MIN_WATCH) {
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

async function submit() {
  if (!ad.value || !props.songId) return
  if (!canSubmit.value) {
    toast.info(`离领取奖励还有 ${remainingReward.value} 秒`)
    return
  }
  submitting.value = true
  try {
    const data = await musicApi.unlockByAd({
      songId: Number(props.songId),
      adId: ad.value.id,
      watchedSeconds: Math.max(MIN_WATCH, elapsed.value)
    })
    claimed.value = true
    player.clearPreviewBlock()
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
  <Teleport to="body">
    <transition name="ad-fs">
      <div v-if="modelValue" class="ad-fullscreen">
        <!-- 广告视频 / 封面全屏展示 -->
        <video
          v-if="ad && ad.videoUrl"
          class="ad-fs-media"
          :src="ad.videoUrl"
          autoplay
          muted
          playsinline
          preload="metadata"
        />
        <img
          v-else-if="ad && ad.coverUrl"
          class="ad-fs-media"
          :src="ad.coverUrl"
          :alt="ad.title"
        />
        <div v-else class="ad-fs-placeholder">
          <strong>{{ loading ? '广告加载中…' : (ad ? '广告' : (error || '暂无广告')) }}</strong>
          <p v-if="error" class="ad-fs-error">{{ error }}</p>
        </div>

        <!-- 顶部：退出按钮 + 倒计时 -->
        <header class="ad-fs-top">
          <div class="ad-fs-title">
            <strong>{{ ad?.title || '视频广告' }}</strong>
            <span v-if="ad?.advertiser">{{ ad.advertiser }}</span>
          </div>
          <div class="ad-fs-actions">
            <button class="ad-fs-exit" type="button" @click="requestExit">退出</button>
            <span v-if="!ad" class="ad-fs-countdown">广告加载中</span>
            <span v-else-if="remainingReward > 0" class="ad-fs-countdown">
              离领取免听奖励还有 {{ remainingReward }} 秒
            </span>
            <span v-else class="ad-fs-countdown ready">可以领取免听奖励</span>
          </div>
        </header>

        <!-- 底部：进度 + 领取按钮 -->
        <footer class="ad-fs-bottom">
          <div class="ad-fs-progress">
            <span :style="{ width: progress + '%' }" />
          </div>
          <p class="ad-fs-tip">观看满 {{ MIN_WATCH }} 秒才计一次有效播放并可领取奖励；未满退出将无法领取。</p>
          <button
            v-if="canSubmit"
            class="btn btn-primary btn-sm ad-fs-claim"
            :disabled="submitting"
            @click="submit"
          >
            {{ submitting ? '领取中…' : '领取奖励（免费听 1 小时）' }}
          </button>
        </footer>
      </div>
    </transition>
  </Teleport>

  <ConfirmDialog
    v-model="exitConfirmOpen"
    title="退出广告"
    :message="exitMessage"
    confirm-text="仍要退出"
    cancel-text="取消继续观看"
    danger
    @confirm="confirmExit"
    @cancel="cancelExit"
  />
</template>

<style scoped>
.ad-fullscreen {
  position: fixed;
  inset: 0;
  z-index: 210;
  background: #05060c;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.ad-fs-media {
  width: 100%;
  height: 100%;
  object-fit: contain;
  background: #000;
  pointer-events: none;
}

.ad-fs-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: rgba(255, 255, 255, 0.75);
  font-size: 16px;
}

.ad-fs-error {
  color: #ff9aa8;
  font-size: 12.5px;
}

.ad-fs-top {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  z-index: 2;
  padding: 18px 22px;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  background: linear-gradient(180deg, rgba(0, 0, 0, 0.65), transparent);
}

.ad-fs-title {
  display: flex;
  flex-direction: column;
  gap: 4px;
  color: #fff;
  min-width: 0;
}

.ad-fs-title strong {
  font-size: 15px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ad-fs-title span {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.6);
}

.ad-fs-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.ad-fs-exit {
  height: 34px;
  padding: 0 16px;
  border-radius: 99px;
  border: 1px solid rgba(255, 255, 255, 0.3);
  background: rgba(0, 0, 0, 0.45);
  color: #fff;
  font-size: 13px;
  cursor: pointer;
  transition: background 0.2s;
}

.ad-fs-exit:hover {
  background: rgba(255, 255, 255, 0.16);
}

.ad-fs-countdown {
  font-size: 13px;
  color: #f5d76e;
  font-weight: 600;
  white-space: nowrap;
}

.ad-fs-countdown.ready {
  color: #a7f3d0;
}

.ad-fs-bottom {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 2;
  padding: 18px 22px 22px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  background: linear-gradient(0deg, rgba(0, 0, 0, 0.7), transparent);
  align-items: center;
}

.ad-fs-progress {
  width: 100%;
  height: 6px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.18);
  overflow: hidden;
}

.ad-fs-progress span {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #a5e5ff, #d8caff);
  transition: width 1s linear;
}

.ad-fs-tip {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.65);
}

.ad-fs-claim {
  min-width: 200px;
}

.ad-fs-enter-active,
.ad-fs-leave-active {
  transition: opacity 0.2s ease;
}

.ad-fs-enter-from,
.ad-fs-leave-to {
  opacity: 0;
}

@media (max-width: 720px) {
  .ad-fs-top {
    padding: 12px 14px;
  }

  .ad-fs-title strong {
    font-size: 13px;
  }

  .ad-fs-countdown {
    font-size: 12px;
  }

  .ad-fs-exit {
    height: 30px;
    padding: 0 12px;
  }
}
</style>
