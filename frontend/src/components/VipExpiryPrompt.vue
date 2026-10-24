<script setup>
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useVipStore } from '@/stores/vip'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  /** 由 App.vue 全局挂载，推荐写法：<VipExpiryPrompt v-model="vip.expiryPromptOpen" /> */
  modelValue: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'renew', 'dismiss'])

const vip = useVipStore()

/** 同时兼容 modelValue 与 store 驱动 */
const visible = computed(() => Boolean(props.modelValue) || vip.expiryPromptOpen)

/** "yyyy-MM-dd HH:mm:ss" → "yyyy-MM-dd HH:mm" */
const expiredAt = computed(() => {
  const value = vip.expireTime
  if (!value) return '不久前'
  const text = String(value)
  return text.length > 16 ? text.slice(0, 16) : text
})

function close() {
  emit('update:modelValue', false)
  vip.closeExpiryPrompt()
}

function dismiss() {
  close()
  emit('dismiss')
}

function renew() {
  close()
  emit('renew')
  vip.openPay()
}

function onBackdrop(event) {
  if (event.target === event.currentTarget) dismiss()
}

function onKey(event) {
  if (event.key === 'Escape' && visible.value) dismiss()
}

onMounted(() => document.addEventListener('keydown', onKey))
onBeforeUnmount(() => document.removeEventListener('keydown', onKey))
</script>

<template>
  <teleport to="body">
    <transition name="vip-expiry">
      <div v-if="visible" class="vip-expiry-backdrop" @click="onBackdrop">
        <section class="vip-expiry" role="dialog" aria-modal="true" aria-label="VIP 已过期">
          <span class="vip-expiry-glow" aria-hidden="true" />
          <div class="vip-expiry-icon">
            <AppIcon name="clock" :size="26" :stroke-width="1.9" />
          </div>
          <h3>VIP 已过期</h3>
          <p class="vip-expiry-text">
            你的 VIP 已于 <strong>{{ expiredAt }}</strong> 过期，是否立即续费？
          </p>
          <span class="vip-expiry-tag">
            <AppIcon name="crown" :size="13" />
            续费后立即恢复无损音质、专属铭牌等全部特权
          </span>
          <div class="vip-expiry-actions">
            <button class="btn btn-ghost" @click="dismiss">暂不</button>
            <button class="btn btn-gold" @click="renew">
              <AppIcon name="crown" :size="15" />
              是，去续费
            </button>
          </div>
          <p class="vip-expiry-note">课程演示 · 模拟支付，不产生真实扣费</p>
        </section>
      </div>
    </transition>
  </teleport>
</template>

<style scoped>
.vip-expiry-backdrop {
  position: fixed;
  inset: 0;
  z-index: 226;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(3, 4, 10, 0.7);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
}

.vip-expiry {
  position: relative;
  width: 396px;
  max-width: 100%;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 30px 26px 22px;
  border-radius: 22px;
  border: 1px solid rgba(245, 215, 110, 0.32);
  background:
    radial-gradient(110% 80% at 50% 0%, rgba(245, 215, 110, 0.16), transparent 60%),
    rgba(13, 14, 24, 0.97);
  box-shadow:
    0 40px 120px -40px rgba(0, 0, 0, 1),
    0 0 80px -34px rgba(245, 215, 110, 0.55);
}

.vip-expiry-glow {
  position: absolute;
  top: -70px;
  left: 50%;
  width: 220px;
  height: 160px;
  transform: translateX(-50%);
  border-radius: 50%;
  background: radial-gradient(circle, rgba(245, 215, 110, 0.28), transparent 70%);
  pointer-events: none;
}

.vip-expiry-icon {
  position: relative;
  width: 58px;
  height: 58px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #f5d76e 50%, #fbbf24);
  box-shadow:
    0 0 0 6px rgba(245, 215, 110, 0.1),
    0 16px 40px -16px rgba(245, 215, 110, 0.7);
}

.vip-expiry h3 {
  position: relative;
  margin-top: 16px;
  font-size: 19px;
  font-weight: 800;
}

.vip-expiry-text {
  position: relative;
  margin-top: 10px;
  font-size: 13.5px;
  line-height: 1.8;
  color: var(--text-dim);
}

.vip-expiry-text strong {
  color: #f5d76e;
  font-weight: 700;
  word-break: break-all;
}

.vip-expiry-tag {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 14px;
  padding: 6px 12px;
  border-radius: 99px;
  font-size: 11.5px;
  line-height: 1.5;
  color: #e8d79a;
  background: rgba(245, 215, 110, 0.09);
  border: 1px solid rgba(245, 215, 110, 0.24);
}

.vip-expiry-actions {
  position: relative;
  width: 100%;
  display: flex;
  gap: 10px;
  margin-top: 22px;
}

.vip-expiry-actions .btn {
  flex: 1;
  height: 44px;
}

.vip-expiry-note {
  position: relative;
  margin-top: 14px;
  font-size: 10.5px;
  color: var(--text-faint);
}

.btn-gold {
  color: #2a1c02;
  font-weight: 700;
  background: linear-gradient(135deg, #fde68a 0%, #f5d76e 46%, #fbbf24 100%);
  border: 1px solid rgba(255, 255, 255, 0.32);
  box-shadow:
    0 10px 30px -12px rgba(245, 215, 110, 0.7),
    inset 0 1px 0 rgba(255, 255, 255, 0.5);
}

.btn-gold:hover {
  transform: translateY(-2px);
  box-shadow:
    0 16px 40px -14px rgba(245, 215, 110, 0.85),
    inset 0 1px 0 rgba(255, 255, 255, 0.5);
}

.vip-expiry-enter-active,
.vip-expiry-leave-active {
  transition: opacity 0.24s var(--ease);
}

.vip-expiry-enter-active .vip-expiry,
.vip-expiry-leave-active .vip-expiry {
  transition: transform 0.3s var(--ease), opacity 0.24s;
}

.vip-expiry-enter-from,
.vip-expiry-leave-to {
  opacity: 0;
}

.vip-expiry-enter-from .vip-expiry,
.vip-expiry-leave-to .vip-expiry {
  transform: translateY(14px) scale(0.985);
  opacity: 0;
}

/* 手机端：底部弹出 */
@media (max-width: 640px) {
  .vip-expiry-backdrop {
    padding: 0;
    align-items: flex-end;
  }

  .vip-expiry {
    width: 100%;
    max-width: 100%;
    border-radius: 24px 24px 0 0;
    border-left: none;
    border-right: none;
    border-bottom: none;
    padding: 26px 20px calc(18px + env(safe-area-inset-bottom, 0px));
  }

  .vip-expiry-enter-from .vip-expiry,
  .vip-expiry-leave-to .vip-expiry {
    transform: translateY(100%);
    opacity: 1;
  }

  .vip-expiry-actions .btn {
    height: 46px;
  }
}
</style>
