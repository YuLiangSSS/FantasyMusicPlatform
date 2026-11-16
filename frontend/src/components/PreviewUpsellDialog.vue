<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import BaseModal from './BaseModal.vue'
import AdUnlockDialog from './AdUnlockDialog.vue'

/** 试听结束后的权益提示：VIP/SVIP 可开通或看广告，收费单曲只能购买 */
const props = defineProps({
  modelValue: { type: Boolean, default: false },
  song: { type: Object, default: null }
})
const emit = defineEmits(['update:modelValue'])

const router = useRouter()
const adOpen = ref(false)

const level = computed(() => Number(props.song?.songLevel || 0))
const isPaid = computed(() => level.value === 3)
const canWatchAd = computed(() => level.value === 1 || level.value === 2)
const songTitle = computed(() => props.song?.title || '该歌曲')

const message = computed(() =>
  isPaid.value
    ? `《${songTitle.value}》是收费单曲，试听已结束，购买后可完整畅听。`
    : `《${songTitle.value}》是会员专属歌曲，试听已结束。开通 VIP/SVIP 可畅听，或观看广告解锁限时免费听。`
)

function close() {
  emit('update:modelValue', false)
}

function goVip() {
  close()
  router.push('/vip')
}

function goBuy() {
  close()
  router.push(`/song/${props.song?.id}`)
}

function watchAd() {
  close()
  adOpen.value = true
}
</script>

<template>
  <BaseModal
    :model-value="modelValue"
    title="试听已结束"
    width="500px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <p class="upsell-text">{{ message }}</p>
    <div class="upsell-actions">
      <button class="btn btn-ghost btn-sm" @click="close">取消</button>
      <template v-if="isPaid">
        <button class="btn btn-primary btn-sm" @click="goBuy">去购买单曲</button>
      </template>
      <template v-else>
        <button v-if="canWatchAd" class="btn btn-ghost btn-sm" @click="watchAd">看广告解锁</button>
        <button class="btn btn-primary btn-sm" @click="goVip">开通 VIP/SVIP</button>
      </template>
    </div>
  </BaseModal>
  <AdUnlockDialog v-model="adOpen" :song-id="song?.id" :song-title="song?.title || ''" />
</template>

<style scoped>
.upsell-text {
  font-size: 13.5px;
  line-height: 1.8;
  color: var(--text-dim);
}

.upsell-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 18px;
  flex-wrap: wrap;
}
</style>
